/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import android.content.Context
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/** Settings + history, always encrypted at rest. Shared by the app screen and the keyboard bubble. */
class Store private constructor(private val app: Context) {
    private val sp = app.getSharedPreferences("wispr_secure_v1", Context.MODE_PRIVATE)
    val audioDir: File = File(app.filesDir, "audio").apply { mkdirs() }
    private val lock = Any()
    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    /** Saved blobs that exist but could not be read: never write over them. */
    private val unread = mutableSetOf<String>()
    private var settings: JSONObject = readEnc("s")?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()
    private var history: JSONArray = readEnc("h")?.let { runCatching { JSONArray(it) }.getOrNull() } ?: JSONArray()

    init { migrate() }

    /** One-time fixes for settings saved by older versions. */
    private fun migrate() {
        synchronized(lock) {
            var changed = false
            // Groq shut down Llama 3.x on 16 Aug 2026: every Polish/Hinglish call was failing silently.
            for (k in listOf("llm", "chatModel")) {
                if (settings.optString(k) in Models.DEAD) { settings.put(k, Models.DEFAULT_LLM); changed = true }
            }
            if (settings.optString("stt") in Models.DEAD) { settings.put("stt", Models.DEFAULT_STT); changed = true }
            if (settings.optInt("schema", 0) < 3) {
                // v2 "Hindi + roman" meant Hinglish; v2 "Hindi + as spoken" meant Devanagari.
                if (settings.optString("lang") == "hi") {
                    if (settings.optString("script", "roman") == "native") settings.put("deva", true)
                    else settings.put("lang", "hinglish")
                }
                settings.remove("script")
                settings.put("schema", 3)
                changed = true
            }
            if (settings.optInt("schema", 0) < 4) {
                // v4: Whisper Large v3 by default (v3 used Turbo, which mishears fast speech more often).
                if (settings.optString("stt", Models.FAST_STT) == Models.FAST_STT) settings.put("stt", Models.DEFAULT_STT)
                settings.put("schema", 4)
                changed = true
            }
            if (settings.optInt("schema", 0) < 5) {
                // v5.7: new default text model; older versions also saved rate-limit fallbacks as the pick.
                for (k in listOf("llm", "chatModel")) if (settings.optString(k).startsWith("openai/gpt-oss")) settings.put(k, Models.DEFAULT_LLM)
                settings.put("schema", 5)
                changed = true
            }
            if (settings.optInt("schema", 0) < 6) {
                // GPT-OSS 120B now cleans up dictation: move those still on the old default.
                if (settings.optString("llm") == Models.BACKUP_LLM) settings.put("llm", Models.DEFAULT_LLM)
                settings.put("schema", 6)
                changed = true
            }
            // v5.2.7: always Auto detect; the Hindi switch alone picks Devanagari or Hinglish.
            val old = settings.optString("lang")
            if (old == "hi" || old == "hinglish") {
                settings.put("deva", old == "hi").put("lang", "auto")
                changed = true
            }
            // The keyboard's Hindi switch became a list of languages.
            if (settings.has("kbHindi")) {
                if (settings.optBoolean("kbHindi")) settings.put("kbLang", "hi_abc")
                settings.remove("kbHindi")
                changed = true
            }
            if (settings.optInt("schema", 0) < 7) {
                // Owner's pick: Hindi is typed as "abc → हिन्दी"; the full Hindi keys stay in Languages.
                if (settings.has("kbLangs")) settings.put("kbLangs", settings.optString("kbLangs").split(',').map { if (it == "hi") "hi_abc" else it }.distinct().joinToString(","))
                if (settings.optString("kbLang") == "hi") settings.put("kbLang", "hi_abc")
                settings.put("schema", 7)
                changed = true
            }
            if (settings.optInt("schema", 0) < 8) {
                // GPT-OSS 120B now answers AI chat too: move those still on the old default.
                if (settings.optString("chatModel") == Models.BACKUP_LLM) settings.put("chatModel", Models.DEFAULT_LLM)
                settings.put("schema", 8)
                changed = true
            }
            if (settings.optInt("schema", 0) < 9) {
                // Owner's pick: Write is the default mode.
                settings.put("mode", "write").put("schema", 9)
                changed = true
            }
            if (settings.optInt("schema", 0) < 10) {
                // Owner's pick: Write makes no extra AI call to "fix" words.
                settings.put("fixWrite", false).put("schema", 10)
                changed = true
            }
            // The "Custom API URL" box is gone: a stray keystroke in it broke every dictation.
            if (settings.has("baseUrl")) { settings.remove("baseUrl"); changed = true }
            if (changed) writeEnc("s", settings.toString())
        }
    }

