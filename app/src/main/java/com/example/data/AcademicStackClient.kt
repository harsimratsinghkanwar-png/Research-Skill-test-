package com.example.data

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class FlaggedSegmentResult(
  val text: String,
  val score: Double,
  val startChar: Int,
  val endChar: Int,
  val reason: String,
)

data class DetectionResult(
  val score: Double,
  val label: String,
  val threshold: Double,
  val tokens: Int,
  val modeUsed: String,
  val quantized: String,
  val fallbackTriggered: Boolean,
  val flaggedSegments: List<FlaggedSegmentResult>,
  val rawJson: String,
  val filename: String? = null,
  val extractedChars: Int? = null,
)

data class ReviewResult(
  val venue: String,
  val filename: String?,
  val reviewerEngine: String,
  val wordCount: Int,
  val sentenceCount: Int,
  val burstinessStd: Double,
  val lexicalDiversityTtr: Double,
  val citationMarkers: Int,
  val repeatedPhrases: List<RepeatedPhraseInfo>,
  val aiDetection: DetectionResult?,
  val reviewMarkdown: String,
)

data class ZoteroCitationItem(
  val key: String,
  val inlineCite: String,
  val title: String,
  val authors: String,
  val year: String,
  val doi: String,
  val formattedExport: String,
)

data class HealthReport(
  val detectorOk: Boolean,
  val detectorDetail: String,
  val llmOk: Boolean,
  val llmDetail: String,
)

class AcademicStackClient {
  private val jsonMedia = "application/json; charset=utf-8".toMediaType()
  private val http = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(180, TimeUnit.SECONDS)
    .writeTimeout(30, TimeUnit.SECONDS)
    .build()

  suspend fun checkHealth(config: StackConfig): HealthReport = withContext(Dispatchers.IO) {
    val detRes = if (config.detectorUrl.isBlank()) {
      false to "URL not configured"
    } else {
      runCatching {
        val url = "${config.detectorUrl.trimEnd('/')}/health"
        val req = Request.Builder().url(url).get().build()
        http.newCall(req).execute().use { resp ->
          if (resp.isSuccessful) true to "HTTP ${resp.code} OK" else false to "HTTP ${resp.code}"
        }
      }.getOrElse { false to (it.message ?: "Unreachable") }
    }

    val llmRes = if (config.openWebUiUrl.isBlank()) {
      false to "URL not configured"
    } else {
      runCatching {
        val url = "${config.openWebUiUrl.trimEnd('/')}/health"
        val req = Request.Builder().url(url).get().build()
        http.newCall(req).execute().use { resp ->
          if (resp.isSuccessful) true to "HTTP ${resp.code} OK" else false to "HTTP ${resp.code}"
        }
      }.getOrElse { false to (it.message ?: "Unreachable") }
    }

    HealthReport(
      detectorOk = detRes.first,
      detectorDetail = detRes.second,
      llmOk = llmRes.first,
      llmDetail = llmRes.second,
    )
  }

