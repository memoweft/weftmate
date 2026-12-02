package com.memoweft.weftmate.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.memoweft.weftmate.mobile.core.AppTab
import com.memoweft.weftmate.mobile.core.WeftAppState
import com.memoweft.weftmate.mobile.ui.chat.ChatDrawerSheet
import com.memoweft.weftmate.mobile.ui.chat.ChatScreen
import com.memoweft.weftmate.mobile.ui.chat.VoiceCallOverlay
import com.memoweft.weftmate.mobile.ui.chat.VoiceGestureOverlay
import com.memoweft.weftmate.mobile.ui.chat.VoiceModelDownloadDialog
import com.memoweft.weftmate.mobile.ui.components.WeftNoticeToast
import com.memoweft.weftmate.mobile.ui.settings.SettingsScreen
import com.memoweft.weftmate.mobile.ui.sheets.AddModelServiceBottomSheet
import com.memoweft.weftmate.mobile.ui.sheets.ConnectComputerBottomSheet
import com.memoweft.weftmate.mobile.ui.sheets.ModelPickerBottomSheet
import com.memoweft.weftmate.mobile.ui.tabs.FeedScreen
import com.memoweft.weftmate.mobile.ui.tabs.GoalsScreen
import com.memoweft.weftmate.mobile.ui.tabs.LibraryScreen
import com.memoweft.weftmate.mobile.ui.theme.WeftTheme

/**
 * Single-focus AI Agent navigation architecture (inspired by modern Agent apps & WeftMate v2):
 * - Full-screen Chat is the home canvas (no bottom 5-tab bar clutter).
 * - Unified slide-out Agent Drawer holds Feed / Goals / Library / Conversation History / Account & Settings.
 * - Secondary pages open full-screen with crisp Back navigation returning to Chat.
 */
@Composable
fun WeftAppRoot(
    state: WeftAppState,
    onPickAttachment: () -> Unit,
    onVoiceInput: () -> Unit,
    onShareDiagnostics: () -> Unit,
    onApplySystemBars: (Boolean, String) -> Unit,
) {
    LaunchedEffect(state.isDark, state.appearanceMode, state.voiceCallActive, state.voiceCallDark) {
        val effectiveDark = if (state.voiceCallActive) state.voiceCallDark else state.isDark
        onApplySystemBars(effectiveDark, state.appearanceMode.key)
    }

    WeftTheme(dark = state.isDark, fontSize = state.fontSize) {
        val scheme = MaterialTheme.colorScheme

        BackHandler(
            enabled = state.voiceCallActive ||
                state.voiceBarActive ||
                state.drawerOpen ||
                state.settingsPage.isNotBlank() ||
                state.currentTab != AppTab.Chat,
        ) {
            when {
                state.voiceCallActive -> state.endVoiceCall()
                state.voiceBarActive -> state.cancelVoiceBar()
                state.drawerOpen -> state.drawerOpen = false
                state.settingsPage.isNotBlank() -> state.closeSettingsPage()
                state.currentTab != AppTab.Chat -> state.currentTab = AppTab.Chat
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.background),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                AnimatedContent(
                    targetState = state.currentTab,
                    transitionSpec = {
                        fadeIn(tween(150)) togetherWith fadeOut(tween(120))
                    },
                    modifier = Modifier.fillMaxSize(),
                    label = "page-switch",
                ) { tab ->
                    when (tab) {
                        AppTab.Chat -> ChatScreen(
                            state = state,
                            onPickAttachment = onPickAttachment,
                            onVoiceInput = onVoiceInput,
                        )
                        AppTab.Feed -> FeedScreen(
                            state = state,
                            onBack = { state.currentTab = AppTab.Chat },
                        )
                        AppTab.Goals -> GoalsScreen(
                            state = state,
                            onBack = { state.currentTab = AppTab.Chat },
                        )
                        AppTab.Library -> LibraryScreen(
                            state = state,
                            onBack = { state.currentTab = AppTab.Chat },
                        )
                        AppTab.Settings -> SettingsScreen(
                            state = state,
                            onShareDiagnostics = onShareDiagnostics,
                            onBack = { state.currentTab = AppTab.Chat },
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = state.drawerOpen,
                enter = fadeIn(tween(150)) + slideInHorizontally(tween(180)) { -it / 3 },
                exit = fadeOut(tween(120)) + slideOutHorizontally(tween(150)) { -it / 3 },
            ) {
                ChatDrawerSheet(state = state, onClose = { state.drawerOpen = false })
            }

            if (state.showModelSheet) {
                ModelPickerBottomSheet(state = state, onDismiss = { state.showModelSheet = false })
            }

            if (state.showAddServiceSheet) {
                AddModelServiceBottomSheet(state = state, onDismiss = { state.showAddServiceSheet = false })
            }

            if (state.showConnectSheet) {
                ConnectComputerBottomSheet(state = state, onDismiss = { state.showConnectSheet = false })
            }

            VoiceGestureOverlay(state = state)
            VoiceCallOverlay(state = state)

            if (state.showVoiceDownloadDialog) {
                VoiceModelDownloadDialog(
                    state = state,
                    onDismiss = { state.showVoiceDownloadDialog = false },
                )
            }

            state.noticeMessage?.let { message ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 12.dp),
                ) {
                    WeftNoticeToast(message = message)
                }
            }
        }
    }
}