    /** Keystore can fail for a moment (right after boot or an update): retry before giving up. */
    private fun readEnc(k: String): String? {
        val saved = sp.getString(k, null) ?: return null
        repeat(3) {
            runCatching { return Crypto.decStr(saved).also { unread.remove(k) } }
            Thread.sleep(150)
        }
        unread.add(k)
        return null
    }
    private fun writeEnc(k: String, v: String) {
        if (k !in unread) runCatching { sp.edit().putString(k, Crypto.encStr(v)).apply() }
    }

    /** Read again what failed at startup (Keystore is often not ready right after a restart). */
    fun recover() {
        synchronized(lock) {
            if ("s" in unread) readEnc("s")?.let { runCatching { settings = JSONObject(it); migrate() } }
            if ("h" in unread) readEnc("h")?.let { runCatching {
                val old = JSONArray(it)
                for (i in 0 until old.length()) history.put(old.get(i)) // newest first
                writeEnc("h", history.toString())
            } }
        }
    }

    fun str(k: String): String = synchronized(lock) {
        if (settings.has(k)) settings.optString(k) else (DEF[k] as? String ?: "")
    }

    fun bool(k: String): Boolean = synchronized(lock) {
        if (settings.has(k)) settings.optBoolean(k) else (DEF[k] as? Boolean ?: false)
    }

    fun put(k: String, v: Any) {
        synchronized(lock) {
            settings.put(k, v)
            // a newly entered key replaces settings that cannot be read
            if (k == "key") unread.remove("s")
            writeEnc("s", settings.toString())
        }
        fire()
    }

    var apiKey: String
        get() = str("key")
        set(v) = put("key", v)

    /** "day,voice,text;…": AI requests answered in the last 7 days, today first, from this device only. */
    fun countUse(voice: Boolean) = synchronized(lock) {
        val day = java.time.LocalDate.now().toString()
        val days = str("usage").split(";").map { it.split(",") }
            .filter { it.size == 3 && it[0] > java.time.LocalDate.now().minusDays(7).toString() }
        val old = days.firstOrNull { it[0] == day }
        val v = (old?.get(1)?.toIntOrNull() ?: 0) + if (voice) 1 else 0
        val t = (old?.get(2)?.toIntOrNull() ?: 0) + if (voice) 0 else 1
        put("usage", (listOf("$day,$v,$t") + days.filter { it[0] != day }.map { it.joinToString(",") }).joinToString(";"))
    }

    /** What is used and what is left, as the providers last reported it. */
    fun quotaText(): String {
        val today = java.time.LocalDate.now()
        val days = str("usage").split(";").map { it.split(",") }.filter { it.size == 3 && it[0] > today.minusDays(7).toString() }
        fun sum(list: List<List<String>>, i: Int) = list.sumOf { it[i].toIntOrNull() ?: 0 }
        val now = days.filter { it[0] == today.toString() }
        fun left(k: String, name: String) = str(k).split("/").takeIf { it.size == 2 }
            ?.let { "Groq $name: ${it[0]} of ${it[1]} requests left today" } ?: "Groq $name: not checked yet"
        return listOf("This device today: ${sum(now, 1)} voice, ${sum(now, 2)} text requests",
            "Last 7 days: ${sum(days, 1)} voice, ${sum(days, 2)} text",
            left("qVoice", "voice"), left("qText", "text"),
            "Google and ChatGPT don't report what is left.").joinToString("\n")
    }

    /** Speech goes to Gemini first when it is the default AI for everything. */
    fun googleFirst() = bool("aiAll") && str("aiProvider") == "google" && str("gkey").isNotBlank()

