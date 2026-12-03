package com.memoweft.weftmate.mobile.core

import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.TimeUnit

data class ClonedVoiceItem(
    val id: String,
    val name: String,
    val durationSec: Float = 0f,
)

data class VoiceCloneListResult(
    val ok: Boolean,
    val voices: List<ClonedVoiceItem> = emptyList(),
    val modelLoaded: Boolean = false,
    val freeVramMb: Int = 0,
    val error: String = "",
)

/**
 * HTTP client for a self-hosted IndexTTS-2.5 / compatible zero-shot voice cloning server.
 * Supports Bearer token auth, importing any 3-15s voice clip, listing/deleting voices,
 * and low-latency WAV synthesis with instant cancellation on voice call interrupt.
 */
object VoiceCloneClient {
    private val activeCalls = CopyOnWriteArraySet<Call>()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    fun cancelActive() {
        val snapshot = activeCalls.toList()
        activeCalls.clear()
        for (call in snapshot) {
            runCatching { call.cancel() }
        }
    }

    private fun normalizedBase(rawUrl: String): String =
        rawUrl.trim().trimEnd('/')

    private fun Request.Builder.withBearer(token: String): Request.Builder {
        val clean = token.trim()
        if (clean.isNotEmpty()) {
            header("Authorization", "Bearer $clean")
        }
        return this
    }

    fun fetchVoices(baseUrl: String, token: String): VoiceCloneListResult {
        val base = normalizedBase(baseUrl)
        if (base.isEmpty()) return VoiceCloneListResult(ok = false, error = "未配置克隆服务地址")
        val req = Request.Builder()
            .url("$base/v1/voices")
            .get()
            .withBearer(token)
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = runCatching { JSONObject(bodyStr).optString("detail") }.getOrDefault("")
                    return VoiceCloneListResult(
                        ok = false,
                        error = detail.ifBlank { "服务返回 HTTP ${resp.code}" },
                    )
                }
                val json = JSONObject(bodyStr)
                val voices = parseVoicesArray(json)
                VoiceCloneListResult(
                    ok = true,
                    voices = voices,
                    modelLoaded = json.optBoolean("modelLoaded", false),
                    freeVramMb = json.optInt("freeVramMb", 0),
                    error = json.optString("error", "").trim(),
                )
            }
        }.getOrElse { err ->
            VoiceCloneListResult(ok = false, error = err.message ?: "无法连接克隆服务")
        }
    }

    fun importVoice(
        baseUrl: String,
        token: String,
        name: String,
        fileName: String,
        audioBytes: ByteArray,
    ): Pair<ClonedVoiceItem?, String> {
        val base = normalizedBase(baseUrl)
        if (base.isEmpty()) return null to "未配置克隆服务地址"
        val safeFile = fileName.ifBlank { "sample.wav" }
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("name", name.trim())
            .addFormDataPart(
                "file",
                safeFile,
                audioBytes.toRequestBody("application/octet-stream".toMediaType()),
            )
            .build()
        val req = Request.Builder()
            .url("$base/v1/voices/import")
            .post(body)
            .withBearer(token)
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = runCatching { JSONObject(bodyStr).optString("detail") }.getOrDefault("")
                    return null to detail.ifBlank { "导入失败（HTTP ${resp.code}）" }
                }
                val json = JSONObject(bodyStr)
                val v = json.optJSONObject("voice")
                val item = if (v != null) {
                    ClonedVoiceItem(
                        id = v.optString("id"),
                        name = v.optString("name", name.trim()),
                        durationSec = v.optDouble("durationSec", 0.0).toFloat(),
                    )
                } else null
                item to ""
            }
        }.getOrElse { err ->
            null to (err.message ?: "上传音色失败")
        }
    }

    fun deleteVoice(baseUrl: String, token: String, voiceId: String): Boolean {
        val base = normalizedBase(baseUrl)
        if (base.isEmpty() || voiceId.isBlank()) return false
        val req = Request.Builder()
            .url("$base/v1/voices/$voiceId")
            .delete()
            .withBearer(token)
            .build()
        return runCatching {
            client.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    fun synthesizeWav(
        baseUrl: String,
        token: String,
        voiceId: String,
        text: String,
        isCancelled: () -> Boolean = { false },
    ): ByteArray? {
        val base = normalizedBase(baseUrl)
        val clean = text.trim()
        if (base.isEmpty() || voiceId.isBlank() || clean.isEmpty() || isCancelled()) return null
        val payload = JSONObject()
            .put("input", clean)
            .put("voice", voiceId)
            .put("emotionAuto", true)
            .put("emoAlpha", 0.55)
            .toString()
        val req = Request.Builder()
            .url("$base/v1/audio/speech")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .withBearer(token)
            .build()
        val call = client.newCall(req)
        activeCalls.add(call)
        return try {
            if (isCancelled()) {
                call.cancel()
                return null
            }
            call.execute().use { resp ->
                if (!resp.isSuccessful || isCancelled()) return null
                val bytes = resp.body?.bytes()
                if (bytes != null && bytes.size > 44 && !isCancelled()) bytes else null
            }
        } catch (_: Throwable) {
            null
        } finally {
            activeCalls.remove(call)
        }
    }

    private fun parseVoicesArray(root: JSONObject): List<ClonedVoiceItem> {
        val arr = root.optJSONArray("voices") ?: return emptyList()
        val out = mutableListOf<ClonedVoiceItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val name = obj.optString("name").trim()
            if (id.isNotEmpty() && name.isNotEmpty()) {
                out += ClonedVoiceItem(
                    id = id,
                    name = name,
                    durationSec = obj.optDouble("durationSec", 0.0).toFloat(),
                )
            }
        }
        return out
    }
}

/** Wraps raw 16kHz mono PCM16 samples into a standard RIFF/WAVE ByteArray. */
internal fun encodePcm16ToWav(pcm16: ShortArray, sampleRate: Int = 16_000): ByteArray {
    val dataBytes = pcm16.size * 2
    val totalLen = 36 + dataBytes
    val out = ByteArray(44 + dataBytes)
    fun putAscii(offset: Int, s: String) {
        for (i in s.indices) out[offset + i] = s[i].code.toByte()
    }
    fun putIntLE(offset: Int, v: Int) {
        out[offset] = (v and 0xFF).toByte()
        out[offset + 1] = ((v ushr 8) and 0xFF).toByte()
        out[offset + 2] = ((v ushr 16) and 0xFF).toByte()
        out[offset + 3] = ((v ushr 24) and 0xFF).toByte()
    }
    fun putShortLE(offset: Int, v: Int) {
        out[offset] = (v and 0xFF).toByte()
        out[offset + 1] = ((v ushr 8) and 0xFF).toByte()
    }
    putAscii(0, "RIFF")
    putIntLE(4, totalLen)
    putAscii(8, "WAVE")
    putAscii(12, "fmt ")
    putIntLE(16, 16)
    putShortLE(20, 1) // PCM
    putShortLE(22, 1) // mono
    putIntLE(24, sampleRate)
    putIntLE(28, sampleRate * 2)
    putShortLE(32, 2)
    putShortLE(34, 16)
    putAscii(36, "data")
    putIntLE(40, dataBytes)
    var p = 44
    for (s in pcm16) {
        val v = s.toInt()
        out[p++] = (v and 0xFF).toByte()
        out[p++] = ((v ushr 8) and 0xFF).toByte()
    }
    return out
}
