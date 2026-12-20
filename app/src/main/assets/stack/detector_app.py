"""Unified OSS AI-Text Detection Microservice (Binoculars + Fast-DetectGPT).

Endpoints:
  GET  /health     -> Lightweight readiness probe (no model load).
  GET  /v1/status  -> Hardware telemetry, loaded models, and offload config.
  POST /v1/detect  -> {text, mode: "binoculars"|"fast_detect"} ->
                      {score, label, threshold, tokens, mode_used, quantized,
                       fallback_triggered, flagged_segments}
  POST /v1/unload  -> Frees VRAM/RAM model cache immediately.
"""

from __future__ import annotations

import gc
import io
import logging
import math
import os
import re
import threading
import time
from collections import Counter
from typing import Dict, List, Literal, Optional, Tuple

import httpx
import torch
import torch.nn.functional as F
from fastapi import Depends, FastAPI, File, Form, Header, HTTPException, UploadFile
from pydantic import BaseModel, Field
from transformers import AutoModelForCausalLM, AutoTokenizer, BitsAndBytesConfig

logging.basicConfig(
    level=os.getenv("LOG_LEVEL", "INFO"),
    format="%(asctime)s %(levelname)s [detector] %(message)s",
)
logger = logging.getLogger("detector")

# ---------------------------------------------------------------------------
# Configuration
# ---------------------------------------------------------------------------
DEFAULT_MODE = os.getenv("DETECTOR_MODE", "fast_detect").strip().lower()
MODEL_QUANT = os.getenv("MODEL_QUANT", "4bit").strip().lower()
FORCE_CPU = os.getenv("FORCE_CPU", "0").strip() in {"1", "true", "yes"}
HF_TOKEN = os.getenv("HF_TOKEN") or None
DETECTOR_API_KEY = os.getenv("DETECTOR_API_KEY", "").strip()
OFFLOAD_URL = os.getenv("OFFLOAD_URL", "").strip().rstrip("/")
OLLAMA_BASE_URL = os.getenv("OLLAMA_BASE_URL", "http://ollama:11434").strip().rstrip("/")
REVIEW_MODEL = os.getenv("REVIEW_MODEL", "qwen2.5:7b-instruct-q4_K_M").strip()
UNLOAD_IDLE_SECONDS = int(os.getenv("UNLOAD_IDLE_SECONDS", "600"))
MAX_TEXT_CHARS = int(os.getenv("MAX_TEXT_CHARS", "32000"))
MAX_UPLOAD_BYTES = int(os.getenv("MAX_UPLOAD_BYTES", str(15 * 1024 * 1024)))
MAX_SEQ_LEN = int(os.getenv("MAX_SEQ_LEN", "1024"))

BINOCULARS_OBSERVER = os.getenv("BINOCULARS_OBSERVER", "tiiuae/falcon-7b")
BINOCULARS_PERFORMER = os.getenv("BINOCULARS_PERFORMER", "tiiuae/falcon-7b-instruct")
# Canonical Binoculars low-FPR threshold from Hans et al. (2024)
BINOCULARS_THRESHOLD = float(os.getenv("BINOCULARS_THRESHOLD", "0.8536432310785527"))

FAST_DETECT_MODEL = os.getenv("FAST_DETECT_MODEL", "EleutherAI/gpt-neo-2.7B")
# Positive conditional probability curvature indicates AI-like token predictability
FAST_DETECT_THRESHOLD = float(os.getenv("FAST_DETECT_THRESHOLD", "0.0"))

SENTENCE_SPLIT_RE = re.compile(r"(?<=[.!?])\s+|\n{2,}")
WORD_RE = re.compile(r"[A-Za-z0-9'-]+")
CITE_RE = re.compile(r"\([A-Z][A-Za-z&.,\s]+(?:19|20)\d{2}[a-z]?\)|\[[0-9,\s–-]+\]")

