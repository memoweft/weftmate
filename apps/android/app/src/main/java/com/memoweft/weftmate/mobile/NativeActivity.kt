package com.memoweft.weftmate.mobile

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import com.memoweft.weftmate.mobile.core.WeftAppState
import com.memoweft.weftmate.mobile.ui.WeftAppRoot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Pure-native Jetpack Compose entry point for WeftMate Android.
 * Zero WebView, zero JavaScript bridge.
 */
class NativeActivity : ComponentActivity() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var appState: WeftAppState

    private val pickAttachmentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null && ::appState.isInitialized) {
            appState.attachUri(uri)
        }
    }

    private val voiceInputLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == RESULT_OK && ::appState.isInitialized) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val transcript = matches?.firstOrNull().orEmpty()
            if (transcript.isNotBlank()) {
                appState.appendVoiceTranscript(transcript)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val saved = savedAppearance(this)
        SystemBars.prepare(this, saved)
        super.onCreate(savedInstanceState)

        appState = WeftAppState(applicationContext, appScope)
        appState.bootstrap()

        setContent {
            WeftAppRoot(
                state = appState,
                onPickAttachment = {
                    pickAttachmentLauncher.launch(arrayOf("image/*", "text/*", "application/json", "application/pdf"))
                },
                onVoiceInput = ::launchVoiceRecognition,
                onShareDiagnostics = { RunDiagnostics.share(this) },
                onApplySystemBars = { dark, modeKey -> SystemBars.apply(this, dark, modeKey) },
            )
        }
    }

    private fun launchVoiceRecognition() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "请说话，WeftMate 会为你转成文字")
        }
        try {
            voiceInputLauncher.launch(intent)
        } catch (_: Exception) {
            appState.showNotice("当前设备未安装系统语音识别服务")
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::appState.isInitialized) {
            appState.refreshSystemAppearance()
        }
    }

    override fun onDestroy() {
        if (::appState.isInitialized) {
            appState.dispose()
        }
        appScope.cancel()
        super.onDestroy()
    }
}
