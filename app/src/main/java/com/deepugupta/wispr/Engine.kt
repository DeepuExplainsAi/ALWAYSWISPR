/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Record -> encrypt audio on disk -> Whisper (verbose_json + hallucination filter)
 * -> Guarded LLM cleanup / Hinglish / Translate + Cooldown fallback -> custom spellings.
 */
object Engine {
    private val pool = Executors.newCachedThreadPool() // a hung request must not queue the next dictation
    private val main = Handler(Looper.getMainLooper())
    private val DELAYS = longArrayOf(1500, 3000, 6000, 10000, 15000)
    private val running: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val HINDI_SCRIPT = Regex("[\\u0900-\\u097F]")

    private class NoSpeech : Exception()

    fun io(block: () -> Unit) { pool.execute { block() } }
    internal fun post(r: () -> Unit) { main.post { r() } }

    fun submit(ctx: Context, raw: File, typed: String, onStatus: (String) -> Unit, onDone: (Boolean, String, String) -> Unit) = submit(ctx, raw, typed, null, onStatus, onDone)

    /** [asMode] overrides the chosen mode: a question for the AI is typed as said. */
    fun submit(ctx: Context, raw: File, typed: String, asMode: String?, onStatus: (String) -> Unit, onDone: (Boolean, String, String) -> Unit) {
        val app = ctx.applicationContext
        // Locked at the stop tap: switching modes while this one is processed must not change it.
        val mode = asMode ?: Store.get(app).str("mode")
        pool.execute {
            val st = Store.get(app)
            val id = UUID.randomUUID().toString()
            var noVoice = false
            val saved = try {
                val voice = Louder.boost(raw) { noVoice = true }
                File(st.audioDir, "$id.enc").writeBytes(Crypto.encrypt(voice.readBytes()))
                if (voice != raw) voice.delete()
                true
            } catch (e: Exception) {
                false
            } finally {
                raw.delete()
            }
            if (!saved) {
                post { onDone(false, "Couldn't save the recording. Try again.", "") }
            } else {
                st.addItem(JSONObject().put("id", id).put("t", System.currentTimeMillis()).put("status", "pending").put("mode", mode))
                if (noVoice) {
                    // kept, not thrown away: if this was a very faint voice, Retry still sends it
                    val msg = "Heard no voice. Audio saved, tap Retry."
                    st.patchItem(id) { it.put("status", "failed"); it.put("err", msg) }
                    post { onDone(false, msg, id) }
                } else work(app, id, onStatus, onDone, typed)
            }
        }
    }

    fun retry(ctx: Context, id: String, onStatus: (String) -> Unit, onDone: (Boolean, String, String) -> Unit) {
        val app = ctx.applicationContext
        pool.execute { work(app, id, onStatus, onDone) }
    }

    /** Edit Mode: transform selected text using a spoken or typed voice command. */
    fun editText(ctx: Context, selectedText: String, voiceCommand: String, onStatus: (String) -> Unit, onDone: (Boolean, String) -> Unit) {
        val app = ctx.applicationContext
        pool.execute {
            val st = Store.get(app)
            try {
                val key = st.apiKey
                if (key.isBlank()) throw GroqError("Add your API key in the Always Wispr app first.", false, auth = true)
                val base = st.str("baseUrl").ifBlank { Groq.DEFAULT_BASE }
                val out = withRetry(app, onStatus) {
                    var last: GroqError? = null
                    for ((id, m, k) in routes(st, key, base, Models.textChain(st.str("llm")))) {
                        try {
                            val res = Groq.commandTransform(k, m, selectedText, voiceCommand, base)
                            return@withRetry TranscriptCore.sanitizePostProcessed(res, selectedText)
                        } catch (e: GroqError) {
                            if (e.code == 429) {
                                CooldownManager.setCooldown(id, e.retryAfterMs, e.isDailyLimit)
                                last = e
                                continue
                            }
                            if (e.modelGone) { last = e; continue }
                            throw e
                        }
                    }
                    throw last ?: GroqError("No text model available right now.", false)
                }
                post { onDone(true, out.ifBlank { selectedText }) }
            } catch (e: Exception) {
                val msg = (e as? GroqError)?.message ?: "Edit failed (${e.javaClass.simpleName})."
                post { onDone(false, msg) }
            }
        }
    }

