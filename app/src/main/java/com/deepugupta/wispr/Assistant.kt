/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Wispr AI: chat and voice-to-text for the chat box (OCR / screen capture completely removed).
 */
object Assistant {
    private const val MAX_CHARS = 9000
    private const val MAX_TURNS = 24
    private val lock = Any()
    private val turns = ArrayList<Pair<String, String>>()

    fun historyJson(): String = synchronized(lock) {
        val a = JSONArray()
        for ((r, t) in turns) a.put(JSONObject().put("role", r).put("text", t))
        a.toString()
    }

    fun reset() { synchronized(lock) { turns.clear() } }

    private fun key(st: Store): String {
        val k = st.apiKey
        if (k.isBlank()) throw GroqError("Add your Groq / API key in the Always Wispr app first.", false, auth = true)
        return k
    }

    private fun style(st: Store): String = st.str("explainIn").ifBlank {
        when (st.str("lang")) { "hi" -> "hi"; "hinglish" -> "hinglish"; else -> "en" }
    }

    private fun run(ctx: Context, done: (Boolean, String) -> Unit, block: (Store) -> String) {
        val app = ctx.applicationContext
        Engine.io {
            val st = Store.get(app)
            val r = try {
                true to block(st)
            } catch (e: GroqError) {
                false to (e.message ?: "Provider error")
            } catch (e: Exception) {
                false to "Something went wrong (${e.javaClass.simpleName})."
            }
            Engine.post { done(r.first, r.second) }
        }
    }

    private fun completeAny(st: Store, key: String, pref: String, chain: List<String>, msgs: JSONArray, maxTokens: Int): String {
        val base = st.str("baseUrl").ifBlank { Groq.DEFAULT_BASE }
        var last: GroqError? = null
        var gone = false // only a removed model replaces the saved choice, never a busy one
        for ((id, m, k) in Engine.routes(st, key, base, chain)) {
            try {
                val out = Groq.complete(k, m, msgs, 0.4, maxTokens, base)
                if (gone && m != st.str(pref) && base == Groq.DEFAULT_BASE) st.put(pref, m)
                return out
            } catch (e: GroqError) {
                if (e.code == 429) {
                    CooldownManager.setCooldown(id, e.retryAfterMs, e.isDailyLimit)
                    last = e
                    continue
                }
                if (!e.modelGone) throw e
                if (m == st.str(pref)) gone = true
                last = e
            }
        }
        throw last ?: GroqError("No model available.", false)
    }

    /** The Search button: only models that can really browse, so an answer from memory never passes as a search. */
    private fun searchAny(st: Store, key: String, msgs: JSONArray): String {
        val base = st.str("baseUrl").ifBlank { Groq.DEFAULT_BASE }
        var last: GroqError? = null
        for ((id, m, k) in Engine.routes(st, key, base, Models.SEARCH)) {
            try {
                return Groq.search(k, m, msgs, base)
            } catch (e: GroqError) {
                if (e.code == 429) CooldownManager.setCooldown(id, e.retryAfterMs, e.isDailyLimit)
                else if (!e.modelGone) throw e
                last = e
            }
        }
        throw last ?: GroqError("Web search isn't available for this key.", false)
    }

    private fun today() = " Today is " + java.text.SimpleDateFormat("d MMMM yyyy", java.util.Locale.US).format(java.util.Date()) + "."

    fun chat(ctx: Context, userText: String, search: Boolean, onStatus: (String) -> Unit, done: (Boolean, String) -> Unit) {
        val q = userText.trim().take(6000)
        if (q.isEmpty()) { done(false, "Type or say something first."); return }
        val app = ctx.applicationContext
        run(app, done) { st ->
            val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", Prompts.chatSystem(style(st)) + today()))
            val ctxTurns = synchronized(lock) { trimmed() }
            for ((r, t) in ctxTurns) msgs.put(JSONObject().put("role", r).put("content", t))
            msgs.put(JSONObject().put("role", "user").put("content", q))
            val chosen = st.str("chatModel")
            val answer = Engine.withRetry(app, onStatus) {
                Ai.chat(st, msgs, search) {
                    // a key or server without web search still gets an answer
                    val found = if (search) try { searchAny(st, key(st), Ai.searching(msgs)) } catch (e: GroqError) { if (e.retryable) throw e else null } else null
                    found ?: completeAny(st, key(st), "chatModel", Models.textChain(chosen), msgs, 2048)
                }
            }
            synchronized(lock) {
                turns += "user" to q
                turns += "assistant" to answer
                while (turns.size > MAX_TURNS) turns.removeAt(0)
            }
            answer
        }
    }

    private fun trimmed(): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        var total = 0
        for (i in turns.indices.reversed()) {
            val t = turns[i]
            total += t.second.length
            if (total > MAX_CHARS) break
            out.add(0, t)
        }
        return out
    }

    /** Voice -> text for the chat box (uses verbose_json hallucination filtering). */
    fun transcribe(ctx: Context, f: File, onStatus: (String) -> Unit, done: (Boolean, String) -> Unit) {
        val app = ctx.applicationContext
        // read and delete the plain recording first: it must not stay behind when there is no key
        val audio = try { f.readBytes() } finally { f.delete() }
        run(app, done) { st ->
            val key = key(st)
            val lang = st.str("lang")
            val base = st.str("baseUrl").ifBlank { Groq.DEFAULT_BASE }
            val raw = Engine.withRetry(app, onStatus) { Engine.transcribeAny(st, key, audio, lang, Engine.whisperPrompt(st, lang), base) }
            if (raw.isBlank()) throw GroqError("Didn't catch that. Try again.", false)
            val roman = lang == "hinglish" || ((lang == "auto" || lang == "en") && !st.bool("deva"))
            val t = if (roman) Engine.forceRoman(app, st, key, raw, base, onStatus) else raw
            st.applySpell(t)
        }
    }
}