# ---------------------------------------------------------------------------
# Schemas
# ---------------------------------------------------------------------------
class DetectRequest(BaseModel):
    text: str = Field(..., min_length=1, max_length=MAX_TEXT_CHARS)
    mode: Literal["binoculars", "fast_detect"] = Field(
        default="fast_detect" if DEFAULT_MODE not in {"binoculars", "fast_detect"} else DEFAULT_MODE  # type: ignore[arg-type]
    )


class FlaggedSegment(BaseModel):
    text: str
    score: float
    start_char: int
    end_char: int
    reason: str


class DetectResponse(BaseModel):
    score: float
    label: Literal["AI", "HUMAN"]
    threshold: float
    tokens: int
    mode_used: str = "fast_detect"
    quantized: str = "none"
    fallback_triggered: bool = False
    flagged_segments: List[FlaggedSegment] = Field(default_factory=list)
    filename: Optional[str] = None
    extracted_chars: Optional[int] = None


class ReviewRequest(BaseModel):
    text: str = Field(..., min_length=1, max_length=MAX_TEXT_CHARS)
    venue: str = Field(default="Journal Article", max_length=80)
    run_ai_detect: bool = Field(default=True)
    detect_mode: Literal["binoculars", "fast_detect"] = Field(default="fast_detect")


class RepeatedPhrase(BaseModel):
    phrase: str
    count: int


class ReviewResponse(BaseModel):
    venue: str
    filename: Optional[str] = None
    extracted_chars: int
    word_count: int
    sentence_count: int
    avg_sentence_words: float
    sentence_burstiness_std: float
    lexical_diversity_ttr: float
    citation_markers: int
    repeated_phrases: List[RepeatedPhrase] = Field(default_factory=list)
    ai_detection: Optional[DetectResponse] = None
    review_markdown: str
    reviewer_engine: str


# ---------------------------------------------------------------------------
# Auth Guard (optional for local private Docker net; required on public tunnel)
# ---------------------------------------------------------------------------
def verify_api_key(authorization: Optional[str] = Header(default=None)) -> None:
    if not DETECTOR_API_KEY:
        return
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(status_code=401, detail="Missing Bearer API key.")
    provided = authorization.removeprefix("Bearer ").strip()
    if provided != DETECTOR_API_KEY:
        raise HTTPException(status_code=403, detail="Invalid API key.")


# ---------------------------------------------------------------------------
# Hardware Introspection & Quantization Helpers
# ---------------------------------------------------------------------------
def get_hardware_info() -> Dict[str, object]:
    cuda_ok = torch.cuda.is_available() and not FORCE_CPU
    vram_gb = 0.0
    gpu_name = "CPU"
    bf16_ok = False
    if cuda_ok:
        props = torch.cuda.get_device_properties(0)
        vram_gb = round(props.total_memory / (1024 ** 3), 2)
        gpu_name = props.name
        bf16_ok = torch.cuda.is_bf16_supported()
    return {
        "cuda_available": cuda_ok,
        "gpu_name": gpu_name,
        "vram_gb": vram_gb,
        "bf16_supported": bf16_ok,
        "force_cpu": FORCE_CPU,
    }


def resolve_quantization(mode: str, requested_quant: str, hw: Dict[str, object]) -> str:
    """Apply HW guard: VRAM < 16GB forces 4-bit BNB for Binoculars."""
    if not hw["cuda_available"]:
        return "cpu_fp32"
    vram_gb = float(hw["vram_gb"])  # type: ignore[arg-type]
    if mode == "binoculars" and vram_gb < 16.0:
        if requested_quant in {"none", "fp16", "bf16", "8bit"}:
            logger.warning(
                "VRAM=%.2fGB < 16GB: overriding Binoculars quant '%s' -> '4bit'",
                vram_gb,
                requested_quant,
            )
        return "4bit"
    if mode == "fast_detect" and vram_gb < 8.0 and requested_quant in {"none", "fp16", "bf16"}:
        return "4bit"
    if requested_quant in {"4bit", "8bit"}:
        return requested_quant
    return "bf16" if hw["bf16_supported"] else "fp16"


