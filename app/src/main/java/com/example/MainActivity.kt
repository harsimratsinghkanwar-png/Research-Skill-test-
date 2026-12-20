package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.AppTab
import com.example.ui.ScholarStackViewModel
import com.example.ui.screens.CiteScreen
import com.example.ui.screens.DetectScreen
import com.example.ui.screens.DraftScreen
import com.example.ui.screens.StackScreen
import com.example.ui.theme.ScholarStackTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
    )
    setContent {
      ScholarStackTheme(darkTheme = true) {
        ScholarStackApp()
      }
    }
  }
}

private data class NavItem(
  val tab: AppTab,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
)

private val NAV_ITEMS = listOf(
  NavItem(AppTab.DRAFT, R.string.nav_draft, Icons.Filled.EditNote, Icons.Outlined.EditNote, "nav_draft"),
  NavItem(AppTab.DETECT, R.string.nav_detect, Icons.Filled.Radar, Icons.Outlined.Radar, "nav_detect"),
  NavItem(AppTab.CITE, R.string.nav_cite, Icons.AutoMirrored.Filled.MenuBook, Icons.AutoMirrored.Outlined.MenuBook, "nav_cite"),
  NavItem(AppTab.STACK, R.string.nav_stack, Icons.Filled.Terminal, Icons.Outlined.Terminal, "nav_stack"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScholarStackApp(vm: ScholarStackViewModel = viewModel()) {
  val state by vm.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val copiedMsg = stringResource(R.string.copied_snackbar)

  LaunchedEffect(state.snackMessage) {
    val msg = state.snackMessage
    if (msg != null) {
      snackbarHostState.showSnackbar(msg)
      vm.consumeSnack()
    }
  }

  // Return secondary tabs cleanly to Draft on system back press
  BackHandler(enabled = state.activeTab != AppTab.DRAFT) {
    vm.selectTab(AppTab.DRAFT)
  }

  val bgBrush = Brush.verticalGradient(
    colors = listOf(
      MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
      MaterialTheme.colorScheme.background,
      MaterialTheme.colorScheme.background,
    )
  )

  BoxWithConstraints(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .background(bgBrush),
  ) {
    val useRail = maxWidth >= 600.dp

    Scaffold(
      containerColor = Color.Transparent,
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = { SnackbarHost(snackbarHostState) },
      topBar = {
        CenterAlignedTopAppBar(
          colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
          ),
          title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Image(
                painter = painterResource(id = R.drawable.scholarstack_icon_fg_1797751177555),
                contentDescription = stringResource(R.string.cd_app_emblem),
                modifier = Modifier
                  .size(28.dp)
                  .clip(RoundedCornerShape(8.dp)),
              )
              Spacer(Modifier.width(10.dp))
              Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
              )
            }
          },
          actions = {
            IconButton(
              onClick = { vm.openConfig() },
              modifier = Modifier.testTag("top_settings_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Settings,
                contentDescription = stringResource(R.string.cd_open_settings),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          },
        )
      },
      bottomBar = {
        if (!useRail) {
          NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
          ) {
            NAV_ITEMS.forEach { item ->
              val selected = state.activeTab == item.tab
              NavigationBarItem(
                selected = selected,
                onClick = { vm.selectTab(item.tab) },
                icon = {
                  Icon(
                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                    contentDescription = stringResource(item.labelRes),
                  )
                },
                label = { Text(stringResource(item.labelRes)) },
                modifier = Modifier.testTag(item.testTag),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      ) {
        if (useRail) {
          NavigationRail(
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier
              .fillMaxHeight()
              .windowInsetsPadding(WindowInsets(0, 0, 0, 0)),
          ) {
            NAV_ITEMS.forEach { item ->
              val selected = state.activeTab == item.tab
              NavigationRailItem(
                selected = selected,
                onClick = { vm.selectTab(item.tab) },
                icon = {
                  Icon(
                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                    contentDescription = stringResource(item.labelRes),
                  )
                },
                label = { Text(stringResource(item.labelRes)) },
                modifier = Modifier.testTag(item.testTag),
              )
            }
          }
        }

        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight(),
          contentAlignment = Alignment.TopCenter,
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .widthIn(max = 760.dp)
              .fillMaxHeight(),
          ) {
            Crossfade(
              targetState = state.activeTab,
              label = "tab_crossfade",
            ) { tab ->
              when (tab) {
                AppTab.DRAFT -> DraftScreen(
                  state = state,
                  onPromptChange = vm::updateDraftPrompt,
                  onDraftOutputChange = vm::updateDraftOutput,
                  onRunDraft = vm::runDraft,
                  onSendToDetect = vm::sendDraftToDetect,
                  onClearDraft = vm::clearDraft,
                  onOpenConfig = vm::openConfig,
                  onCopied = { vm.showSnack(copiedMsg) },
                )
                AppTab.DETECT -> DetectScreen(
                  state = state,
                  onInputChange = vm::updateDetectInput,
                  onAttachDocument = vm::attachDocument,
                  onClearDocument = vm::clearAttachedDocument,
                  onModeChange = vm::setDetectMode,
                  onVenueChange = vm::setReviewVenue,
                  onAnalyze = vm::runDetect,
                  onRunPeerReview = vm::runPeerReview,
                  onToggleRawJson = vm::toggleRawJson,
                  onOpenConfig = vm::openConfig,
                  onCopied = { vm.showSnack(copiedMsg) },
                )
                AppTab.CITE -> CiteScreen(
                  state = state,
                  onQueryChange = vm::updateCiteQuery,
                  onFormatChange = vm::setCiteFormat,
                  onSearch = vm::searchZotero,
                  onInsertCitation = vm::insertCitationIntoDraft,
                  onOpenConfig = vm::openConfig,
                  onCopied = { vm.showSnack(copiedMsg) },
                )
                AppTab.STACK -> StackScreen(
                  state = state,
                  onSelectSubTab = vm::selectStackSubTab,
                  onSelectDeliverable = vm::selectDeliverable,
                  onSaveConfig = vm::saveConfig,
                  onPingHealth = vm::pingEndpoints,
                  onCopied = { vm.showSnack(copiedMsg) },
                )
              }
            }
          }
        }
      }
    }
  }
}