    private fun work(app: Context, id: String, onStatus: (String) -> Unit, onDone: (Boolean, String, String) -> Unit, typed: String = "") {
        if (!running.add(id)) {
            post { onDone(false, "Already working on this one…", id) }
            return
        }
        val st = Store.get(app)
        try {
            val key = st.apiKey
            val lang = st.str("lang")
            val local = st.bool("asr") && Asr.available && Asr.supports(lang)
            val google = st.googleFirst()
            if (key.isBlank() && !local && !google) throw GroqError("Add your Groq / API key in the Always Wispr app first.", false, auth = true)
            val base = st.str("baseUrl").ifBlank { Groq.DEFAULT_BASE }
            if (base == Groq.DEFAULT_BASE && key.isNotBlank()) pool.execute { syncModels(key) } // never hold up the words
            val item = st.item(id) ?: throw GroqError("That recording is gone.", false)
            st.patchItem(id) { it.put("status", "pending"); it.remove("err") }
            val mode = item.optString("mode").ifEmpty { st.str("mode") }
            var raw = item.optString("raw", "")
            if (raw.isEmpty()) {
                val f = File(st.audioDir, "$id.enc")
                if (!f.exists()) throw GroqError("Audio for this one is missing.", false)
                val audio = Crypto.decrypt(f.readBytes())
                val prompt = whisperPrompt(st, lang)
                fun online(): String {
                    if (google) runCatching { Gemini.transcribe(st.str("gkey"), audio) }.getOrNull()?.takeIf { it.isNotBlank() }?.let { st.countUse(true); return it }
                    if (key.isBlank()) throw GroqError("Couldn't recognise this one. Add a Groq key for online backup.", false, auth = true)
                    return withRetry(app, onStatus) { transcribeAny(st, key, audio, lang, prompt, base) }
                }
                // the ASR switch: on the phone, online only if that fails. Off: online, the phone when that cannot be reached
                raw = if (local) {
                    Asr.transcribe(app, audio, lang)?.takeIf { it.isNotBlank() }?.also { st.patchItem(id) { it.put("heard", true) } }
                        ?: online().also { post { Toast.makeText(app, "ASR isn't ready for this one (language pack may be downloading): used online.", Toast.LENGTH_SHORT).show() } }
                } else try { online() } catch (e: GroqError) {
                    if (!e.retryable && e.code != 429 || !Asr.supports(lang)) throw e
                    Asr.transcribe(app, audio, lang)?.takeIf { it.isNotBlank() } ?: throw e
                }
                if (raw.isBlank()) throw NoSpeech()
                val r = raw
                st.patchItem(id) { it.put("raw", r) }
            }
            val heard = key.isNotBlank() && st.item(id)?.optBoolean("heard") == true
            val shaped = shape(app, st, key, raw, mode, base, typed, onStatus, heard)
            if (shaped.isBlank()) throw NoSpeech()
            val text = st.applySpell(shaped)
            st.patchItem(id) { it.put("status", "ok"); it.put("text", text); it.remove("raw") }
            File(st.audioDir, "$id.enc").delete()
            if (!st.bool("keepHist")) st.removeItem(id)
            post { onDone(true, text, id) }
        } catch (e: NoSpeech) {
            val msg = "Didn't catch that. Audio saved, tap Retry."
            st.patchItem(id) { it.put("status", "failed"); it.put("err", msg); it.remove("raw") } // Retry listens to the audio again
            post { onDone(false, msg, id) }
        } catch (e: Exception) {
            android.util.Log.e("Wispr", "dictation failed", e)
            val base = (e as? GroqError)?.message ?: "Error: ${e.javaClass.simpleName}: ${e.message.orEmpty().take(70)}"
            val msg = if (e is GroqError && e.auth) base else "$base Audio saved, tap Retry."
            st.patchItem(id) { it.put("status", "failed"); it.put("err", msg) }
            post { onDone(false, msg, id) }
        } finally {
            running.remove(id)
        }
    }

    @Volatile private var syncedAt = 0L

    internal fun syncModels(key: String) {
        if (System.currentTimeMillis() - syncedAt < 6 * 3600_000L) return
        try { Models.setLive(Groq.listModels(key)); syncedAt = System.currentTimeMillis() } catch (e: Exception) { }
    }

    /** (cooldown id, model, key): each model on the main key, then on the backup one, which has its own limit if it is another account. */
    internal fun routes(st: Store, key: String, base: String, models: List<String>): List<Triple<String, String, String>> {
        val backup = st.str("key2").takeIf { it.isNotBlank() && it != key && base == Groq.DEFAULT_BASE }
        val all = models.flatMap { m -> listOfNotNull(Triple(m, m, key), backup?.let { Triple("$m#backup", m, it) }) }.associateBy { it.first }
        return CooldownManager.preferHealthy(all.keys.toList()).map { all.getValue(it) }
    }