def build_bnb_config(quant: str, bf16_supported: bool) -> Optional[BitsAndBytesConfig]:
    compute_dtype = torch.bfloat16 if bf16_supported else torch.float16
    if quant == "4bit":
        return BitsAndBytesConfig(
            load_in_4bit=True,
            bnb_4bit_quant_type="nf4",
            bnb_4bit_use_double_quant=True,
            bnb_4bit_compute_dtype=compute_dtype,
        )
    if quant == "8bit":
        return BitsAndBytesConfig(load_in_8bit=True)
    return None


def is_oom_error(exc: BaseException) -> bool:
    if isinstance(exc, torch.cuda.OutOfMemoryError):
        return True
    msg = str(exc).lower()
    return "out of memory" in msg or "cuda error: out of memory" in msg


# ---------------------------------------------------------------------------
# Lazy Model Manager
# ---------------------------------------------------------------------------
class DetectorEngine:
    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._last_used = 0.0
        self._active_mode: Optional[str] = None
        self._active_quant: str = "none"
        self._bino_tokenizer = None
        self._bino_observer = None
        self._bino_performer = None
        self._fd_tokenizer = None
        self._fd_model = None
        self._fd_device: torch.device = torch.device("cpu")

    def unload_all(self) -> None:
        with self._lock:
            self._unload_unlocked()

    def _unload_unlocked(self) -> None:
        self._bino_tokenizer = None
        self._bino_observer = None
        self._bino_performer = None
        self._fd_tokenizer = None
        self._fd_model = None
        self._active_mode = None
        self._active_quant = "none"
        gc.collect()
        if torch.cuda.is_available():
            torch.cuda.empty_cache()
        logger.info("Model cache cleared.")

    def status(self) -> Dict[str, object]:
        return {
            "loaded_mode": self._active_mode,
            "loaded_quant": self._active_quant,
            "last_used_unix": round(self._last_used, 2),
            "default_mode": DEFAULT_MODE,
            "offload_url": OFFLOAD_URL or None,
            "hardware": get_hardware_info(),
        }

    def _load_causal_lm(self, model_id: str, quant: str, bf16_ok: bool):
        common_kwargs = {
            "token": HF_TOKEN,
            "trust_remote_code": False,
        }
        bnb_cfg = build_bnb_config(quant, bf16_ok)
        if bnb_cfg is not None:
            model = AutoModelForCausalLM.from_pretrained(
                model_id,
                quantization_config=bnb_cfg,
                device_map="auto",
                low_cpu_mem_usage=True,
                **common_kwargs,
            )
            return model
        if quant == "cpu_fp32":
            model = AutoModelForCausalLM.from_pretrained(
                model_id,
                torch_dtype=torch.float32,
                low_cpu_mem_usage=True,
                **common_kwargs,
            )
            model.to("cpu")
            return model
        dtype = torch.bfloat16 if quant == "bf16" else torch.float16
        model = AutoModelForCausalLM.from_pretrained(
            model_id,
            torch_dtype=dtype,
            device_map="auto",
            low_cpu_mem_usage=True,
            **common_kwargs,
        )
        return model

    def _ensure_binoculars(self, quant: str, bf16_ok: bool) -> None:
        if self._active_mode == "binoculars" and self._bino_observer is not None:
            return
        self._unload_unlocked()
        logger.info("Loading Binoculars (%s / %s) quant=%s", BINOCULARS_OBSERVER, BINOCULARS_PERFORMER, quant)
        tok = AutoTokenizer.from_pretrained(BINOCULARS_OBSERVER, token=HF_TOKEN)
        if tok.pad_token is None:
            tok.pad_token = tok.eos_token
        obs = self._load_causal_lm(BINOCULARS_OBSERVER, quant, bf16_ok)
        perf = self._load_causal_lm(BINOCULARS_PERFORMER, quant, bf16_ok)
        obs.eval()
        perf.eval()
        self._bino_tokenizer = tok
        self._bino_observer = obs
        self._bino_performer = perf
        self._active_mode = "binoculars"
        self._active_quant = quant

    def _ensure_fast_detect(self, quant: str, bf16_ok: bool) -> None:
        if self._active_mode == "fast_detect" and self._fd_model is not None and self._active_quant == quant:
            return
        self._unload_unlocked()
        logger.info("Loading Fast-DetectGPT (%s) quant=%s", FAST_DETECT_MODEL, quant)
        tok = AutoTokenizer.from_pretrained(FAST_DETECT_MODEL, token=HF_TOKEN)
        if tok.pad_token is None:
            tok.pad_token = tok.eos_token
        model = self._load_causal_lm(FAST_DETECT_MODEL, quant, bf16_ok)
        model.eval()
        self._fd_tokenizer = tok
        self._fd_model = model
        self._fd_device = torch.device("cpu") if quant == "cpu_fp32" else next(model.parameters()).device
        self._active_mode = "fast_detect"
        self._active_quant = quant

    def _compute_binoculars_score(self, text: str) -> Tuple[float, int]:
        assert self._bino_tokenizer and self._bino_observer and self._bino_performer
        enc = self._bino_tokenizer(
            text,
            return_tensors="pt",
            truncation=True,
            max_length=MAX_SEQ_LEN,
        )
        token_count = int(enc["input_ids"].shape[-1])
        if token_count < 2:
            return 1.0, token_count

        obs_dev = next(self._bino_observer.parameters()).device
        perf_dev = next(self._bino_performer.parameters()).device
        with torch.inference_mode():
            obs_logits = self._bino_observer(**{k: v.to(obs_dev) for k, v in enc.items()}).logits.float()
            perf_logits = self._bino_performer(**{k: v.to(perf_dev) for k, v in enc.items()}).logits.float()

            target_ids = enc["input_ids"][:, 1:].to(perf_dev)
            shift_perf = perf_logits[:, :-1, :].contiguous()
            shift_obs = obs_logits[:, :-1, :].to(perf_dev).contiguous()

            # Perplexity of text under performer
            ppl = F.cross_entropy(
                shift_perf.view(-1, shift_perf.size(-1)),
                target_ids.view(-1),
                reduction="mean",
            )
            # Cross-perplexity between observer distribution and performer distribution
            obs_probs = F.softmax(shift_obs, dim=-1)
            perf_log_probs = F.log_softmax(shift_perf, dim=-1)
            x_ppl = -(obs_probs * perf_log_probs).sum(dim=-1).mean()
            ratio = (ppl / torch.clamp(x_ppl, min=1e-6)).item()
        return float(ratio), token_count

    def _compute_fast_detect_score(self, text: str) -> Tuple[float, int]:
        assert self._fd_tokenizer and self._fd_model
        enc = self._fd_tokenizer(
            text,
            return_tensors="pt",
            truncation=True,
            max_length=MAX_SEQ_LEN,
        )
        token_count = int(enc["input_ids"].shape[-1])
        if token_count < 2:
            return 0.0, token_count

        input_ids = enc["input_ids"].to(self._fd_device)
        attention_mask = enc.get("attention_mask")
        if attention_mask is not None:
            attention_mask = attention_mask.to(self._fd_device)

        with torch.inference_mode():
            logits = self._fd_model(input_ids=input_ids, attention_mask=attention_mask).logits.float()
            shift_logits = logits[:, :-1, :]
            labels = input_ids[:, 1:].unsqueeze(-1)
            lprobs = F.log_softmax(shift_logits, dim=-1)
            probs = lprobs.exp()

            # Analytical conditional probability curvature (Bao et al., 2023)
            log_likelihood = lprobs.gather(dim=-1, index=labels).squeeze(-1)
            mu = (probs * lprobs).sum(dim=-1)
            var = (probs * (lprobs - mu.unsqueeze(-1)).pow(2)).sum(dim=-1)

            ll_sum = log_likelihood.sum()
            mu_sum = mu.sum()
            std_sum = torch.sqrt(torch.clamp(var.sum(), min=1e-6))
            discrepancy = ((ll_sum - mu_sum) / std_sum).item()
        return float(discrepancy), token_count

    def _find_flagged_segments(self, text: str, mode_used: str, threshold: float) -> List[FlaggedSegment]:
        flagged: List[FlaggedSegment] = []
        cursor = 0
        for raw_seg in SENTENCE_SPLIT_RE.split(text):
            seg = raw_seg.strip()
            if len(seg) < 80:
                cursor = max(cursor, text.find(raw_seg, cursor) + len(raw_seg))
                continue
            start_idx = text.find(seg, cursor)
            if start_idx == -1:
                start_idx = 0
            end_idx = start_idx + len(seg)
            cursor = end_idx

            if mode_used == "binoculars":
                seg_score, _ = self._compute_binoculars_score(seg)
                if seg_score < threshold:
                    flagged.append(
                        FlaggedSegment(
                            text=seg[:240],
                            score=round(seg_score, 4),
                            start_char=start_idx,
                            end_char=end_idx,
                            reason="low_cross_perplexity_ratio",
                        )
                    )
            else:
                seg_score, _ = self._compute_fast_detect_score(seg)
                if seg_score >= threshold:
                    flagged.append(
                        FlaggedSegment(
                            text=seg[:240],
                            score=round(seg_score, 4),
                            start_char=start_idx,
                            end_char=end_idx,
                            reason="high_sampling_discrepancy",
                        )
                    )
            if len(flagged) >= 8:
                break
        return flagged

    def detect(self, text: str, requested_mode: str) -> DetectResponse:
        with self._lock:
            hw = get_hardware_info()
            fallback_triggered = False
            mode_to_run = requested_mode
            quant = resolve_quantization(mode_to_run, MODEL_QUANT, hw)
            bf16_ok = bool(hw["bf16_supported"])

            # HW Guard: CPU-only host cannot practically run dual Falcon-7B
            if not hw["cuda_available"] and mode_to_run == "binoculars":
                logger.warning("No CUDA GPU detected: falling back from binoculars to fast_detect on CPU.")
                mode_to_run = "fast_detect"
                quant = "cpu_fp32"
                fallback_triggered = True

            try:
                if mode_to_run == "binoculars":
                    self._ensure_binoculars(quant, bf16_ok)
                    score, tokens = self._compute_binoculars_score(text)
                    threshold = BINOCULARS_THRESHOLD
                    label: Literal["AI", "HUMAN"] = "AI" if score < threshold else "HUMAN"
                else:
                    self._ensure_fast_detect(quant, bf16_ok)
                    score, tokens = self._compute_fast_detect_score(text)
                    threshold = FAST_DETECT_THRESHOLD
                    label = "AI" if score >= threshold else "HUMAN"
            except Exception as exc:
                if not is_oom_error(exc):
                    raise
                logger.warning("CUDA OOM in mode=%s quant=%s: %s — triggering auto-fallback.", mode_to_run, quant, exc)
                self._unload_unlocked()
                fallback_triggered = True
                mode_to_run = "fast_detect"
                try:
                    fb_quant = "4bit" if hw["cuda_available"] else "cpu_fp32"
                    self._ensure_fast_detect(fb_quant, bf16_ok)
                    quant = fb_quant
                except Exception as exc2:
                    if not is_oom_error(exc2):
                        raise
                    logger.warning("GPU fallback OOM — dropping Fast-DetectGPT to CPU fp32.")
                    self._unload_unlocked()
                    quant = "cpu_fp32"
                    self._ensure_fast_detect(quant, False)
                score, tokens = self._compute_fast_detect_score(text)
                threshold = FAST_DETECT_THRESHOLD
                label = "AI" if score >= threshold else "HUMAN"

            if math.isnan(score) or math.isinf(score):
                score = 0.0

            flagged = self._find_flagged_segments(text, mode_to_run, threshold)
            self._last_used = time.time()
            return DetectResponse(
                score=round(score, 6),
                label=label,
                threshold=round(threshold, 6),
                tokens=tokens,
                mode_used=mode_to_run,
                quantized=quant,
                fallback_triggered=fallback_triggered,
                flagged_segments=flagged,
            )


