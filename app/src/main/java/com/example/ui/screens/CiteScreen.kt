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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ZoteroCitationItem
import com.example.ui.UiState
import com.example.ui.theme.EmeraldHuman
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MutedSlateText

@Composable
fun CiteScreen(
  state: UiState,
  onQueryChange: (String) -> Unit,
  onFormatChange: (String) -> Unit,
  onSearch: () -> Unit,
  onInsertCitation: (ZoteroCitationItem) -> Unit,
  onOpenConfig: () -> Unit,
  onCopied: () -> Unit,
) {
  val context = LocalContext.current
  val isConfigured = state.config.zoteroLibId.isNotBlank() && state.config.zoteroApiKey.isNotBlank()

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
            text = "Zotero Bridge",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
            text = "Web API v3 · ${state.config.zoteroLibType} library",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        StatusPill(
          label = if (isConfigured) "KEY SET" else "UNSET",
          dotColor = if (isConfigured) EmeraldHuman else MutedSlateText,
        )
      }
    }

    if (!isConfigured) {
      item {
        SetupCalloutCard(
          title = "Configure Zotero API v3 credentials",
          body = stringResource(R.string.empty_zotero_hint),
          actionLabel = "Add Credentials",
          onAction = onOpenConfig,
        )
      }
    }

    item {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
          selected = state.citeFormat == "bibtex",
          onClick = { onFormatChange("bibtex") },
          label = { Text("BibTeX") },
          modifier = Modifier.testTag("cite_format_bibtex"),
        )
        FilterChip(
          selected = state.citeFormat == "csljson",
          onClick = { onFormatChange("csljson") },
          label = { Text("CSL-JSON") },
          modifier = Modifier.testTag("cite_format_csljson"),
        )
      }
      Spacer(Modifier.height(8.dp))
      OutlinedTextField(
        value = state.citeQuery,
        onValueChange = onQueryChange,
        label = { Text("Search query") },
        placeholder = { Text(stringResource(R.string.hint_zotero_query)) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("zotero_query_input"),
      )
      Spacer(Modifier.height(10.dp))
      Button(
        onClick = onSearch,
        enabled = state.citeQuery.isNotBlank() && !state.isSearchingCite,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .fillMaxWidth()
          .height(48.dp)
          .testTag("zotero_search_button"),
      ) {
        if (state.isSearchingCite) {
          CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onPrimary,
          )
        } else {
          Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
        }
        Spacer(Modifier.width(8.dp))
        Text(if (state.isSearchingCite) "Searching..." else stringResource(R.string.action_search))
      }
    }

    if (state.citeError != null) {
      item {
        ErrorBanner(message = state.citeError)
      }
    }

    if (state.citeResults.isEmpty() && state.citeError == null) {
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
              imageVector = Icons.AutoMirrored.Outlined.MenuBook,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
              modifier = Modifier.size(32.dp),
            )
            Text(
              text = "Grounded inline citations and BibTeX/CSL-JSON exports from your Zotero library appear here.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    items(state.citeResults, key = { it.key }) { item ->
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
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
            StatusPill(
              label = item.inlineCite,
              dotColor = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = "key:${item.key}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "${item.authors} (${item.year})",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (item.doi.isNotBlank()) {
            Text(
              text = "DOI: ${item.doi}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.secondary,
            )
          }
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Text(
              text = item.formattedExport,
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 8,
              modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(10.dp),
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            FilledTonalButton(
              onClick = { onInsertCitation(item) },
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("insert_cite_${item.key}"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text(stringResource(R.string.action_insert_cite), fontWeight = FontWeight.SemiBold)
            }
            IconButton(
              onClick = {
                copyToClipboard(context, item.key, item.formattedExport)
                onCopied()
              },
              modifier = Modifier.testTag("copy_cite_${item.key}"),
            ) {
              Icon(
                imageVector = Icons.Outlined.ContentCopy,
                contentDescription = stringResource(R.string.action_copy),
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
      }
    }
  }
}