    /** Speech model with cooldown skipping and automatic fallback. */
    internal fun transcribeAny(st: Store, key: String, audio: ByteArray, lang: String, prompt: String?, base: String = Groq.DEFAULT_BASE): String {
        val chosen = st.str("stt")
        var last: GroqError? = null
        val blank = HashSet<String>()
        for ((id, m, k) in routes(st, key, base, Models.sttChain(chosen))) {
            if (m in blank) continue
            if (blank.size == 2) break // silence: one second opinion, not the whole list
            try {
                val t = Groq.transcribe(k, audio, m, lang, prompt, base, speaks = st.str("speaks"))
                if (t.isNotBlank()) return t
                blank.add(m) // one model's blank is another's sentence
            } catch (e: GroqError) {
                if (e.code == 429) {
                    CooldownManager.setCooldown(id, e.retryAfterMs, e.isDailyLimit)
                    last = e
                    continue
                }
                if (!e.modelGone) throw e
                last = e
            }
        }
        if (blank.isNotEmpty()) return ""
        // Groq's limit is used up: the user's Google key, if there is one. If that fails too, report Groq's error.
        val google = st.str("gkey")
        if (last?.code == 429 && google.isNotBlank() && base == Groq.DEFAULT_BASE) {
            runCatching { Gemini.transcribe(google, audio) }.getOrNull()?.takeIf { it.isNotBlank() }?.let { st.countUse(true); return it }
        }
        throw last ?: GroqError("No speech model available.", false)
    }

    internal fun whisperPrompt(st: Store, lang: String): String? {
        // Auto and English get no example sentence: Whisper copied it into the text and stuck to one language.
        val style = when (lang) {
            "hinglish" -> Prompts.HINGLISH_HINT
            "hi" -> Prompts.HI_HINT
            "bho" -> Prompts.BHOJPURI_HINT
            else -> null
        }
        val vocab = st.vocabulary().distinct().take(40).joinToString(", ")
        val p = listOfNotNull(style, vocab.takeIf { it.isNotBlank() }?.let { "Words: $it." }).joinToString(" ")
        return p.take(600).ifBlank { null }
    }

    /** Text model with CooldownManager skipping + Post-Processing Guardrails. */
    internal fun chatAnyGuarded(
        st: Store,
        key: String,
        system: String,
        rawText: String,
        base: String = Groq.DEFAULT_BASE,
        isTranslateMode: Boolean = false,
        typed: String = ""
    ): TranscriptCore.GuardedOutcome {
        val chosen = st.str("llm")
        var last: GroqError? = null
        val vocabHint = st.vocabulary().take(40).joinToString(", ")
        var enrichedSystem = if (vocabHint.isNotBlank()) "$system\nCustom vocabulary (preserve exact spelling when spoken): $vocabHint" else system

        // the user's default AI first, if they asked for it here too; Groq is the backup
        if (st.bool("aiAll")) Ai.cleanup(st, enrichedSystem, rawText)?.let {
            return TranscriptCore.applyPostProcessGuards(rawText, it, enrichedSystem, isTranslateMode)
        }
        if (key.isBlank()) throw GroqError("Add a Groq key, or make Gemini the default, for this mode.", false)

        for ((id, m, k) in routes(st, key, base, Models.textChain(chosen))) {
            try {
                val llmOut = Groq.chat(k, m, enrichedSystem, rawText, base, quick = !isTranslateMode)
                val guarded = TranscriptCore.applyPostProcessGuards(rawText, llmOut, enrichedSystem, isTranslateMode)
                return guarded
            } catch (e: GroqError) {
                if (e.code == 429) {
                    CooldownManager.setCooldown(id, e.retryAfterMs, e.isDailyLimit)
                    last = e
                    continue
                }
                if (!e.modelGone) throw e
                last = e
            }
        }
        throw last ?: GroqError("No text model available.", false)
    }

    private fun hasHindiScript(t: String): Boolean = HINDI_SCRIPT.containsMatchIn(t) || Translit.hasArabic(t)