engine = DetectorEngine()


def _idle_reaper() -> None:
    if UNLOAD_IDLE_SECONDS <= 0:
        return
    while True:
        time.sleep(60)
        st = engine.status()
        last = float(st["last_used_unix"])  # type: ignore[arg-type]
        if st["loaded_mode"] is not None and last > 0 and (time.time() - last) > UNLOAD_IDLE_SECONDS:
            logger.info("Idle timeout (%ds) exceeded — unloading detector weights.", UNLOAD_IDLE_SECONDS)
            engine.unload_all()


threading.Thread(target=_idle_reaper, daemon=True).start()

# ---------------------------------------------------------------------------
# FastAPI App
# ---------------------------------------------------------------------------
app = FastAPI(
    title="OSS Academic AI Detector API",
    version="1.0.0",
    description="Self-hosted Binoculars & Fast-DetectGPT microservice with lazy loading and OOM fallback.",
)


@app.get("/health")
def health() -> Dict[str, str]:
    return {"status": "ok"}


@app.get("/v1/status", dependencies=[Depends(verify_api_key)])
def status() -> Dict[str, object]:
    return engine.status()


@app.post("/v1/unload", dependencies=[Depends(verify_api_key)])
def unload() -> Dict[str, str]:
    engine.unload_all()
    return {"status": "unloaded"}


