package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.StackAssets
import com.example.data.StackConfig
import com.example.ui.UiState
import com.example.ui.theme.AmberTertiary
import com.example.ui.theme.EmeraldHuman
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.RoseAiFlag

@Composable
fun StackScreen(
  state: UiState,
  onSelectSubTab: (Int) -> Unit,
  onSelectDeliverable: (String) -> Unit,
  onSaveConfig: (StackConfig) -> Unit,
  onPingHealth: () -> Unit,
  onCopied: () -> Unit,
) {
  val context = LocalContext.current
  val subTabs = listOf(
    stringResource(R.string.tab_bundle),
    stringResource(R.string.tab_tiers),
    stringResource(R.string.tab_config),
  )

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Column {
        Text(
          text = "OSS Stack",
          style = MaterialTheme.typography.headlineSmall,
          color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
          text = "Self-hosted deliverables · 100% OSS · zero paid APIs",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Spacer(Modifier.height(12.dp))
      SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        subTabs.forEachIndexed { idx, label ->
          SegmentedButton(
            selected = state.stackSubTab == idx,
            onClick = { onSelectSubTab(idx) },
            shape = SegmentedButtonDefaults.itemShape(index = idx, count = subTabs.size),
            modifier = Modifier.testTag("stack_subtab_$idx"),
          ) {
            Text(label)
          }
        }
      }
    }

    when (state.stackSubTab) {
      0 -> {
        item {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.deliverables, key = { it.id }) { file ->
              FilterChip(
                selected = file.id == state.selectedDeliverableId,
                onClick = { onSelectDeliverable(file.id) },
                label = { Text("[${file.id}] ${file.displayPath.substringAfterLast('/')}") },
                modifier = Modifier.testTag("deliverable_chip_${file.id}"),
              )
            }
          }
        }

        val activeFile = state.deliverables.firstOrNull { it.id == state.selectedDeliverableId }
          ?: state.deliverables.firstOrNull()
        if (activeFile != null) {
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
                  Column(modifier = Modifier.weight(1f)) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      StatusPill(
                        label = activeFile.roleTag,
                        dotColor = MaterialTheme.colorScheme.primary,
                      )
                      Text(
                        text = "[${activeFile.id}] ${activeFile.displayPath}",
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.onSurface,
                      )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                      text = activeFile.summary,
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.End,
                ) {
                  IconButton(
                    onClick = {
                      copyToClipboard(context, activeFile.displayPath, activeFile.content)
                      onCopied()
                    },
                    modifier = Modifier.testTag("copy_deliverable_button"),
                  ) {
                    Icon(
                      imageVector = Icons.Outlined.ContentCopy,
                      contentDescription = stringResource(R.string.cd_copy_file),
                      modifier = Modifier.size(20.dp),
                    )
                  }
                  IconButton(
                    onClick = { shareText(context, activeFile.displayPath, activeFile.content) },
                    modifier = Modifier.testTag("share_deliverable_button"),
                  ) {
                    Icon(
                      imageVector = Icons.Outlined.Share,
                      contentDescription = stringResource(R.string.cd_share_file),
                      modifier = Modifier.size(20.dp),
                    )
                  }
                }
                Surface(
                  modifier = Modifier.fillMaxWidth(),
                  shape = RoundedCornerShape(10.dp),
                  color = MaterialTheme.colorScheme.surfaceContainerLowest,
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                  Text(
                    text = activeFile.content,
                    style = MaterialTheme.typography.labelSmall.copy(
                      fontFamily = JetBrainsMonoFamily,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                      .horizontalScroll(rememberScrollState())
                      .padding(12.dp),
                  )
                }
              }
            }
          }

          item {
            FilledTonalButton(
              onClick = {
                val bundle = state.deliverables.joinToString("\n\n") {
                  "### [${it.id}] ${it.displayPath}\n${it.content}"
                }
                shareText(context, "OSS Academic Stack Bundle (F1–F6)", bundle)
              },
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("share_all_bundle_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Share,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(8.dp))
              Text("Share Complete Bundle (F1–F6)")
            }
          }
        }
      }

      1 -> {
        items(StackAssets.hardwareTiers, key = { it.tier }) { spec ->
          val badgeColor = when (spec.tier) {
            "24GB_VRAM" -> EmeraldHuman
            "8GB_VRAM" -> MaterialTheme.colorScheme.primary
            else -> AmberTertiary
          }
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f)),
          ) {
            Column(
              modifier = Modifier.padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Memory,
                  contentDescription = null,
                  tint = badgeColor,
                  modifier = Modifier.size(20.dp),
                )
                Text(
                  text = spec.tier,
                  style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                  fontWeight = FontWeight.Bold,
                  color = badgeColor,
                )
              }
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
              TierField("LLM Stack", spec.llmStack)
              TierField("Detector", spec.detectorModel)
              TierField("Quant", spec.quantization)
              TierField("Mode / Fallback", spec.modeAndOffload)
            }
          }
        }
        item {
          Text(
            text = "*8GB_VRAM defaults to fast_detect (gpt-neo-2.7B). Selecting binoculars forces 4-bit BNB NF4 with automatic OOM fallback to fast_detect/CPU.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      2 -> {
        item {
          ConfigFormCard(
            config = state.config,
            isPinging = state.isPinging,
            healthReport = state.healthReport,
            onSave = onSaveConfig,
            onPing = onPingHealth,
          )
        }
      }
    }
  }
}