    private fun shape(app: Context, st: Store, key: String, raw: String, mode: String, base: String, typed: String, onStatus: (String) -> Unit, heard: Boolean = false): String {
        val lang = st.str("lang")
        val deva = st.bool("deva")
        val fix = st.bool("fixWrite") || heard
        val fixPrompt = if (heard) Prompts.REPAIR_HEARD else Prompts.FIX_ONLY

        fun runGuarded(prompt: String, input: String, translate: Boolean = false): String {
            val sys = if (heard && !prompt.startsWith(Prompts.REPAIR_HEARD)) prompt + Prompts.HEARD_NOTE else prompt
            val began = SystemClock.elapsedRealtime()
            val res = try {
                if (translate) withRetry(app, onStatus) { chatAnyGuarded(st, key, sys, input, base, true, typed) }
                else try { chatAnyGuarded(st, key, sys, input, base, false, typed) }
                // a dropped first connection gets one more go instead of typing the raw words
                catch (e: GroqError) { if (!e.retryable || e.code == 429 || SystemClock.elapsedRealtime() - began > 4_000) throw e; chatAnyGuarded(st, key, sys, input, base, false, typed) }
            } catch (e: GroqError) {
                // The caller then types the words as heard: say why.
                val why = if (e.code == 429) "Groq AI limit reached" else e.message.orEmpty().take(80).trimEnd('.')
                if (!translate) post { Toast.makeText(app, "$why: typed as heard, without Polish.", Toast.LENGTH_LONG).show() }
                throw e
            }
            if (res.isEmptyFiller) return ""
            return res.text
        }

        if (mode == "translate") {
            val target = st.str("target")
            // no fallback: untranslated text must not be typed, the audio stays for Retry
            val t = runGuarded(Prompts.translate(target), raw, translate = true)
            if (t.isEmpty()) return ""
            return if (target == "hinglish") forceRoman(app, st, key, t, base, onStatus) else t
        }
        if (lang == "bho") {
            val sys = (if (deva) Prompts.POLISH_NATIVE else Prompts.POLISH_HINGLISH) + Prompts.BHOJPURI
            val t = try {
                when {
                    mode == "polish" -> runGuarded(sys, raw)
                    fix -> runGuarded(fixPrompt + Prompts.BHOJPURI, raw)
                    else -> raw
                }
            } catch (e: GroqError) { raw }
            return if (deva || t.isEmpty()) t else forceRoman(app, st, key, t, base, onStatus)
        }
        val roman = lang == "hinglish" || ((lang == "auto" || lang == "en") && !deva)
        if (roman) {
            val auto = lang == "auto"
            val needs = if (auto) hasHindiScript(raw) else Translit.hasNonLatinIndic(raw)
            val polish = when (lang) {
                "hinglish" -> Prompts.POLISH_HINGLISH
                "en" -> Prompts.POLISH
                else -> Prompts.POLISH_AUTO
            }
            val first = try {
                when {
                    mode == "polish" -> runGuarded(polish, raw)
                    needs -> runGuarded(Prompts.ROMAN, raw)
                    fix -> runGuarded(fixPrompt, raw)
                    else -> raw
                }
            } catch (e: GroqError) { return Translit.toRoman(raw).let { if (mode == "polish") Points.layout(it) else it } } // same busy model: don't ask it again
            if (first.isEmpty()) return ""
            if (auto && !hasHindiScript(first)) return first
            return forceRoman(app, st, key, first, base, onStatus)
        }
        val native = lang == "hi" || (lang == "auto" && deva)
        var t = try {
            when {
                mode != "polish" && fix -> runGuarded(fixPrompt, raw)
                mode != "polish" -> raw
                native -> runGuarded(Prompts.POLISH_NATIVE, raw)
                else -> runGuarded(Prompts.POLISH, raw)
            }
        } catch (e: GroqError) { if (mode == "polish") Points.layout(raw) else raw }
        if (t.isEmpty()) return ""
        if (native && Translit.hasArabic(t)) {
            val src = t
            t = try { runGuarded(Prompts.TO_DEVANAGARI, src) } catch (e: GroqError) { src }
        }
        return t
    }

    internal fun forceRoman(app: Context, st: Store, key: String, text: String, base: String = Groq.DEFAULT_BASE, onStatus: (String) -> Unit): String {
        if (!Translit.hasNonLatinIndic(text)) return text
        val second = try {
            chatAnyGuarded(st, key, Prompts.ROMAN, text, base).text
        } catch (e: GroqError) { text }
        return if (Translit.hasNonLatinIndic(second)) Translit.toRoman(second) else second
    }

    internal fun <T> withRetry(app: Context, onStatus: (String) -> Unit, block: () -> T): T {
        val start = SystemClock.elapsedRealtime()
        for (i in DELAYS.indices) {
            try {
                return block()
            } catch (e: GroqError) {
                // past this the user has given up: keep the audio and offer Retry
                if (!e.retryable || SystemClock.elapsedRealtime() - start > 45_000) throw e
                val n = i + 1
                val wait = maxOf(DELAYS[i], minOf(e.retryAfterMs, 20_000L))
                val msg = if (e.code == 429) "Rate limit, waiting ${wait / 1000}s ($n/${DELAYS.size})…"
                else "Network hiccup, retrying $n/${DELAYS.size}…"
                post { onStatus(msg) }
                SystemClock.sleep(wait)
                var w = 0
                while (!online(app) && w < 30) { SystemClock.sleep(1000); w++ }
            }
        }
        return block()
    }

    private fun online(app: Context): Boolean {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val c = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