# ---------------------------------------------------------------------------
# File Extraction & Deterministic Stylometric / Self-Plag Helpers
# ---------------------------------------------------------------------------
def extract_text_from_upload(filename: str, raw: bytes) -> str:
    if len(raw) > MAX_UPLOAD_BYTES:
        raise HTTPException(status_code=413, detail=f"File exceeds {MAX_UPLOAD_BYTES // (1024 * 1024)}MB limit.")
    ext = os.path.splitext((filename or "").lower())[1]
    if ext in {".txt", ".md", ".tex", ".csv", ".json"}:
        return raw.decode("utf-8", errors="replace").strip()
    if ext == ".pdf":
        try:
            from pypdf import PdfReader
            reader = PdfReader(io.BytesIO(raw))
            pages = [(p.extract_text() or "").strip() for p in reader.pages]
            text = "\n\n".join(p for p in pages if p).strip()
            if not text:
                raise HTTPException(status_code=422, detail="PDF contains no extractable text (scanned image PDF needs OCR).")
            return text
        except HTTPException:
            raise
        except Exception as exc:
            raise HTTPException(status_code=422, detail=f"PDF parse error: {exc}") from exc
    if ext == ".docx":
        try:
            import docx
            doc = docx.Document(io.BytesIO(raw))
            parts = [p.text.strip() for p in doc.paragraphs if p.text.strip()]
            return "\n\n".join(parts).strip()
        except Exception as exc:
            raise HTTPException(status_code=422, detail=f"DOCX parse error: {exc}") from exc
    raise HTTPException(status_code=415, detail=f"Unsupported file type '{ext or 'unknown'}'. Use .txt, .md, .pdf, or .docx.")


