package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.UiState
import com.example.ui.theme.EmeraldHuman
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MutedSlateText

@Composable
fun DraftScreen(
  state: UiState,
  onPromptChange: (String) -> Unit,
  onDraftOutputChange: (String) -> Unit,
  onRunDraft: () -> Unit,
  onSendToDetect: () -> Unit,
  onClearDraft: () -> Unit,
  onOpenConfig: () -> Unit,
  onCopied: () -> Unit,
) {
  val context = LocalContext.current
  var showSystemPrompt by remember { mutableStateOf(false) }
  val isConfigured = state.config.openWebUiUrl.isNotBlank()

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
            text = "Draft Core",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
            text = "Open WebUI · ${state.config.llmModel}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        StatusPill(
          label = if (isConfigured) "LINKED" else "OFFLINE",
          dotColor = if (isConfigured) EmeraldHuman else MutedSlateText,
        )
      }
    }

    if (!isConfigured) {
      item {
        SetupCalloutCard(
          title = "Connect self-hosted LLM endpoint",
          body = stringResource(R.string.empty_draft_hint),
          actionLabel = "Configure Endpoint",
          onAction = onOpenConfig,
        )
      }
    }

    item {
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        onClick = { showSystemPrompt = !showSystemPrompt },
      ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stringResource(R.string.label_system_prompt),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
            )
            Icon(
              imageVector = if (showSystemPrompt) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          AnimatedVisibility(visible = showSystemPrompt) {
            Text(
              text = state.config.systemPrompt,
              style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(top = 8.dp),
            )
          }
        }
      }
    }

    item {
      OutlinedTextField(
        value = state.draftPrompt,
        onValueChange = onPromptChange,
        label = { Text("Research prompt / instruction") },
        placeholder = { Text(stringResource(R.string.hint_prompt)) },
        minLines = 3,
        maxLines = 6,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("draft_prompt_input"),
      )
      Spacer(Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Button(
          onClick = onRunDraft,
          enabled = state.draftPrompt.isNotBlank() && !state.isDrafting,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("draft_generate_button"),
        ) {
          if (state.isDrafting) {
            CircularProgressIndicator(
              modifier = Modifier.size(18.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
          } else {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.Send,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
          }
          Spacer(Modifier.width(8.dp))
          Text(if (state.isDrafting) "Drafting..." else stringResource(R.string.action_generate))
        }
        FilledTonalButton(
          onClick = onSendToDetect,
          enabled = state.draftOutput.isNotBlank() || state.draftPrompt.isNotBlank(),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .height(48.dp)
            .testTag("send_to_detect_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Radar,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.action_send_detect))
        }
      }
    }

    if (state.draftError != null) {
      item {
        ErrorBanner(message = state.draftError)
      }
    }

    item {
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      ) {
        Column(modifier = Modifier.padding(14.dp)) {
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
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = "Working Manuscript",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
            Row {
              IconButton(
                onClick = {
                  if (state.draftOutput.isNotBlank()) {
                    copyToClipboard(context, "Draft", state.draftOutput)
                    onCopied()
                  }
                },
                modifier = Modifier.testTag("copy_draft_button"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.ContentCopy,
                  contentDescription = stringResource(R.string.action_copy),
                  modifier = Modifier.size(20.dp),
                )
              }
              IconButton(
                onClick = onClearDraft,
                modifier = Modifier.testTag("clear_draft_button"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.DeleteOutline,
                  contentDescription = stringResource(R.string.cd_clear_text),
                  modifier = Modifier.size(20.dp),
                )
              }
            }
          }
          Spacer(Modifier.height(6.dp))
          OutlinedTextField(
            value = state.draftOutput,
            onValueChange = onDraftOutputChange,
            placeholder = {
              Text("Generated paragraphs or pasted manuscript text appear here. Use Cite to inject grounded inline citations.")
            },
            minLines = 7,
            maxLines = 18,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("draft_output_input"),
          )
        }
      }
    }

    if (state.injectedReferences.isNotEmpty()) {
      item {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "${stringResource(R.string.label_references)} (${state.injectedReferences.size})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              IconButton(
                onClick = {
                  val refs = state.injectedReferences.joinToString("\n\n") { it.formattedExport }
                  copyToClipboard(context, "References", refs)
                  onCopied()
                },
                modifier = Modifier.testTag("copy_references_button"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.ContentCopy,
                  contentDescription = stringResource(R.string.action_copy),
                  modifier = Modifier.size(18.dp),
                )
              }
            }
            state.injectedReferences.forEach { ref ->
              Column {
                Text(
                  text = "${ref.inlineCite} ${ref.title}",
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = FontWeight.Medium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                if (ref.doi.isNotBlank()) {
                  Text(
                    text = "DOI: ${ref.doi}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}