  suspend fun runDetect(
    config: StackConfig,
    text: String,
    mode: String,
  ): Result<DetectionResult> = withContext(Dispatchers.IO) {
    if (config.detectorUrl.isBlank()) {
      return@withContext Result.failure(
        IllegalStateException("Detector URL not set. Configure your Tailscale/Cloudflare HTTPS endpoint in Stack › Config.")
      )
    }
    runCatching {
      val base = config.detectorUrl.trimEnd('/')
      val payload = JSONObject()
        .put("text", text)
        .put("mode", mode)
        .toString()

      val reqBuilder = Request.Builder()
        .url("$base/v1/detect")
        .post(payload.toRequestBody(jsonMedia))
      if (config.detectorApiKey.isNotBlank()) {
        reqBuilder.header("Authorization", "Bearer ${config.detectorApiKey}")
      }

      http.newCall(reqBuilder.build()).execute().use { resp ->
        val body = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
          throw IllegalStateException("Detector HTTP ${resp.code}: ${body.take(240)}")
        }
        val json = JSONObject(body)
        parseDetectionJson(json, mode)
      }
    }
  }

  private fun parseDetectionJson(json: JSONObject, fallbackMode: String): DetectionResult {
    val segArray = json.optJSONArray("flagged_segments") ?: JSONArray()
    val segments = buildList {
      for (i in 0 until segArray.length()) {
        val s = segArray.getJSONObject(i)
        add(
          FlaggedSegmentResult(
            text = s.optString("text"),
            score = s.optDouble("score", 0.0),
            startChar = s.optInt("start_char", 0),
            endChar = s.optInt("end_char", 0),
            reason = s.optString("reason", "flagged"),
          )
        )
      }
    }
    val fn = json.optString("filename").takeIf { it.isNotBlank() && it != "null" }
    val chars = if (json.has("extracted_chars") && !json.isNull("extracted_chars")) json.optInt("extracted_chars") else null
    return DetectionResult(
      score = json.optDouble("score", 0.0),
      label = json.optString("label", "HUMAN"),
      threshold = json.optDouble("threshold", 0.0),
      tokens = json.optInt("tokens", 0),
      modeUsed = json.optString("mode_used", fallbackMode),
      quantized = json.optString("quantized", "unknown"),
      fallbackTriggered = json.optBoolean("fallback_triggered", false),
      flaggedSegments = segments,
      rawJson = json.toString(2),
      filename = fn,
      extractedChars = chars,
    )
  }

  suspend fun uploadFileForDetect(
    config: StackConfig,
    doc: UploadedDocument,
    mode: String,
  ): Result<DetectionResult> = withContext(Dispatchers.IO) {
    if (config.detectorUrl.isBlank()) {
      return@withContext Result.failure(
        IllegalStateException("Detector URL not set. Configure your FastAPI endpoint in Stack › Config to score uploaded files (including PDFs).")
      )
    }
    runCatching {
      val base = config.detectorUrl.trimEnd('/')
      val body = MultipartBody.Builder()
        .setType(MultipartBody.FORM)
        .addFormDataPart(
          "file",
          doc.fileName,
          doc.bytes.toRequestBody(doc.mimeType.toMediaType()),
        )
        .addFormDataPart("mode", mode)
        .build()

      val reqBuilder = Request.Builder()
        .url("$base/v1/detect/file")
        .post(body)
      if (config.detectorApiKey.isNotBlank()) {
        reqBuilder.header("Authorization", "Bearer ${config.detectorApiKey}")
      }

      http.newCall(reqBuilder.build()).execute().use { resp ->
        val raw = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
          throw IllegalStateException("Upload Detect HTTP ${resp.code}: ${raw.take(240)}")
        }
        parseDetectionJson(JSONObject(raw), mode)
      }
    }
  }

  suspend fun runPeerReview(
    config: StackConfig,
    text: String,
    venue: String,
    mode: String,
    attachedDoc: UploadedDocument? = null,
  ): Result<ReviewResult> = withContext(Dispatchers.IO) {
    if (config.detectorUrl.isNotBlank()) {
      return@withContext runCatching {
        val base = config.detectorUrl.trimEnd('/')
        val reqBuilder = Request.Builder()
        if (attachedDoc != null && attachedDoc.extractedText == null) {
          // Binary PDF -> multipart /v1/review/file
          val form = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
              "file",
              attachedDoc.fileName,
              attachedDoc.bytes.toRequestBody(attachedDoc.mimeType.toMediaType()),
            )
            .addFormDataPart("venue", venue)
            .addFormDataPart("run_ai_detect", "true")
            .addFormDataPart("detect_mode", mode)
            .build()
          reqBuilder.url("$base/v1/review/file").post(form)
        } else {
          val payload = JSONObject()
            .put("text", text)
            .put("venue", venue)
            .put("run_ai_detect", true)
            .put("detect_mode", mode)
            .toString()
          reqBuilder.url("$base/v1/review").post(payload.toRequestBody(jsonMedia))
        }
        if (config.detectorApiKey.isNotBlank()) {
          reqBuilder.header("Authorization", "Bearer ${config.detectorApiKey}")
        }
        http.newCall(reqBuilder.build()).execute().use { resp ->
          val raw = resp.body?.string().orEmpty()
          if (!resp.isSuccessful) {
            throw IllegalStateException("Review HTTP ${resp.code}: ${raw.take(240)}")
          }
          val json = JSONObject(raw)
          val repArr = json.optJSONArray("repeated_phrases") ?: JSONArray()
          val reps = buildList {
            for (i in 0 until repArr.length()) {
              val r = repArr.getJSONObject(i)
              add(RepeatedPhraseInfo(r.optString("phrase"), r.optInt("count", 2)))
            }
          }
          val detObj = json.optJSONObject("ai_detection")
          ReviewResult(
            venue = json.optString("venue", venue),
            filename = json.optString("filename").takeIf { it.isNotBlank() && it != "null" },
            reviewerEngine = json.optString("reviewer_engine", "ollama"),
            wordCount = json.optInt("word_count", 0),
            sentenceCount = json.optInt("sentence_count", 0),
            burstinessStd = json.optDouble("sentence_burstiness_std", 0.0),
            lexicalDiversityTtr = json.optDouble("lexical_diversity_ttr", 0.0),
            citationMarkers = json.optInt("citation_markers", 0),
            repeatedPhrases = reps,
            aiDetection = detObj?.let { parseDetectionJson(it, mode) },
            reviewMarkdown = json.optString("review_markdown"),
          )
        }
      }
    }

    // Fallback: route directly through Open WebUI / Ollama if only LLM endpoint is linked
    if (config.openWebUiUrl.isNotBlank() && text.isNotBlank()) {
      val local = ManuscriptAnalyzer.analyzeLocal(text)
      val prompt = buildString {
        appendLine("Act as a rigorous anonymous peer reviewer for a $venue.")
        appendLine("Return structured Markdown: 1. Summary, 2. Strengths, 3. Major Revisions, 4. Minor Revisions, 5. AI-Likeness & Integrity Notes, 6. Recommendation.")
        appendLine("--- MANUSCRIPT ---")
        appendLine(text.take(14000))
      }
      return@withContext generateDraft(config, prompt, "").map { md ->
        ReviewResult(
          venue = venue,
          filename = attachedDoc?.fileName,
          reviewerEngine = "openwebui:${config.llmModel}",
          wordCount = local?.wordCount ?: 0,
          sentenceCount = local?.sentenceCount ?: 0,
          burstinessStd = local?.burstinessStd ?: 0.0,
          lexicalDiversityTtr = local?.lexicalDiversityTtr ?: 0.0,
          citationMarkers = local?.citationMarkers ?: 0,
          repeatedPhrases = local?.repeatedPhrases.orEmpty(),
          aiDetection = null,
          reviewMarkdown = md,
        )
      }
    }

    Result.failure(
      IllegalStateException("Configure your FastAPI Detector URL (or Open WebUI URL) in Stack › Config for full LLM mock peer review. Instant local pre-check metrics are shown above.")
    )
  }

  suspend fun generateDraft(
    config: StackConfig,
    prompt: String,
    existingDraft: String,
  ): Result<String> = withContext(Dispatchers.IO) {
    if (config.openWebUiUrl.isBlank()) {
      return@withContext Result.failure(
        IllegalStateException("Open WebUI / Ollama URL not set. Configure your HTTPS endpoint in Stack › Config.")
      )
    }
    runCatching {
      val base = config.openWebUiUrl.trimEnd('/')
      val messages = JSONArray()
        .put(JSONObject().put("role", "system").put("content", config.systemPrompt))
      if (existingDraft.isNotBlank()) {
        messages.put(JSONObject().put("role", "assistant").put("content", existingDraft))
      }
      messages.put(JSONObject().put("role", "user").put("content", prompt))

      // Open WebUI exposes OpenAI-compatible /api/chat/completions; Ollama exposes /api/chat & /v1/chat/completions
      val endpoint = "$base/api/chat/completions"
      val payload = JSONObject()
        .put("model", config.llmModel.ifBlank { "qwen2.5:7b-instruct-q4_K_M" })
        .put("messages", messages)
        .put("stream", false)
        .toString()

      val reqBuilder = Request.Builder()
        .url(endpoint)
        .post(payload.toRequestBody(jsonMedia))
      if (config.openWebUiApiKey.isNotBlank()) {
        reqBuilder.header("Authorization", "Bearer ${config.openWebUiApiKey}")
      }

      http.newCall(reqBuilder.build()).execute().use { resp ->
        val body = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
          throw IllegalStateException("LLM HTTP ${resp.code}: ${body.take(240)}")
        }
        val json = JSONObject(body)
        val choices = json.optJSONArray("choices")
        if (choices != null && choices.length() > 0) {
          choices.getJSONObject(0).getJSONObject("message").optString("content").trim()
        } else {
          json.optJSONObject("message")?.optString("content")?.trim()
            ?: throw IllegalStateException("Unexpected chat response payload.")
        }
      }
    }
  }

  suspend fun searchZotero(
    config: StackConfig,
    query: String,
    formatStyle: String,
    limit: Int = 8,
  ): Result<List<ZoteroCitationItem>> = withContext(Dispatchers.IO) {
    if (config.zoteroLibId.isBlank() || config.zoteroApiKey.isBlank()) {
      return@withContext Result.failure(
        IllegalStateException("Zotero Library ID & API Key required. Set them in Stack › Config.")
      )
    }
    runCatching {
      val scope = if (config.zoteroLibType.startsWith("group", ignoreCase = true)) "groups" else "users"
      val baseUrl = "https://api.zotero.org/$scope/${config.zoteroLibId}/items"
      val metaHttpUrl = baseUrl.toHttpUrlOrNull()!!.newBuilder()
        .addQueryParameter("q", query)
        .addQueryParameter("limit", limit.toString())
        .addQueryParameter("itemType", "-attachment || note")
        .addQueryParameter("format", "json")
        .build()

      val metaReq = Request.Builder()
        .url(metaHttpUrl)
        .header("Zotero-API-Version", "3")
        .header("Zotero-API-Key", config.zoteroApiKey)
        .get()
        .build()

      val itemsArray = http.newCall(metaReq).execute().use { resp ->
        val body = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
          throw IllegalStateException("Zotero API HTTP ${resp.code}: ${body.take(200)}")
        }
        JSONArray(body)
      }

      val fmt = if (formatStyle.equals("csljson", ignoreCase = true)) "csljson" else "bibtex"
      val results = mutableListOf<ZoteroCitationItem>()
      for (i in 0 until itemsArray.length()) {
        val obj = itemsArray.getJSONObject(i)
        val key = obj.optString("key")
        val data = obj.optJSONObject("data") ?: JSONObject()
        val creators = data.optJSONArray("creators") ?: JSONArray()
        val authorList = buildList {
          for (c in 0 until creators.length()) {
            val cr = creators.getJSONObject(c)
            val name = cr.optString("lastName").ifBlank { cr.optString("name") }
            if (name.isNotBlank()) add(name)
          }
        }
        val authorLabel = when (authorList.size) {
          0 -> "Unknown"
          1 -> authorList[0]
          2 -> "${authorList[0]} & ${authorList[1]}"
          else -> "${authorList[0]} et al."
        }
        val rawDate = data.optString("date")
        val yearMatch = Regex("\\b(19|20)\\d{2}\\b").find(rawDate)
        val year = yearMatch?.value ?: "n.d."
        val title = data.optString("title", "Untitled")
        val doi = data.optString("DOI")

        // Fetch per-item BibTeX or CSL-JSON directly from Zotero v3
        val exportUrl = "$baseUrl/$key?format=$fmt"
        val exportReq = Request.Builder()
          .url(exportUrl)
          .header("Zotero-API-Version", "3")
          .header("Zotero-API-Key", config.zoteroApiKey)
          .get()
          .build()
        val exportText = runCatching {
          http.newCall(exportReq).execute().use { r ->
            if (r.isSuccessful) r.body?.string()?.trim().orEmpty() else ""
          }
        }.getOrDefault("")

        results.add(
          ZoteroCitationItem(
            key = key,
            inlineCite = "($authorLabel, $year)",
            title = title,
            authors = if (authorList.isEmpty()) "Unknown" else authorList.joinToString(", "),
            year = year,
            doi = doi,
            formattedExport = exportText.ifBlank { "% $authorLabel ($year). $title." },
          )
        )
      }
      results
    }
  }
}
