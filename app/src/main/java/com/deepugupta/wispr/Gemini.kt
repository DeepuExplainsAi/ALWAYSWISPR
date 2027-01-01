// Google's speech model, the last voice backup when Groq's limit is used up. Free tier: 30 a minute, 300 a day.
// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
package com.deepugupta.wispr

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

object Gemini {
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta/models"
    private val client by lazy { OkHttpClient.Builder().callTimeout(90, TimeUnit.SECONDS).build() }

    private fun call(key: String, req: Request.Builder, seconds: Long = 90): String = try {
        client.newCall(req.header("x-goog-api-key", key).build()).apply { timeout().timeout(seconds, TimeUnit.SECONDS) }.execute().use { r ->
            if (!r.isSuccessful) throw GroqError(
                if (r.code == 429) "Google's free limit is used up." else "Google refused the request (${r.code}). Check the key.",
                r.code == 429 || r.code >= 500,
            )
            r.body?.string().orEmpty()
        }
    } catch (e: IOException) {
        throw GroqError("Couldn't reach Google.", true)
    }

    fun verify(key: String) { call(key, Request.Builder().url(BASE)) }

    fun transcribe(key: String, audio: ByteArray): String {
        val wav = audio.size > 4 && String(audio, 0, 4) == "RIFF"
        val data = JSONObject().put("mimeType", if (wav) "audio/wav" else "audio/m4a")
            .put("data", java.util.Base64.getEncoder().encodeToString(audio))
        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("inlineData", data)))))
        val out = call(key, Request.Builder().url("$BASE/gemini-transcribe-1:generateContent")
            .post(body.toString().toRequestBody("application/json".toMediaType())), minOf(90L, 20 + audio.size / 8000L))
        val parts = JSONObject(out).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            ?: return ""
        return (0 until parts.length()).joinToString(" ") { i ->
            val p = parts.getJSONObject(i)
            p.optJSONObject("audioTranscription")?.optString("text") ?: p.optString("text")
        }.trim()
    }
}
