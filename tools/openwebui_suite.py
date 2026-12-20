"""
title: OSS Academic Suite (AI Detector + Zotero Bridge)
author: local-academic-stack
version: 1.0.0
license: MIT
description: Grounded Zotero Web API v3 citations (CSL-JSON / BibTeX) and self-hosted Binoculars/Fast-DetectGPT AI detection for Open WebUI.
requirements: httpx, pydantic
"""

from __future__ import annotations

import json
import os
import sqlite3
from pathlib import Path
from typing import Any, Callable, Dict, List, Optional

import httpx
from pydantic import BaseModel, Field


class Tools:
    class Valves(BaseModel):
        DETECTOR_URL: str = Field(
            default=os.getenv("DETECTOR_URL", "http://ai-detector-api:8000"),
            description="Base URL of the FastAPI AI detector service.",
        )
        DETECTOR_MODE: str = Field(
            default=os.getenv("DETECTOR_MODE", "fast_detect"),
            description="Default detection mode: 'binoculars' or 'fast_detect'.",
        )
        DETECTOR_API_KEY: str = Field(
            default=os.getenv("DETECTOR_API_KEY", ""),
            description="Optional Bearer token if DETECTOR_API_KEY is enabled on the detector.",
        )
        ZOTERO_LIB_ID: str = Field(
            default=os.getenv("ZOTERO_LIB_ID", ""),
            description="Zotero user ID or group ID (numeric).",
        )
        ZOTERO_API_KEY: str = Field(
            default=os.getenv("ZOTERO_API_KEY", ""),
            description="Zotero Web API v3 private read key.",
        )
        ZOTERO_LIB_TYPE: str = Field(
            default=os.getenv("ZOTERO_LIB_TYPE", "user"),
            description="Library scope: 'user' or 'group'.",
        )
        ZOTERO_LOCAL_SQLITE: str = Field(
            default=os.getenv("ZOTERO_LOCAL_SQLITE", ""),
            description="Optional read-only path to synced zotero.sqlite fallback.",
        )

    def __init__(self) -> None:
        self.valves = self.Valves()

    async def _emit(
        self,
        emitter: Optional[Callable[..., Any]],
        description: str,
        done: bool = False,
    ) -> None:
        if emitter:
            await emitter(
                {
                    "type": "status",
                    "data": {"description": description, "done": done},
                }
            )

    async def check_ai_score(
        self,
        draft_text: str,
        mode: Optional[str] = None,
        __event_emitter__: Optional[Callable[..., Any]] = None,
    ) -> str:
        """
        Evaluate academic draft text against the local Binoculars or Fast-DetectGPT microservice.
        :param draft_text: Paragraph or full section to score for AI-likeness.
        :param mode: Optional override ('binoculars' or 'fast_detect').
        :return: Markdown report with score, threshold, AI/HUMAN label, tokens, and flagged segments.
        """
        text = (draft_text or "").strip()
        if not text:
            return "ERROR: `draft_text` is empty."

        target_mode = (mode or self.valves.DETECTOR_MODE or "fast_detect").strip().lower()
        if target_mode not in {"binoculars", "fast_detect"}:
            target_mode = "fast_detect"

        url = f"{self.valves.DETECTOR_URL.rstrip('/')}/v1/detect"
        headers = {"Content-Type": "application/json"}
        if self.valves.DETECTOR_API_KEY:
            headers["Authorization"] = f"Bearer {self.valves.DETECTOR_API_KEY}"

        await self._emit(__event_emitter__, f"Scoring draft via {target_mode}...")
        try:
            async with httpx.AsyncClient(timeout=180.0) as client:
                resp = await client.post(
                    url,
                    json={"text": text, "mode": target_mode},
                    headers=headers,
                )
                resp.raise_for_status()
                data = resp.json()
        except httpx.HTTPError as exc:
            await self._emit(__event_emitter__, "AI detector request failed", done=True)
            return f"ERROR: Detector call to `{url}` failed: {exc}"

        await self._emit(__event_emitter__, "AI score complete", done=True)

        lines = [
            "### AI Detection Report",
            f"- **Label:** `{data.get('label')}`",
            f"- **Score:** `{data.get('score')}` (threshold: `{data.get('threshold')}`)",
            f"- **Mode Used:** `{data.get('mode_used', target_mode)}` | **Quant:** `{data.get('quantized', 'unknown')}`",
            f"- **Tokens Evaluated:** `{data.get('tokens', 0)}`",
        ]
        if data.get("fallback_triggered"):
            lines.append("- **HW Guard:** Automatic fallback to lighter detector triggered (VRAM/OOM).")

        segments = data.get("flagged_segments") or []
        if segments:
            lines.append("\n#### Flagged Segments (revise for natural scholarly variance)")
            for idx, seg in enumerate(segments, start=1):
                snippet = str(seg.get("text", "")).replace("\n", " ").strip()
                lines.append(
                    f"{idx}. **[chars {seg.get('start_char')}–{seg.get('end_char')} | score `{seg.get('score')}`]** "
                    f"_{seg.get('reason', 'flagged')}_: \"{snippet}\""
                )
        else:
            lines.append("\nNo individual segments crossed the detection threshold.")

        return "\n".join(lines)

    async def mock_peer_review(
        self,
        draft_text: str,
        venue: str = "Journal Article",
        run_ai_detect: bool = True,
        mode: Optional[str] = None,
        __event_emitter__: Optional[Callable[..., Any]] = None,
    ) -> str:
        """
        Run a deep mock peer review (stylometrics, repetition/self-plag check, AI score, and structured critique).
        :param draft_text: Uploaded or pasted manuscript text.
        :param venue: Target venue (e.g., 'Journal Article', 'IEEE / ACM Conf.', 'Thesis Chapter').
        :param run_ai_detect: Whether to include Binoculars/Fast-DetectGPT scoring.
        :param mode: Optional detector mode override ('binoculars' or 'fast_detect').
        """
        text = (draft_text or "").strip()
        if not text:
            return "ERROR: `draft_text` is empty."
        target_mode = (mode or self.valves.DETECTOR_MODE or "fast_detect").strip().lower()
        if target_mode not in {"binoculars", "fast_detect"}:
            target_mode = "fast_detect"

        url = f"{self.valves.DETECTOR_URL.rstrip('/')}/v1/review"
        headers = {"Content-Type": "application/json"}
        if self.valves.DETECTOR_API_KEY:
            headers["Authorization"] = f"Bearer {self.valves.DETECTOR_API_KEY}"

        await self._emit(__event_emitter__, f"Running deep mock peer review ({venue})...")
        try:
            async with httpx.AsyncClient(timeout=240.0) as client:
                resp = await client.post(
                    url,
                    json={
                        "text": text,
                        "venue": venue,
                        "run_ai_detect": run_ai_detect,
                        "detect_mode": target_mode,
                    },
                    headers=headers,
                )
                resp.raise_for_status()
                data = resp.json()
        except httpx.HTTPError as exc:
            await self._emit(__event_emitter__, "Peer review request failed", done=True)
            return f"ERROR: Review call to `{url}` failed: {exc}"

        await self._emit(__event_emitter__, "Mock peer review complete", done=True)
        return (
            f"### Mock Peer Review — {data.get('venue', venue)} (`{data.get('reviewer_engine')}`)\n"
            f"- **Words:** `{data.get('word_count')}` | **Burstiness Std:** `{data.get('sentence_burstiness_std')}` "
            f"| **TTR:** `{data.get('lexical_diversity_ttr')}` | **Citations:** `{data.get('citation_markers')}`\n\n"
            f"{data.get('review_markdown', '')}"
        )

    async def search_zotero_cite(
        self,
        query: str,
        format_style: str = "bibtex",
        limit: int = 5,
        __event_emitter__: Optional[Callable[..., Any]] = None,
    ) -> str:
        """
        Search the configured Zotero library via Web API v3 (or local read-only SQLite fallback)
        and return grounded inline citations plus CSL-JSON or BibTeX bibliography entries.
        :param query: Topic, author, title keyword, or DOI.
        :param format_style: Output citation format ('bibtex' or 'csljson').
        :param limit: Maximum items to retrieve (1-15).
        :return: Markdown block with inline citation tags and reference list entries.
        """
        q = (query or "").strip()
        if not q:
            return "ERROR: `query` is empty."

        fmt = "csljson" if format_style.strip().lower() in {"csl", "csljson", "csl-json"} else "bibtex"
        capped_limit = max(1, min(int(limit), 15))

        lib_id = (self.valves.ZOTERO_LIB_ID or "").strip()
        api_key = (self.valves.ZOTERO_API_KEY or "").strip()
        lib_scope = "groups" if self.valves.ZOTERO_LIB_TYPE.strip().lower().startswith("group") else "users"

        if lib_id and api_key:
            await self._emit(__event_emitter__, f"Querying Zotero API v3 for '{q}'...")
            base = f"https://api.zotero.org/{lib_scope}/{lib_id}/items"
            headers = {
                "Zotero-API-Version": "3",
                "Zotero-API-Key": api_key,
            }
            params = {
                "q": q,
                "limit": capped_limit,
                "itemType": "-attachment || note",
            }
            try:
                async with httpx.AsyncClient(timeout=30.0) as client:
                    meta_resp = await client.get(base, params={**params, "format": "json"}, headers=headers)
                    meta_resp.raise_for_status()
                    items = meta_resp.json()

                    export_resp = await client.get(base, params={**params, "format": fmt}, headers=headers)
                    export_resp.raise_for_status()
                    exported_body = export_resp.text
            except httpx.HTTPError as exc:
                await self._emit(__event_emitter__, "Zotero API request failed", done=True)
                return f"ERROR: Zotero Web API v3 request failed: {exc}"

            await self._emit(__event_emitter__, f"Retrieved {len(items)} Zotero source(s)", done=True)
            if not items:
                return f"No Zotero references matched `{q}`."

            inline_lines = self._format_inline_citations(items)
            fence = "bibtex" if fmt == "bibtex" else "json"
            if fmt == "csljson":
                try:
                    exported_body = json.dumps(json.loads(exported_body), indent=2)
                except ValueError:
                    pass

            return "\n".join(
                [
                    f"### Zotero Matches for `{q}` ({len(items)})",
                    "#### Inline Citations (inject directly into draft)",
                    *inline_lines,
                    "",
                    f"#### Reference Export ({fmt.upper()})",
                    f"```{fence}\n{exported_body.strip()}\n```",
                ]
            )

        # Optional local read-only SQLite fallback (WebDAV / local Zotero Desktop sync)
        sqlite_path = (self.valves.ZOTERO_LOCAL_SQLITE or "").strip()
        if sqlite_path:
            return self._search_local_sqlite(q, sqlite_path, capped_limit)

        return (
            "ERROR: Zotero credentials missing. Set `ZOTERO_LIB_ID` and `ZOTERO_API_KEY` "
            "(or `ZOTERO_LOCAL_SQLITE`) in Open WebUI Tool Valves / `.env`."
        )

    @staticmethod
    def _format_inline_citations(items: List[Dict[str, Any]]) -> List[str]:
        lines: List[str] = []
        for idx, item in enumerate(items, start=1):
            data = item.get("data", {})
            creators = data.get("creators") or []
            if creators:
                first = creators[0].get("lastName") or creators[0].get("name") or "Unknown"
                if len(creators) == 2:
                    second = creators[1].get("lastName") or creators[1].get("name") or ""
                    author_str = f"{first} & {second}".strip()
                elif len(creators) > 2:
                    author_str = f"{first} et al."
                else:
                    author_str = first
            else:
                author_str = "Unknown"
            raw_date = str(data.get("date") or "")
            year = raw_date[:4] if len(raw_date) >= 4 and raw_date[:4].isdigit() else "n.d."
            title = data.get("title") or "Untitled"
            doi = data.get("DOI") or ""
            key = item.get("key") or ""
            doi_note = f" | DOI: `{doi}`" if doi else ""
            lines.append(f"{idx}. `({author_str}, {year})` — **{title}** [key:`{key}`]{doi_note}")
        return lines

    @staticmethod
    def _search_local_sqlite(query: str, sqlite_path: str, limit: int) -> str:
        path = Path(sqlite_path)
        if not path.is_file():
            return f"ERROR: Local SQLite file not found at `{sqlite_path}`."
        uri = f"file:{path.as_posix()}?mode=ro"
        sql = """
            SELECT i.key, v.value AS title
            FROM items i
            JOIN itemData d ON d.itemID = i.itemID
            JOIN fields f ON f.fieldID = d.fieldID AND f.fieldName = 'title'
            JOIN itemDataValues v ON v.valueID = d.valueID
            WHERE LOWER(v.value) LIKE LOWER(?)
            LIMIT ?
        """
        try:
            with sqlite3.connect(uri, uri=True) as conn:
                rows = conn.execute(sql, (f"%{query}%", limit)).fetchall()
        except sqlite3.Error as exc:
            return f"ERROR: SQLite query failed: {exc}"
        if not rows:
            return f"No local Zotero items matched `{query}`."
        out = [f"### Local Zotero Matches for `{query}` ({len(rows)})"]
        for key, title in rows:
            out.append(f"- [key:`{key}`] **{title}**")
        return "\n".join(out)