@Composable
private fun TierField(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.weight(0.36f),
    )
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.weight(0.64f),
    )
  }
}

@Composable
private fun ConfigFormCard(
  config: StackConfig,
  isPinging: Boolean,
  healthReport: com.example.data.HealthReport?,
  onSave: (StackConfig) -> Unit,
  onPing: () -> Unit,
) {
  var webUiUrl by remember(config.openWebUiUrl) { mutableStateOf(config.openWebUiUrl) }
  var webUiKey by remember(config.openWebUiApiKey) { mutableStateOf(config.openWebUiApiKey) }
  var llmModel by remember(config.llmModel) { mutableStateOf(config.llmModel) }
  var detectorUrl by remember(config.detectorUrl) { mutableStateOf(config.detectorUrl) }
  var detectorKey by remember(config.detectorApiKey) { mutableStateOf(config.detectorApiKey) }
  var detectorMode by remember(config.detectorMode) { mutableStateOf(config.detectorMode) }
  var zoteroId by remember(config.zoteroLibId) { mutableStateOf(config.zoteroLibId) }
  var zoteroKey by remember(config.zoteroApiKey) { mutableStateOf(config.zoteroApiKey) }
  var zoteroType by remember(config.zoteroLibType) { mutableStateOf(config.zoteroLibType) }

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = stringResource(R.string.label_endpoints),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
      )
      OutlinedTextField(
        value = webUiUrl,
        onValueChange = { webUiUrl = it },
        label = { Text("Open WebUI / Ollama HTTPS URL") },
        placeholder = { Text("https://node.tailnet.ts.net") },
        singleLine = true,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("config_webui_url"),
      )
      OutlinedTextField(
        value = webUiKey,
        onValueChange = { webUiKey = it },
        label = { Text("Open WebUI API Key (optional)") },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
        value = llmModel,
        onValueChange = { llmModel = it },
        label = { Text("Default LLM Model") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Text(
        text = stringResource(R.string.label_detector_opts),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
      )
      OutlinedTextField(
        value = detectorUrl,
        onValueChange = { detectorUrl = it },
        label = { Text("FastAPI Detector HTTPS URL") },
        placeholder = { Text("https://node.tailnet.ts.net:8443") },
        singleLine = true,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("config_detector_url"),
      )
      OutlinedTextField(
        value = detectorKey,
        onValueChange = { detectorKey = it },
        label = { Text("DETECTOR_API_KEY (optional)") },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
          selected = detectorMode == "fast_detect",
          onClick = { detectorMode = "fast_detect" },
          label = { Text("fast_detect") },
        )
        FilterChip(
          selected = detectorMode == "binoculars",
          onClick = { detectorMode = "binoculars" },
          label = { Text("binoculars") },
        )
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Text(
        text = stringResource(R.string.label_zotero_creds),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
      )
      OutlinedTextField(
        value = zoteroId,
        onValueChange = { zoteroId = it },
        label = { Text("ZOTERO_LIB_ID") },
        singleLine = true,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("config_zotero_id"),
      )
      OutlinedTextField(
        value = zoteroKey,
        onValueChange = { zoteroKey = it },
        label = { Text("ZOTERO_API_KEY") },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("config_zotero_key"),
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
          selected = zoteroType == "user",
          onClick = { zoteroType = "user" },
          label = { Text("user") },
        )
        FilterChip(
          selected = zoteroType == "group",
          onClick = { zoteroType = "group" },
          label = { Text("group") },
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Button(
          onClick = {
            onSave(
              config.copy(
                openWebUiUrl = webUiUrl,
                openWebUiApiKey = webUiKey,
                llmModel = llmModel,
                detectorUrl = detectorUrl,
                detectorApiKey = detectorKey,
                detectorMode = detectorMode,
                zoteroLibId = zoteroId,
                zoteroApiKey = zoteroKey,
                zoteroLibType = zoteroType,
              )
            )
          },
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("config_save_button"),
        ) {
          Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.action_save))
        }
        FilledTonalButton(
          onClick = onPing,
          enabled = !isPinging,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .height(48.dp)
            .testTag("config_ping_button"),
        ) {
          if (isPinging) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
          } else {
            Icon(Icons.Outlined.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
          }
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.action_ping))
        }
      }

      if (healthReport != null) {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLowest,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("Open WebUI /health", style = MaterialTheme.typography.labelMedium)
              Text(
                healthReport.llmDetail,
                style = MaterialTheme.typography.labelSmall,
                color = if (healthReport.llmOk) EmeraldHuman else RoseAiFlag,
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("AI Detector /health", style = MaterialTheme.typography.labelMedium)
              Text(
                healthReport.detectorDetail,
                style = MaterialTheme.typography.labelSmall,
                color = if (healthReport.detectorOk) EmeraldHuman else RoseAiFlag,
              )
            }
          }
        }
      }
    }
  }
}
