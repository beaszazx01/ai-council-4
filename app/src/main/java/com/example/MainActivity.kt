package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.AppTab
import com.example.ui.CouncilViewModel
import com.example.ui.screens.CouncilScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.AiCouncilTheme
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.VoidBackground

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AiCouncilTheme {
                AiCouncilAppRoot()
            }
        }
    }
}

@Composable
fun AiCouncilAppRoot(
    viewModel: CouncilViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    // Back press on secondary tabs returns cleanly to the primary Council tab
    if (uiState.activeTab != AppTab.COUNCIL && uiState.selectedHistoryDetail == null) {
        BackHandler {
            viewModel.selectTab(AppTab.COUNCIL)
        }
    }

    val navItems = listOf(
        Triple(AppTab.COUNCIL, stringResource(R.string.nav_council), Pair(Icons.Filled.Hub, Icons.Outlined.Hub)),
        Triple(AppTab.HISTORY, stringResource(R.string.nav_history), Pair(Icons.Filled.History, Icons.Outlined.History)),
        Triple(AppTab.SETTINGS, stringResource(R.string.nav_settings), Pair(Icons.Filled.Settings, Icons.Outlined.Settings))
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBackground)
    ) {
        val useRail = maxWidth >= 720.dp

        if (useRail) {
            Scaffold(
                containerColor = VoidBackground,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    NavigationRail(
                        containerColor = SurfaceDark,
                        contentColor = TextPrimary
                    ) {
                        navItems.forEach { (tab, label, icons) ->
                            val selected = uiState.activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) icons.first else icons.second,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = CyanPrimary,
                                    selectedTextColor = CyanPrimary,
                                    indicatorColor = CyanContainer,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                ),
                                modifier = Modifier.testTag("nav_rail_${tab.name.lowercase()}")
                            )
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        ActiveTabContent(viewModel = viewModel, uiState = uiState)
                    }
                }
            }
        } else {
            Scaffold(
                containerColor = VoidBackground,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    NavigationBar(
                        containerColor = SurfaceDark,
                        contentColor = TextPrimary,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        navItems.forEach { (tab, label, icons) ->
                            val selected = uiState.activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) icons.first else icons.second,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = CyanPrimary,
                                    selectedTextColor = CyanPrimary,
                                    indicatorColor = CyanContainer,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                ),
                                modifier = Modifier.testTag("nav_bar_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                        .imePadding()
                ) {
                    ActiveTabContent(viewModel = viewModel, uiState = uiState)
                }
            }
        }
    }
}

@Composable
private fun ActiveTabContent(
    viewModel: CouncilViewModel,
    uiState: com.example.ui.MainUiState
) {
    when (uiState.activeTab) {
        AppTab.COUNCIL -> CouncilScreen(
            uiState = uiState,
            onOpenSettings = { viewModel.selectTab(AppTab.SETTINGS) },
            onToggleProvider = viewModel::toggleProviderEnabled,
            onPromptChange = viewModel::updateDraftPrompt,
            onRoundCountChange = viewModel::setRoundCount,
            onSend = viewModel::startCouncilMeeting,
            onStop = viewModel::stopCouncilMeeting,
            onCopied = viewModel::notifyCopied
        )
        AppTab.HISTORY -> HistoryScreen(
            sessions = uiState.historySessions,
            selectedDetail = uiState.selectedHistoryDetail,
            onOpenSession = viewModel::openHistorySession,
            onCloseDetail = viewModel::closeHistoryDetail,
            onDeleteSession = viewModel::deleteHistorySession,
            onRestartSession = viewModel::restartFromHistory,
            onCopied = viewModel::notifyCopied
        )
        AppTab.SETTINGS -> SettingsScreen(
            backendUrl = uiState.backendUrl,
            isSyncingBackend = uiState.isSyncingBackend,
            backendSyncMessage = uiState.backendSyncMessage,
            backendSyncSuccess = uiState.backendSyncSuccess,
            configs = uiState.providerConfigs,
            onSaveBackendUrl = viewModel::saveAndSyncBackendUrl,
            onSyncBackend = viewModel::syncBackendProviders,
            onClearBackendUrl = viewModel::clearBackendUrl,
            onToggleProvider = viewModel::toggleProviderEnabled,
            onSelectModel = viewModel::selectModel,
            onConfirmCustomModelFree = viewModel::setCustomModelConfirmedFree,
            onTestConnection = viewModel::testConnection,
            onClearAllData = viewModel::clearAllData
        )
    }
}