def compute_stylometrics(text: str) -> Dict[str, object]:
    words = [w.lower() for w in WORD_RE.findall(text)]
    word_count = len(words)
    sentences = [s.strip() for s in SENTENCE_SPLIT_RE.split(text) if len(WORD_RE.findall(s)) >= 3]
    sent_lengths = [len(WORD_RE.findall(s)) for s in sentences] or [word_count]
    avg_len = sum(sent_lengths) / max(1, len(sent_lengths))
    variance = sum((n - avg_len) ** 2 for n in sent_lengths) / max(1, len(sent_lengths))
    std_len = math.sqrt(variance)
    ttr = len(set(words)) / max(1, word_count)
    citations = len(CITE_RE.findall(text))
    # 6-gram internal repetition check
    ngrams = Counter(" ".join(words[i : i + 6]) for i in range(max(0, word_count - 5)))
    repeated = [RepeatedPhrase(phrase=p, count=c) for p, c in ngrams.most_common(6) if c >= 2]
    return {
        "word_count": word_count,
        "sentence_count": len(sentences),
        "avg_sentence_words": round(avg_len, 2),
        "sentence_burstiness_std": round(std_len, 2),
        "lexical_diversity_ttr": round(ttr, 3),
        "citation_markers": citations,
        "repeated_phrases": repeated,
    }


