package com.example.data

import android.content.Context

data class DeliverableFile(
  val id: String,
  val displayPath: String,
  val assetPath: String,
  val roleTag: String,
  val summary: String,
  val content: String,
)

data class HardwareTierSpec(
  val tier: String,
  val llmStack: String,
  val detectorModel: String,
  val quantization: String,
  val modeAndOffload: String,
)

object StackAssets {
  val hardwareTiers: List<HardwareTierSpec> = listOf(
    HardwareTierSpec(
      tier = "CPU-only",
      llmStack = "Ollama · qwen2.5:3b-instruct",
      detectorModel = "EleutherAI/gpt-neo-2.7B",
      quantization = "FP32 (CPU)",
      modeAndOffload = "fast_detect (or Colab/Ngrok OFFLOAD_URL)",
    ),
    HardwareTierSpec(
      tier = "8GB_VRAM",
      llmStack = "Ollama · qwen2.5:7b-instruct-q4_K_M",
      detectorModel = "gpt-neo-2.7B / Falcon-7B*",
      quantization = "4-bit BNB NF4",
      modeAndOffload = "fast_detect default; auto-OOM fallback",
    ),
    HardwareTierSpec(
      tier = "24GB_VRAM",
      llmStack = "Ollama/vLLM · qwen2.5:14b-instruct-q4_K_M",
      detectorModel = "falcon-7b + falcon-7b-instruct",
      quantization = "BF16 / FP16",
      modeAndOffload = "binoculars native (dual 7B observer/performer)",
    ),
  )

  private val specs = listOf(
    Triple("F1", "docker-compose.yml", "stack/docker-compose.yml") to
      ("COMPOSE" to "Services (open-webui, ollama, ai-detector-api), shared bridge net, volumes & GPU/CPU profiles"),
    Triple("F2", "detector/Dockerfile", "stack/detector_Dockerfile") to
      ("DOCKER" to "Python 3.11 + PyTorch (CUDA/CPU build arg) + Transformers + BitsAndBytes + FastAPI/Uvicorn"),
    Triple("F3", "detector/app.py", "stack/detector_app.py") to
      ("FASTAPI" to "Binoculars & Fast-DetectGPT lazy loader, 4-bit BNB HW guard, auto-OOM fallback & offload proxy"),
    Triple("F4", "tools/openwebui_suite.py", "stack/tools_openwebui_suite.py") to
      ("TOOL" to "Unified Open WebUI `Tools` class: check_ai_score() & search_zotero_cite()"),
    Triple("F5", ".env.example", "stack/env.example") to
      ("ENV" to "ZOTERO_LIB_ID, ZOTERO_API_KEY, DETECTOR_MODE, HF_TOKEN, MODEL_QUANT & tunnel knobs"),
    Triple("F6", "DEPLOY_RUNBOOK.sh", "stack/DEPLOY_RUNBOOK.sh") to
      ("BASH" to "Linux/WSL2 VRAM auto-probe, Docker build, model pull & Tailscale/Cloudflare PWA binding"),
  )

  fun loadDeliverables(context: Context): List<DeliverableFile> {
    return specs.map { (meta, desc) ->
      val (id, displayPath, assetPath) = meta
      val (roleTag, summary) = desc
      val body = runCatching {
        context.assets.open(assetPath).bufferedReader().use { it.readText() }
      }.getOrElse { "# Failed to load asset: $assetPath (${it.message})" }
      DeliverableFile(
        id = id,
        displayPath = displayPath,
        assetPath = assetPath,
        roleTag = roleTag,
        summary = summary,
        content = body,
      )
    }
  }
}
