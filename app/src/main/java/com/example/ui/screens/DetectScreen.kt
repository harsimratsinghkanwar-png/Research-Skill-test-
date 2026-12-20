package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DetectionResult
import com.example.data.ReviewResult
import com.example.data.StylometricReport
import com.example.ui.UiState
import com.example.ui.theme.AmberTertiary
import com.example.ui.theme.EmeraldHuman
import com.example.ui.theme.IndigoSecondary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MutedSlateText
import com.example.ui.theme.RoseAiFlag
import java.util.Locale
import kotlin.math.min

private val REVIEW_VENUES = listOf("Journal Article", "IEEE / ACM Conf.", "Thesis Chapter")

@Composable
fun DetectScreen(
  state: UiState,
  onInputChange: (String) -> Unit,
  onAttachDocument: (Uri) -> Unit,
  onClearDocument: () -> Unit,
  onModeChange: (String) -> Unit,
  onVenueChange: (String) -> Unit,
  onAnalyze: () -> Unit,
  onRunPeerReview: () -> Unit,
  onToggleRawJson: () -> Unit,
  onOpenConfig: () -> Unit,
  onCopied: () -> Unit,
) {
  val context = LocalContext.current
  val isConfigured = state.config.detectorUrl.isNotBlank() || state.config.openWebUiUrl.isNotBlank()
  val hasInput = state.detectInput.isNotBlank() || state.attachedDocument != null

  // Zero-permission Android Storage Access Framework document picker
  val filePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) onAttachDocument(uri)
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Detect & Review",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
            text = "Upload PDF/DOCX/TXT/MD · AI Check & Mock Peer Review",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        StatusPill(
          label = if (isConfigured) "READY" else "LOCAL",
          dotColor = if (isConfigured) EmeraldHuman else AmberTertiary,
        )
      }
    }

    if (!isConfigured) {
      item {
        SetupCalloutCard(
          title = "On-device pre-check ready · Link backend for AI/LLM",
          body = "Upload .txt/.md/.docx or paste text for instant local burstiness, TTR, citation, and repetition checks. Add your FastAPI or Open WebUI HTTPS URL in Stack › Config for Binoculars, Fast-DetectGPT, PDF parsing, and full mock peer review.",
          actionLabel = "Configure Endpoint",
          onAction = onOpenConfig,
        )
      }
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FilterChip(
          selected = state.detectMode == "fast_detect",
          onClick = { onModeChange("fast_detect") },
          label = { Text("fast_detect") },
          modifier = Modifier.testTag("mode_fast_detect_chip"),
        )
        FilterChip(
          selected = state.detectMode == "binoculars",
          onClick = { onModeChange("binoculars") },
          label = { Text("binoculars") },
          modifier = Modifier.testTag("mode_binoculars_chip"),
        )
        Spacer(Modifier.weight(1f))
        OutlinedButton(
          onClick = {
            filePicker.launch(
              arrayOf(
                "text/plain",
                "text/markdown",
                "application/pdf",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
              )
            )
          },
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier
            .height(48.dp)
            .testTag("upload_file_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.UploadFile,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(6.dp))
          Text("Upload")
        }
      }
    }

    val attached = state.attachedDocument
    if (attached != null) {
      item {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        ) {
          Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Description,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = attached.fileName,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
              Text(
                text = if (attached.extractedText != null) {
                  "${attached.sizeLabel} · parsed on-device"
                } else {
                  "${attached.sizeLabel} · multipart PDF upload (/v1/detect/file)"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
              )
            }
            IconButton(
              onClick = onClearDocument,
              modifier = Modifier.testTag("clear_attached_file"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "Remove attached file",
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }
    }

    item {
      OutlinedTextField(
        value = state.detectInput,
        onValueChange = onInputChange,
        label = { Text("Manuscript text (or upload PDF/DOCX/TXT/MD)") },
        placeholder = { Text(stringResource(R.string.hint_detect_text)) },
        minLines = 5,
        maxLines = 12,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("detect_input_field"),
      )
      Spacer(Modifier.height(10.dp))
      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(REVIEW_VENUES) { venue ->
          FilterChip(
            selected = state.reviewVenue == venue,
            onClick = { onVenueChange(venue) },
            label = { Text(venue) },
            modifier = Modifier.testTag("venue_chip_${venue.lowercase().replace(" ", "_")}"),
          )
        }
      }
      Spacer(Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Button(
          onClick = onAnalyze,
          enabled = hasInput && !state.isDetecting,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("detect_analyze_button"),
        ) {
          if (state.isDetecting) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
          } else {
            Icon(Icons.Outlined.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
          }
          Spacer(Modifier.width(6.dp))
          Text(if (state.isDetecting) "Scoring..." else "AI Plag Check")
        }
        FilledTonalButton(
          onClick = onRunPeerReview,
          enabled = hasInput && !state.isReviewing,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("mock_peer_review_button"),
        ) {
          if (state.isReviewing) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
            )
          } else {
            Icon(Icons.Outlined.RateReview, contentDescription = null, modifier = Modifier.size(18.dp))
          }
          Spacer(Modifier.width(6.dp))
          Text(if (state.isReviewing) "Reviewing..." else "Deep Review")
        }
      }
    }

    if (state.detectError != null) {
      item { ErrorBanner(message = state.detectError) }
    }
    if (state.reviewError != null) {
      item { ErrorBanner(message = state.reviewError) }
    }

    // Instant deterministic on-device stylometric & self-plag overlap card
    val local = state.localReport
    if (local != null) {
      item {
        LocalPreCheckCard(report = local)
      }
    }

    val review = state.reviewResult
    if (review != null) {
      item {
        PeerReviewCard(
          review = review,
          onCopy = {
            copyToClipboard(context, "Mock Peer Review", review.reviewMarkdown)
            onCopied()
          },
        )
      }
    }

    val result = state.detectResult
    if (result == null && local == null && review == null && state.detectError == null && state.reviewError == null) {
      item {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Shield,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
              modifier = Modifier.size(32.dp),
            )
            Text(
              text = "Upload a PDF, DOCX, TXT, or MD file (or paste text) to run instant local repetition checks, AI detection, and mock peer review.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    if (result != null) {
      item {
        DetectionResultCard(
          result = result,
          showRawJson = state.showRawJson,
          onToggleRawJson = onToggleRawJson,
        )
      }

      if (result.flaggedSegments.isNotEmpty()) {
        item {
          Text(
            text = "${stringResource(R.string.label_flagged_segments)} (${result.flaggedSegments.size})",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
          )
        }
        items(result.flaggedSegments) { seg ->
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, AmberTertiary.copy(alpha = 0.45f)),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "chars ${seg.startChar}–${seg.endChar} · ${seg.reason}",
                  style = MaterialTheme.typography.labelSmall,
                  color = AmberTertiary,
                )
                Text(
                  text = String.format(Locale.US, "%.4f", seg.score),
                  style = MaterialTheme.typography.labelMedium,
                  color = AmberTertiary,
                  fontWeight = FontWeight.SemiBold,
                )
              }
              Text(
                text = seg.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun LocalPreCheckCard(report: StylometricReport) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, IndigoSecondary.copy(alpha = 0.45f)),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Analytics,
            contentDescription = null,
            tint = IndigoSecondary,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = "On-Device Pre-Check",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
        StatusPill(label = "OFFLINE MATH", dotColor = IndigoSecondary)
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        StatChip("Words", report.wordCount.toString())
        StatChip("Burstiness σ", String.format(Locale.US, "%.1f", report.burstinessStd))
        StatChip("TTR", String.format(Locale.US, "%.2f", report.lexicalDiversityTtr))
        StatChip("Cites", report.citationMarkers.toString())
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      report.checklistNotes.forEach { note ->
        Text(
          text = "• $note",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (report.repeatedPhrases.isNotEmpty()) {
        Text(
          text = "Repeated 6-grams (internal overlap):",
          style = MaterialTheme.typography.labelMedium,
          color = AmberTertiary,
        )
        report.repeatedPhrases.forEach { rp ->
          Text(
            text = "${rp.count}×  \"${rp.phrase}\"",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }
    }
  }
}

@Composable
private fun StatChip(label: String, value: String) {
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(
      text = value,
      style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MutedSlateText,
    )
  }
}

@Composable
private fun PeerReviewCard(
  review: ReviewResult,
  onCopy: () -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Mock Peer Review · ${review.venue}",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = review.reviewerEngine + (review.filename?.let { " · $it" } ?: ""),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        IconButton(onClick = onCopy, modifier = Modifier.testTag("copy_peer_review_button")) {
          Icon(
            imageVector = Icons.Outlined.ContentCopy,
            contentDescription = stringResource(R.string.action_copy),
            modifier = Modifier.size(18.dp),
          )
        }
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Text(
        text = review.reviewMarkdown,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

@Composable
private fun DetectionResultCard(
  result: DetectionResult,
  showRawJson: Boolean,
  onToggleRawJson: () -> Unit,
) {
  val isAi = result.label.equals("AI", ignoreCase = true)
  val accent = if (isAi) RoseAiFlag else EmeraldHuman
  val trackColor = MaterialTheme.colorScheme.surfaceVariant
  val sweepFraction = if (result.modeUsed == "binoculars") {
    ((1.15 - result.score) / 0.50).coerceIn(0.08, 1.0).toFloat()
  } else {
    ((result.score + 2.5) / 7.5).coerceIn(0.08, 1.0).toFloat()
  }

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          StatusPill(label = result.label.uppercase(Locale.US), dotColor = accent)
          result.filename?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MutedSlateText)
          }
        }
        IconButton(
          onClick = onToggleRawJson,
          modifier = Modifier.testTag("toggle_json_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Code,
            contentDescription = stringResource(R.string.cd_toggle_json),
            tint = if (showRawJson) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Box(
          modifier = Modifier.size(110.dp),
          contentAlignment = Alignment.Center,
        ) {
          Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 10.dp.toPx()
            val arcSize = min(size.width, size.height) - strokeWidth
            val topLeft = Offset((size.width - arcSize) / 2f, (size.height - arcSize) / 2f)
            drawArc(
              color = trackColor,
              startAngle = 140f,
              sweepAngle = 260f,
              useCenter = false,
              topLeft = topLeft,
              size = Size(arcSize, arcSize),
              style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            drawArc(
              color = accent,
              startAngle = 140f,
              sweepAngle = 260f * sweepFraction,
              useCenter = false,
              topLeft = topLeft,
              size = Size(arcSize, arcSize),
              style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
          }
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
              text = String.format(Locale.US, "%.3f", result.score),
              style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
              fontWeight = FontWeight.Bold,
              color = accent,
            )
            Text(
              text = "SCORE",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          MetricRow("Threshold", String.format(Locale.US, "%.4f", result.threshold))
          MetricRow("Tokens", result.tokens.toString())
          MetricRow("Mode", result.modeUsed)
          MetricRow("Quant", result.quantized)
        }
      }

      if (result.fallbackTriggered) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.tertiaryContainer,
        ) {
          Text(
            text = "HW Guard active: automatic fallback triggered due to VRAM / OOM guard.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      if (showRawJson) {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLowest,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Text(
            text = result.rawJson,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
              .horizontalScroll(rememberScrollState())
              .padding(12.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun MetricRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurface,
      fontWeight = FontWeight.SemiBold,
    )
  }
}