async def generate_mock_peer_review(text: str, venue: str, stats: Dict[str, object], det: Optional[DetectResponse]) -> Tuple[str, str]:
    det_summary = (
        f"AI Detection ({det.mode_used}): label={det.label}, score={det.score}, threshold={det.threshold}, "
        f"flagged_segments={len(det.flagged_segments)}"
        if det else "AI Detection: skipped"
    )
    prompt = (
        f"Act as a strict, constructive anonymous peer reviewer for a {venue}.\n"
        f"Stylometric telemetry: words={stats['word_count']}, avg_sentence={stats['avg_sentence_words']}, "
        f"burstiness_std={stats['sentence_burstiness_std']}, TTR={stats['lexical_diversity_ttr']}, "
        f"citation_markers={stats['citation_markers']}.\n{det_summary}\n\n"
        "Provide a structured Markdown peer review with:\n"
        "1. **Summary & Contribution**\n"
        "2. **Strengths**\n"
        "3. **Major Revisions** (methodology, claims, evidence, citation grounding)\n"
        "4. **Minor Revisions** (prose clarity, burstiness, repetition, formatting)\n"
        "5. **AI-Likeness & Integrity Notes**\n"
        "6. **Recommendation** (Accept / Minor Revision / Major Revision / Reject)\n\n"
        f"--- MANUSCRIPT ---\n{text[:14000]}"
    )
    try:
        async with httpx.AsyncClient(timeout=180.0) as client:
            resp = await client.post(
                f"{OLLAMA_BASE_URL}/api/chat",
                json={
                    "model": REVIEW_MODEL,
                    "stream": False,
                    "messages": [
                        {"role": "system", "content": "You are an expert academic peer reviewer. Be rigorous, specific, and cite exact weaknesses."},
                        {"role": "user", "content": prompt},
                    ],
                },
            )
            resp.raise_for_status()
            content = resp.json().get("message", {}).get("content", "").strip()
            if content:
                return content, f"ollama:{REVIEW_MODEL}"
    except Exception as exc:
        logger.warning("Ollama peer review unavailable (%s); returning deterministic checklist.", exc)

    # Deterministic rubric fallback when Ollama is offline
    fallback = [
        f"### Deterministic Pre-Review Checklist ({venue})",
        "_Local Ollama model unreachable — showing automated heuristic audit._",
        f"- **Length:** {stats['word_count']} words across {stats['sentence_count']} sentences.",
        f"- **Burstiness (std dev):** `{stats['sentence_burstiness_std']}` words/sentence "
        + ("(low variance — consider mixing short and complex sentences)." if float(stats["sentence_burstiness_std"]) < 6.0 else "(healthy rhythmic variance)."),  # type: ignore[arg-type]
        f"- **Lexical Diversity (TTR):** `{stats['lexical_diversity_ttr']}`",
        f"- **Citation Markers Detected:** `{stats['citation_markers']}` "
        + ("(WARN: sparse grounding — verify claims with Zotero citations)." if int(stats["citation_markers"]) == 0 else ""),  # type: ignore[arg-type]
        f"- **Internal Repetition (6-grams):** {len(stats['repeated_phrases'])} repeated phrase(s).",  # type: ignore[arg-type]
    ]
    if det:
        fallback.append(f"- **AI Detection:** `{det.label}` (score `{det.score}`, threshold `{det.threshold}`, flagged={len(det.flagged_segments)}).")
    return "\n".join(fallback), "heuristic_fallback"


