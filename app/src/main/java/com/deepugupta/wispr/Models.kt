/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import org.json.JSONArray
import org.json.JSONObject

/**
 * Future-proof Groq / OpenAI-compatible speech & text model catalog (OCR / vision removed).
 * Dynamically discovers BOTH new Whisper/STT models AND new Text/LLM models returned live
 * by /models, and automatically skips models Groq removes or deprecates.
 */
object Models {
    enum class Kind { STT, TEXT }

    class M(
        val id: String,
        val label: String,
        val note: String,
        val kind: Kind,
        val preview: Boolean = false,
        val web: Boolean = false
    )

    val ALL: List<M> = listOf(
        M("whisper-large-v3", "Whisper Large v3", "Most accurate, best for fast speech", Kind.STT),
        M("whisper-large-v3-turbo", "Whisper v3 Turbo", "Fastest", Kind.STT),

        M("qwen/qwen3.8-27b", "Qwen 3.8 27B", "Best for Hinglish, translate and chat (default)", Kind.TEXT, preview = true),
        M("openai/gpt-oss-120b", "GPT-OSS 120B", "Backup when the default hits its limit", Kind.TEXT),
        M("openai/gpt-oss-20b", "GPT-OSS 20B", "Fastest replies", Kind.TEXT),
        M("qwen/qwen3.6-27b", "Qwen 3.6 27B", "Strong multilingual", Kind.TEXT, preview = true),
        M("groq/compound", "Groq Compound", "Searches the web for live answers (250/day)", Kind.TEXT, web = true),
        M("groq/compound-mini", "Groq Compound Mini", "Quick web search answers (250/day)", Kind.TEXT, web = true)
    )

    const val DEFAULT_STT = "whisper-large-v3"
    const val FAST_STT = "whisper-large-v3-turbo"
    const val DEFAULT_LLM = "qwen/qwen3.8-27b"
    const val BACKUP_LLM = "openai/gpt-oss-120b"

    /** Models that browse the web with Groq's browser_search tool, cheapest first. */
    val SEARCH = listOf("openai/gpt-oss-20b", "openai/gpt-oss-120b")

    val DEAD: Set<String> = setOf(
        "llama-3.3-70b-versatile", "llama-3.1-8b-instant", "llama3-70b-8192", "llama3-8b-8192",
        "qwen/qwen3-32b", "meta-llama/llama-4-scout-17b-16e-instruct", "meta-llama/llama-4-maverick-17b-128e-instruct",
        "gemma2-9b-it", "mixtral-8x7b-32768", "deepseek-r1-distill-llama-70b", "moonshotai/kimi-k2-instruct",
        "moonshotai/kimi-k2-instruct-0905", "distil-whisper-large-v3-en"
    )

    private val STT_PATTERN = Regex("whisper|transcribe|stt", RegexOption.IGNORE_CASE)
    private val NOT_CHAT = Regex("guard|safeguard|orpheus|tts|whisper|transcribe|embed|moderation|playai", RegexOption.IGNORE_CASE)

    fun find(id: String): M? = ALL.firstOrNull { it.id == id }

    @Volatile var liveIds: Set<String>? = null
        private set

    fun setLive(ids: Set<String>?) { liveIds = ids?.takeIf { it.isNotEmpty() } }

    private fun usable(l: List<String>): List<String> {
        val all = l.filter { it.isNotBlank() }.distinct()
        val live = liveIds
        return if (live != null) all.filter { it in live }.ifEmpty { all } else all
    }

    /** Automatically includes any new live Whisper/STT model Groq introduces in the future. */
    fun sttChain(chosen: String): List<String> {
        val liveStt = liveIds?.filter { STT_PATTERN.containsMatchIn(it) && it !in DEAD }?.sorted().orEmpty()
        return usable(listOf(chosen, DEFAULT_STT, FAST_STT) + liveStt)
    }

    /** Automatically includes any new live Text/LLM model Groq introduces in the future. */
    fun textChain(chosen: String): List<String> {
        val liveText = liveIds?.filter { find(it) == null && it !in DEAD && !NOT_CHAT.containsMatchIn(it) }?.sorted().orEmpty()
        return usable(listOf(chosen, DEFAULT_LLM, BACKUP_LLM) + ALL.filter { it.kind == Kind.TEXT && !it.web }.map { it.id } + liveText)
    }

    fun json(live: Set<String>?): String {
        val a = JSONArray()
        for (m in ALL) {
            a.put(
                JSONObject().put("id", m.id).put("label", m.label).put("note", m.note)
                    .put("kind", m.kind.name.lowercase()).put("preview", m.preview)
                    .put("web", m.web)
                    .put("live", live?.contains(m.id) ?: true)
            )
        }
        live?.filter { id -> find(id) == null && id !in DEAD }?.sorted()?.forEach { id ->
            when {
                STT_PATTERN.containsMatchIn(id) -> a.put(
                    JSONObject().put("id", id).put("label", id).put("note", "Live on Groq")
                        .put("kind", "stt").put("preview", true).put("web", false).put("live", true)
                )
                !NOT_CHAT.containsMatchIn(id) -> a.put(
                    JSONObject().put("id", id).put("label", id.substringAfter('/')).put("note", "Live on Groq")
                        .put("kind", "text").put("preview", true).put("web", false).put("live", true)
                )
            }
        }
        return a.toString()
    }
}
