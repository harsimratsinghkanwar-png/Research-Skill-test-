package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import kotlin.math.sqrt
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

data class UploadedDocument(
  val fileName: String,
  val mimeType: String,
  val bytes: ByteArray,
  val extractedText: String?, // null for binary PDF until server pypdf parses it
  val sizeLabel: String,
)

data class RepeatedPhraseInfo(
  val phrase: String,
  val count: Int,
)

data class StylometricReport(
  val wordCount: Int,
  val sentenceCount: Int,
  val avgSentenceWords: Double,
  val burstinessStd: Double,
  val lexicalDiversityTtr: Double,
  val citationMarkers: Int,
  val hedgeCount: Int,
  val repeatedPhrases: List<RepeatedPhraseInfo>,
  val checklistNotes: List<String>,
)

object ManuscriptAnalyzer {
  private const val MAX_BYTES = 15 * 1024 * 1024
  private val WORD_RE = Regex("[A-Za-z0-9'-]+")
  private val SENT_RE = Regex("(?<=[.!?])\\s+|\\n{2,}")
  private val CITE_RE = Regex("\\([A-Z][A-Za-z&.,\\s]+(?:19|20)\\d{2}[a-z]?\\)|\\[[0-9,\\s–-]+\\]")
  private val HEDGE_RE = Regex(
    "\\b(furthermore|moreover|consequently|therefore|additionally|nevertheless|overall|in conclusion|it is important to note|plays a crucial role|delves? into|underscores?)\\b",
    RegexOption.IGNORE_CASE,
  )

  fun readUri(context: Context, uri: Uri): Result<UploadedDocument> = runCatching {
    val resolver = context.contentResolver
    val mime = resolver.getType(uri) ?: "application/octet-stream"
    var name = "manuscript.txt"
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) {
        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0) {
          cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { name = it }
        }
      }
    }
    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
      ?: error("Unable to open selected file.")
    if (bytes.size > MAX_BYTES) {
      error("File exceeds 15 MB limit.")
    }
    val lower = name.lowercase()
    val extracted = when {
      lower.endsWith(".docx") || mime.contains("wordprocessingml") -> extractDocxText(bytes)
      lower.endsWith(".pdf") || mime == "application/pdf" -> null // Sent as multipart to FastAPI pypdf
      else -> bytes.toString(Charsets.UTF_8).trim()
    }
    val sizeLabel = when {
      bytes.size >= 1024 * 1024 -> String.format("%.1f MB", bytes.size / (1024f * 1024f))
      bytes.size >= 1024 -> "${bytes.size / 1024} KB"
      else -> "${bytes.size} B"
    }
    UploadedDocument(
      fileName = name,
      mimeType = mime,
      bytes = bytes,
      extractedText = extracted,
      sizeLabel = sizeLabel,
    )
  }

  private fun extractDocxText(bytes: ByteArray): String {
    val sb = StringBuilder()
    ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        if (entry.name == "word/document.xml") {
          val factory = XmlPullParserFactory.newInstance()
          val parser = factory.newPullParser()
          parser.setInput(zis, "UTF-8")
          var event = parser.eventType
          var inTextTag = false
          while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
              XmlPullParser.START_TAG -> {
                if (parser.name == "t" || parser.name.endsWith(":t")) inTextTag = true
              }
              XmlPullParser.TEXT -> {
                if (inTextTag) sb.append(parser.text)
              }
              XmlPullParser.END_TAG -> {
                val tag = parser.name
                if (tag == "t" || tag.endsWith(":t")) inTextTag = false
                if (tag == "p" || tag.endsWith(":p")) sb.append("\n\n")
              }
            }
            event = parser.next()
          }
          break
        }
        entry = zis.nextEntry
      }
    }
    return sb.toString().trim()
  }

  fun analyzeLocal(text: String): StylometricReport? {
    val clean = text.trim()
    if (clean.length < 20) return null
    val words = WORD_RE.findAll(clean).map { it.value.lowercase() }.toList()
    val wordCount = words.size
    if (wordCount == 0) return null
    val sentences = SENT_RE.split(clean)
      .map { it.trim() }
      .filter { WORD_RE.findAll(it).count() >= 3 }
    val lengths = sentences.map { WORD_RE.findAll(it).count() }.ifEmpty { listOf(wordCount) }
    val avg = lengths.average()
    val variance = lengths.sumOf { (it - avg) * (it - avg) } / lengths.size
    val std = sqrt(variance)
    val ttr = words.toSet().size.toDouble() / wordCount.toDouble()
    val citations = CITE_RE.findAll(clean).count()
    val hedges = HEDGE_RE.findAll(clean).count()

    // 6-gram internal repetition / self-plagiarism check
    val gramCounts = mutableMapOf<String, Int>()
    if (wordCount >= 6) {
      for (i in 0..(wordCount - 6)) {
        val gram = words.subList(i, i + 6).joinToString(" ")
        gramCounts[gram] = (gramCounts[gram] ?: 0) + 1
      }
    }
    val repeated = gramCounts.entries
      .filter { it.value >= 2 }
      .sortedByDescending { it.value }
      .take(5)
      .map { RepeatedPhraseInfo(it.key, it.value) }

    val notes = buildList {
      if (std < 5.5 && sentences.size >= 4) {
        add("Low sentence burstiness (σ=%.1f). Vary short assertions with complex clauses.".format(std))
      }
      if (ttr < 0.42 && wordCount >= 120) {
        add("Low lexical diversity (TTR=%.2f). Watch for repetitive phrasing.".format(ttr))
      }
      if (citations == 0 && wordCount >= 120) {
        add("No in-text citations detected. Ground claims using Cite (Zotero API v3).")
      }
      if (hedges >= 4) {
        add("High formulaic transition density ($hedges markers, e.g., 'moreover/furthermore/crucial').")
      }
      if (repeated.isNotEmpty()) {
        add("${repeated.size} repeated 6-word phrase(s) flagged for internal overlap.")
      }
      if (isEmpty()) {
        add("Baseline structure & cadence look healthy. Run server AI Detect / Mock Peer Review for deep scoring.")
      }
    }

    return StylometricReport(
      wordCount = wordCount,
      sentenceCount = sentences.size,
      avgSentenceWords = avg,
      burstinessStd = std,
      lexicalDiversityTtr = ttr,
      citationMarkers = citations,
      hedgeCount = hedges,
      repeatedPhrases = repeated,
      checklistNotes = notes,
    )
  }
}