@app.post("/v1/detect", response_model=DetectResponse, dependencies=[Depends(verify_api_key)])
async def detect(req: DetectRequest) -> DetectResponse:
    hw = get_hardware_info()
    # Optional Colab/Ngrok Offload Bridge when local GPU is absent
    if OFFLOAD_URL and not hw["cuda_available"]:
        headers = {"Content-Type": "application/json"}
        if DETECTOR_API_KEY:
            headers["Authorization"] = f"Bearer {DETECTOR_API_KEY}"
        try:
            async with httpx.AsyncClient(timeout=120.0) as client:
                resp = await client.post(
                    f"{OFFLOAD_URL}/v1/detect",
                    json=req.model_dump(),
                    headers=headers,
                )
                resp.raise_for_status()
                payload = resp.json()
                return DetectResponse(**payload)
        except Exception as exc:
            logger.warning("Offload bridge %s failed (%s); falling back to local CPU.", OFFLOAD_URL, exc)

    try:
        return engine.detect(req.text, req.mode)
    except HTTPException:
        raise
    except Exception as exc:
        logger.exception("Detection failed")
        raise HTTPException(status_code=500, detail=f"Detection error: {exc}") from exc


@app.post("/v1/detect/file", response_model=DetectResponse, dependencies=[Depends(verify_api_key)])
async def detect_file(
    file: UploadFile = File(...),
    mode: Literal["binoculars", "fast_detect"] = Form(default="fast_detect"),
) -> DetectResponse:
    raw = await file.read()
    text = extract_text_from_upload(file.filename or "upload.txt", raw)
    truncated = text[:MAX_TEXT_CHARS]
    result = await detect(DetectRequest(text=truncated, mode=mode))
    result.filename = file.filename
    result.extracted_chars = len(text)
    return result


@app.post("/v1/review", response_model=ReviewResponse, dependencies=[Depends(verify_api_key)])
async def review_text(req: ReviewRequest) -> ReviewResponse:
    stats = compute_stylometrics(req.text)
    det_res: Optional[DetectResponse] = None
    if req.run_ai_detect:
        det_res = await detect(DetectRequest(text=req.text, mode=req.detect_mode))
    review_md, engine_name = await generate_mock_peer_review(req.text, req.venue, stats, det_res)
    return ReviewResponse(
        venue=req.venue,
        extracted_chars=len(req.text),
        ai_detection=det_res,
        review_markdown=review_md,
        reviewer_engine=engine_name,
        **stats,  # type: ignore[arg-type]
    )


@app.post("/v1/review/file", response_model=ReviewResponse, dependencies=[Depends(verify_api_key)])
async def review_file(
    file: UploadFile = File(...),
    venue: str = Form(default="Journal Article"),
    run_ai_detect: bool = Form(default=True),
    detect_mode: Literal["binoculars", "fast_detect"] = Form(default="fast_detect"),
) -> ReviewResponse:
    raw = await file.read()
    text = extract_text_from_upload(file.filename or "upload.txt", raw)
    resp = await review_text(
        ReviewRequest(
            text=text[:MAX_TEXT_CHARS],
            venue=venue,
            run_ai_detect=run_ai_detect,
            detect_mode=detect_mode,
        )
    )
    resp.filename = file.filename
    resp.extracted_chars = len(text)
    return resp
