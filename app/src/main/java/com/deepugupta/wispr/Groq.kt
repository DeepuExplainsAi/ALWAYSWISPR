/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * @param retryable    network / rate limit / server busy: worth trying again
 * @param auth         the key itself was refused
 * @param modelGone    the model id no longer exists on the provider
 * @param badParam     provider refused an optional request field; retry without it
 * @param retryAfterMs how long the provider asked us to wait (429), 0 if unknown
 * @param isDailyLimit true if daily RPD quota is exhausted
 */
class GroqError(
    message: String,
    val retryable: Boolean,
    val auth: Boolean = false,
    val modelGone: Boolean = false,
    val badParam: Boolean = false,
    val code: Int = 0,
    val retryAfterMs: Long = 0,
    val isDailyLimit: Boolean = false
) : Exception(message)

/**
 * Talks to Groq (default) or any OpenAI-compatible provider (OpenAI, Ollama, LM Studio) over HTTPS.
 * Includes verbose_json transcription parsing and rate-limit header cooldown parsing.
 */
object Groq {
    const val DEFAULT_BASE = "https://api.groq.com/openai/v1/"
    private val JSON_TYPE = "application/json".toMediaType()

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .callTimeout(180, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun normalizeBase(baseUrl: String?): String {
        val t = baseUrl?.trim().orEmpty()
        if (t.isEmpty()) return DEFAULT_BASE
        val url = if (t.endsWith("/")) t else "$t/"
        if (url.toHttpUrlOrNull() == null) throw GroqError("The Custom API URL in Settings is wrong. Clear that box.", false, auth = true)
        return url
    }

    /**
     * Cleans whatever the user pasted: spaces/new lines in the middle, zero-width characters,
     * quotes, a leading "Bearer ", or a markdown-escaped "gsk\_" (copied from a chat app).
     */
    fun cleanKey(input: String): String {
        var k = input.replace("\\_", "_")
        k = k.replace(Regex("[\\s\\u200B-\\u200F\\u2060\\uFEFF\\u00A0\"'`“”‘’<>]"), "")
        if (k.startsWith("Bearer", ignoreCase = true)) k = k.substring(6)
        val i = k.indexOf("gsk_")
        if (i > 0) k = k.substring(i)
        return k.filter { it.code in 33..126 }
    }

    private fun exec(req: Request, seconds: Long = 0): String {
        var waitMs = 0L
        var isDaily = false
        val (code, body) = try {
            http.newCall(req).apply { if (seconds > 0) timeout().timeout(seconds, TimeUnit.SECONDS) }.execute().use { r ->
                val left = r.header("x-ratelimit-remaining-requests")
                val limit = r.header("x-ratelimit-limit-requests")
                if (left != null && limit != null) onQuota(req.url.encodedPath.endsWith("/transcriptions"), "$left/$limit")
                if (r.code == 429) {
                    val rl = CooldownManager.parseRateLimit(
                        r.header("x-ratelimit-remaining-requests"),
                        r.header("x-ratelimit-reset-requests"),
                        r.header("retry-after"),
                        r.header("x-ratelimit-reset-tokens")
                    )
                    waitMs = rl.first
                    isDaily = rl.second
                }
                r.code to r.body.string()
            }
        } catch (e: IOException) {
            throw GroqError("Couldn't reach AI provider. Check your internet.", true)
        }
        if (code in 200..299) {
            val path = req.url.encodedPath
            if (path.endsWith("/transcriptions")) onUse(true) else if (path.endsWith("/completions")) onUse(false)
            return body
        }
        val err = runCatching { JSONObject(body).getJSONObject("error") }.getOrNull()
        val apiMsg = err?.optString("message")?.takeIf { it.isNotBlank() }
        val apiCode = err?.optString("code").orEmpty()
        val low = (apiMsg ?: "").lowercase()
        val modelIssue = apiCode.contains("model") || (low.contains("model") &&
            (low.contains("decommission") || low.contains("does not exist") || low.contains("not found") ||
                low.contains("no longer") || low.contains("not have access") || low.contains("not supported")))
        val dailyFlag = isDaily || low.contains("per day") || low.contains("tpd") || low.contains("rpd")
        throw when {
            code == 401 -> GroqError("Provider didn't accept this key (401). ${apiMsg ?: "It may be deleted or mistyped."}", false, auth = true, code = code)
            code == 403 -> GroqError("Provider blocked the request (403). ${apiMsg ?: "Your account or network may be restricted."} Turn off VPN / try mobile data.", false, auth = true, code = code)
            code == 429 && dailyFlag ->
                // 60 s is the parser's "unknown", so no time is claimed then
                GroqError("Daily free limit used up.${if (waitMs > 60_000) " Try again in ${waitMs / 3_600_000}h ${waitMs / 60_000 % 60}m." else ""}", false, code = code, retryAfterMs = waitMs, isDailyLimit = true)
            code == 429 -> GroqError("Free-plan rate limit hit, cooling down…", true, code = code, retryAfterMs = waitMs, isDailyLimit = false)
            code == 413 -> GroqError("Too big for provider. Try a shorter recording / smaller text.", false, code = code)
            code == 408 || code in 500..599 -> GroqError("Provider is busy right now.", true, code = code)
            (code == 404 || code == 400) && modelIssue -> GroqError(apiMsg ?: "Model not available.", false, modelGone = true, code = code)
            code == 400 && (low.contains("reasoning") || low.contains("property") || low.contains("unsupported") || low.contains("unknown")) ->
                GroqError(apiMsg ?: "Provider rejected an option.", false, badParam = true, code = code)
            else -> GroqError(apiMsg ?: "Provider error $code", false, code = code)
        }
    }

    private fun get(key: String, path: String, baseUrl: String = DEFAULT_BASE): String =
        exec(Request.Builder().url(normalizeBase(baseUrl) + path).header("Authorization", "Bearer $key").get().build())

    private fun postJson(key: String, path: String, body: JSONObject, baseUrl: String = DEFAULT_BASE, seconds: Long = 0): String =
        exec(Request.Builder().url(normalizeBase(baseUrl) + path).header("Authorization", "Bearer $key").post(body.toString().toRequestBody(JSON_TYPE)).build(), seconds)

    /** Told about every answered request (true: voice), for the usage count. */
    var onUse: (Boolean) -> Unit = {}
    /** Told what the provider says is left today, as "left/limit". */
    var onQuota: (Boolean, String) -> Unit = { _, _ -> }

    fun verify(key: String, baseUrl: String = DEFAULT_BASE) { get(key, "models", baseUrl) }

    /** Ids of every model this key can use right now. */
    fun listModels(key: String, baseUrl: String = DEFAULT_BASE): Set<String> {
        val data = runCatching { JSONObject(get(key, "models", baseUrl)).getJSONArray("data") }.getOrNull()
            ?: throw GroqError("Provider sent a bad model list.", true)
        val out = HashSet<String>()
        for (i in 0 until data.length()) {
            val o = data.optJSONObject(i) ?: continue
            if (o.optBoolean("active", true)) o.optString("id").takeIf { it.isNotBlank() }?.let { out += it }
        }
        return out
    }

    /**
     * Transcribes audio using verbose_json (for Whisper models) so TranscriptCore can inspect
     * segment-level no_speech_prob and filter silence hallucinations accurately.
     */
    fun transcribe(key: String, audio: ByteArray, model: String, lang: String, prompt: String?, baseUrl: String = DEFAULT_BASE, force: String? = null, speaks: String = ""): String {
        val fmt = TranscriptCore.responseFormat(model)
        val wav = audio.size > 4 && String(audio, 0, 4) == "RIFF" // a quiet recording that Louder turned up
        val b = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", if (wav) "speech.wav" else "speech.m4a", audio.toRequestBody((if (wav) "audio/wav" else "audio/mp4").toMediaType()))
            .addFormDataPart("model", model)
            .addFormDataPart("response_format", fmt)
            .addFormDataPart("temperature", "0")
        val wl = force ?: when (lang) { "bho", "hinglish" -> "hi"; "auto", "or", "en", "hi" -> null; else -> lang }
        if (wl != null) b.addFormDataPart("language", wl)
        if (!prompt.isNullOrBlank()) b.addFormDataPart("prompt", prompt)
        val req = Request.Builder().url(normalizeBase(baseUrl) + "audio/transcriptions")
            .header("Authorization", "Bearer $key").post(b.build()).build()
        val body = exec(req, minOf(180L, 20 + audio.size / 8000L)) // allows an 8 KB/s uplink, not 3 minutes of silence
        val again = if (force == null) TranscriptCore.retryLanguage(body, lang, speaks) else null
        if (again != null) return transcribe(key, audio, model, lang, prompt, baseUrl, again)
        return try {
            TranscriptCore.parseTranscriptionResponse(body, prompt)
        } catch (e: Exception) {
            throw GroqError("Provider sent a bad transcription reply.", true)
        }
    }

    /** Dictation clean-up / translation: one system prompt + the dictated text. */
    fun chat(key: String, model: String, system: String, text: String, baseUrl: String = DEFAULT_BASE, quick: Boolean = false): String {
        val msgs = JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", "<dictation>\n$text\n</dictation>"))
        // a small ceiling: the free plan counts it against the per-minute limit
        val maxOut = (text.length + 1024).coerceAtMost(4096)
        val seconds = if (quick) (12 + text.length / 200L).coerceAtMost(25) else 45 // translate: longer, but never minutes
        return complete(key, model, msgs, 0.0, maxOut, baseUrl, seconds, whole = true)
    }

    /** Edit Mode: transform selected text with a spoken voice command. */
    fun commandTransform(key: String, model: String, selectedText: String, voiceCommand: String, baseUrl: String = DEFAULT_BASE): String {
        val userMsg = "SELECTED_TEXT:\n$selectedText\n\nVOICE_COMMAND:\n$voiceCommand"
        val msgs = JSONArray()
            .put(JSONObject().put("role", "system").put("content", Prompts.COMMAND_MODE))
            .put(JSONObject().put("role", "user").put("content", userMsg))
        val maxOut = (selectedText.length * 2 + 768).coerceIn(512, 4096)
        return complete(key, model, msgs, 0.2, maxOut, baseUrl, whole = true)
    }

    /**
     * Any chat/completions call. Sends optional reasoning params first and retries without them if refused.
     */
    fun complete(key: String, model: String, messages: JSONArray, temperature: Double, maxTokens: Int, baseUrl: String = DEFAULT_BASE, seconds: Long = 0, whole: Boolean = false): String = try {
        completeOnce(key, model, messages, temperature, maxTokens, extras = true, baseUrl = baseUrl, seconds = seconds, whole = whole)
    } catch (e: GroqError) {
        if (e.badParam) completeOnce(key, model, messages, temperature, maxTokens, extras = false, baseUrl = baseUrl, seconds = seconds, whole = whole) else throw e
    }

    /** Chat on any OpenAI-compatible server: only the fields they all accept. */
    fun plain(key: String, model: String, messages: JSONArray, baseUrl: String, maxTokens: Int = 0): String {
        val body = JSONObject().put("model", model).put("messages", messages)
        if (maxTokens > 0) body.put("max_tokens", maxTokens) // else OpenRouter reserves the model's maximum and asks for credits
        return reply(postJson(key, "chat/completions", body, baseUrl))
    }

    /** A chat answer that looks things up on the web first. */
    fun search(key: String, model: String, messages: JSONArray, baseUrl: String = DEFAULT_BASE): String {
        fun ask(choice: String): String {
            val p = JSONObject().put("model", model).put("messages", messages).put("reasoning_effort", "low")
                .put("max_completion_tokens", 900).put("tool_choice", choice)
                .put("tools", JSONArray().put(JSONObject().put("type", "browser_search")))
            return reply(postJson(key, "chat/completions", p, baseUrl)).replace(Regex("【[^】]*】|\\*\\*"), "")
        }
        // "required" is refused when there is nothing to look up (a song, a message).
        return try { ask("required") } catch (e: GroqError) {
            if (e.message?.contains("did not call a tool") == true) ask("auto") else throw e
        }
    }

    private fun completeOnce(key: String, model: String, messages: JSONArray, temperature: Double, maxTokens: Int, extras: Boolean, baseUrl: String, seconds: Long, whole: Boolean): String {
        val p = JSONObject().put("model", model).put("messages", messages)
            .put("temperature", temperature).put("max_completion_tokens", maxTokens)
        if (extras) {
            if (model.startsWith("openai/gpt-oss")) p.put("reasoning_effort", "low")
            if (model.startsWith("qwen/")) p.put("reasoning_format", "hidden")
        }
        return reply(postJson(key, "chat/completions", p, baseUrl, seconds), whole)
    }

    /** [whole]: a reply cut at the token limit is an error, never half a dictation. */
    private fun reply(body: String, whole: Boolean = false): String {
        val choice = try { JSONObject(body).getJSONArray("choices").getJSONObject(0) }
        catch (e: Exception) { throw GroqError("Provider sent a bad reply.", true) }
        if (whole && choice.optString("finish_reason") == "length") throw GroqError("The AI reply was cut off.", false)
        val out = choice.optJSONObject("message")?.optString("content") ?: throw GroqError("Provider sent a bad reply.", true)
        val clean = out.replace(Regex("<think>[\\s\\S]*?</think>"), "").trim()
        if (clean.isEmpty()) throw GroqError("Provider sent an empty reply.", true)
        return clean
    }
}
