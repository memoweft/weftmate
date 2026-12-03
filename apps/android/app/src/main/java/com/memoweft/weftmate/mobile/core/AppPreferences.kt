package com.memoweft.weftmate.mobile.core

import android.content.Context
import com.memoweft.weftmate.mobile.DesignTokens

class AppPreferences(context: Context) {
    private val display = context.getSharedPreferences("display-settings", Context.MODE_PRIVATE)
    private val app = context.getSharedPreferences("weftmate-native-prefs", Context.MODE_PRIVATE)

    fun appearance(scope: String): AppearanceMode {
        val raw = display.getString("appearance:$scope", null)
            ?: display.getString("appearance:local", "system")
        return AppearanceMode.fromKey(raw)
    }

    fun setAppearance(scope: String, mode: AppearanceMode) {
        display.edit()
            .putString("lastScope", scope)
            .putString("appearance:$scope", mode.key)
            .apply()
    }

    fun fontSize(): Float = app.getFloat("reading_font_size", DesignTokens.font15).coerceIn(13f, 19f)

    fun setFontSize(size: Float) {
        app.edit().putFloat("reading_font_size", size.coerceIn(13f, 19f)).apply()
    }

    fun lastChatId(scope: String): String = app.getString("last_chat:$scope", "").orEmpty()

    fun setLastChatId(scope: String, chatId: String) {
        app.edit().putString("last_chat:$scope", chatId).apply()
    }

    fun lastHostOrigin(): String = app.getString("last_host_origin", "http://127.0.0.1:4177").orEmpty()

    fun setLastHostOrigin(origin: String) {
        app.edit().putString("last_host_origin", origin.trim()).apply()
    }

    fun approvalMode(scope: String, chatId: String): ApprovalMode =
        ApprovalMode.fromKey(app.getString("approval:$scope:$chatId", "auto"))

    fun setApprovalMode(scope: String, chatId: String, mode: ApprovalMode) {
        app.edit().putString("approval:$scope:$chatId", mode.key).apply()
    }

    fun voiceCloneUrl(defaultUrl: String): String =
        app.getString("voice_clone_url", null)?.takeIf { it.isNotBlank() } ?: defaultUrl

    fun setVoiceCloneUrl(url: String) {
        app.edit().putString("voice_clone_url", url.trim()).apply()
    }

    fun voiceCloneToken(defaultToken: String): String =
        app.getString("voice_clone_token", null)?.takeIf { it.isNotBlank() } ?: defaultToken

    fun setVoiceCloneToken(token: String) {
        app.edit().putString("voice_clone_token", token.trim()).apply()
    }

    fun voiceTtsMode(): String = app.getString("voice_tts_mode", "online").orEmpty()

    fun setVoiceTtsMode(mode: String) {
        app.edit().putString("voice_tts_mode", mode).apply()
    }

    fun clonedVoiceId(): String = app.getString("cloned_voice_id", "").orEmpty()

    fun setClonedVoiceId(id: String) {
        app.edit().putString("cloned_voice_id", id.trim()).apply()
    }
}