    fun isDark(): Boolean = synchronized(lock) {
        if (settings.has("dark")) settings.optBoolean("dark")
        else (app.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    /** What the app screen may see. The API key itself is never included. */
    fun publicJson(): String {
        val o = JSONObject()
        synchronized(lock) {
            for ((k, v) in DEF) if (k != "key" && k != "key2" && k != "gkey") o.put(k, if (settings.has(k)) settings.get(k) else v)
        }
        o.put("dark", isDark())
        val key = apiKey
        o.put("hasKey", key.isNotBlank())
        o.put("hasBackup", str("key2").isNotBlank())
        o.put("hasGoogle", str("gkey").isNotBlank())
        o.put("asrOk", Asr.available)
        o.put("keyHint", if (key.length > 8) "gsk_…" + key.takeLast(4) else "")
        o.put("version", BuildConfig.VERSION_NAME)
        o.put("owner", Owner.NAME)
        return o.toString()
    }

    /** Whitelisted and type-checked. The UI can never write the key through this. */
    fun putFromUi(k: String, v: Any?): Boolean {
        if (k == "key" || k == "key2" || k == "gkey" || k == "usage" || k == "qVoice" || k == "qText") return false
        val def = DEF[k] ?: return false
        return when {
            def is Boolean && v is Boolean -> { if (k == "kbDark") put("kbTheme", ""); put(k, v); true }
            def is String && v is String && v.length <= 20000 -> { put(k, v); true }
            else -> false
        }
    }

    /** Correct spellings from the Spellings list ("heard = correct" -> "correct"), used as Whisper vocabulary. */
    fun vocabulary(): List<String> = str("spell").split("\n").mapNotNull { line ->
        val i = line.indexOf('=')
        val w = (if (i >= 0) line.substring(i + 1) else line).trim()
        w.takeIf { it.isNotEmpty() && it.length <= 40 }
    }.distinct()

    fun applySpell(text: String): String {
        var t = text
        for (line in str("spell").split("\n")) {
            val i = line.indexOf('=')
            if (i <= 0) continue
            val a = line.substring(0, i).trim()
            val b = line.substring(i + 1).trim()
            if (a.isEmpty()) continue
            // whole words only: a rule for "blity" must not rewrite "ability"
            t = t.replace(Regex("(?<![\\p{L}\\p{M}\\p{N}])${Regex.escape(a)}(?![\\p{L}\\p{M}\\p{N}])", RegexOption.IGNORE_CASE), Regex.escapeReplacement(b))
        }
        return t
    }

    // ---------- history ----------
    fun historyJson(): String = synchronized(lock) {
        val out = JSONArray()
        for (i in 0 until history.length()) {
            val o = history.getJSONObject(i)
            out.put(
                JSONObject().put("id", o.optString("id")).put("t", o.optLong("t"))
                    .put("text", o.optString("text")).put("status", o.optString("status"))
                    .put("err", o.optString("err")).put("mode", o.optString("mode"))
            )
        }
        out.toString()
    }

    private fun find(id: String): JSONObject? {
        for (i in 0 until history.length()) {
            val o = history.getJSONObject(i)
            if (o.optString("id") == id) return o
        }
        return null
    }

    fun item(id: String): JSONObject? = synchronized(lock) { find(id)?.let { JSONObject(it.toString()) } }

    fun addItem(o: JSONObject) {
        synchronized(lock) {
            val a = JSONArray().put(o)
            for (i in 0 until history.length()) a.put(history.get(i))
            while (a.length() > MAX) {
                val last = a.getJSONObject(a.length() - 1)
                File(audioDir, last.optString("id") + ".enc").delete()
                a.remove(a.length() - 1)
            }
            history = a
            writeEnc("h", history.toString())
        }
        fire()
    }

    fun patchItem(id: String, fn: (JSONObject) -> Unit) {
        synchronized(lock) {
            val o = find(id) ?: return
            fn(o)
            writeEnc("h", history.toString())
        }
        fire()
    }

    fun removeItem(id: String) {
        synchronized(lock) {
            val a = JSONArray()
            for (i in 0 until history.length()) {
                val o = history.getJSONObject(i)
                if (o.optString("id") != id) a.put(o)
            }
            history = a
            writeEnc("h", history.toString())
        }
        File(audioDir, "$id.enc").delete()
        fire()
    }

    fun clearHistory() {
        synchronized(lock) {
            history = JSONArray()
            writeEnc("h", "[]")
        }
        audioDir.listFiles()?.forEach { it.delete() }
        fire()
    }

    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    private fun fire() { main.post { for (l in listeners) l() } }

    companion object {
        const val MAX = 40
        val DEF: Map<String, Any> = linkedMapOf<String, Any>(
            "key" to "", "key2" to "", "gkey" to "", "usage" to "", "kbDark" to true, "kbTheme" to "", "mode" to "write", "lang" to "auto", "speaks" to "", "askedSpeaks" to false, "deva" to false, "target" to "en",
            "stt" to Models.DEFAULT_STT, "llm" to Models.DEFAULT_LLM,
            "chatModel" to Models.DEFAULT_LLM,
            "hold" to "panel", "explainIn" to "hinglish", "fixWrite" to false,
            "asr" to true, "aiAll" to false, "googleModel" to "", "qVoice" to "", "qText" to "", "autoCopy" to true, "keepHist" to true, "sounds" to false, "spell" to "",
            "dark" to false, "bubble" to true, "payPause" to true,
            "updates" to "auto",
            // Advanced keyboard
            "kbNumRow" to true, "kbGlide" to true, "kbCorrect" to true, "kbSound" to false, "kbVibrate" to true, "kbCaps" to true, "kbSuggest" to true, "kbShots" to true, "kbEmojiRow" to false, "aiProvider" to "gpt", "kbBorders" to true, "kbBright" to "60", "kbBlur" to "0", "kbFont" to "", "kbBold" to false, "kbSize" to "100",
            "kbLangs" to "en,hi_abc", "kbLang" to "en", "kbHeight" to "M-", "kbPill" to "S", "kbHand" to "Off"
        )

        @Volatile private var inst: Store? = null
        fun get(ctx: Context): Store = inst ?: synchronized(this) {
            inst ?: Store(ctx.applicationContext).also { inst = it; Groq.onUse = it::countUse; Groq.onQuota = { voice, left -> it.put(if (voice) "qVoice" else "qText", left) } }
        }
    }
}
