/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer

/**
 * Transcript post-processing and hallucination filter:
 *  - Verbose JSON Whisper parsing with segment-level no_speech_prob hallucination filtering
 *  - Curated 12+ language subtitle-credit matcher (Amara, ZDF, QTSS, etc.)
 *  - Post-processing output sanitizer (EMPTY sentinel, quote stripping)
 *  - Distrust-EMPTY guard for real dictations (>= 12 alphanumeric chars)
 *  - 12-word sliding-window prompt-echo detector
 *  - Instruction-execution guard (stops LLM from answering/executing dictated instructions)
 */
object TranscriptCore {

    private const val HALLUCINATION_NO_SPEECH_THRESHOLD = 0.1
    const val MIN_CHARS_TO_DISTRUST_EMPTY = 12

    private val HALLUCINATION_PHRASES = setOf(
        "thank you",
        "thank you for watching",
        "thank you very much",
        "thank you so much",
        "thanks for watching",
        "please subscribe",
        "like and subscribe",
        "subtitles by",
        "subtitles by the amara.org community",
        "you"
    )

    private val KNOWN_SUBTITLE_CREDITS = listOf(
        // English
        "Subtitles by the Amara.org community",
        "Subtitles made by the community of Amara.org",
        "Subtitles created by the Amara.org community",
        // German
        "Untertitel im Auftrag des ZDF",
        "Untertitel im Auftrag des ZDF für funk",
        "Untertitelung im Auftrag des ZDF",
        "Untertitelung im Auftrag des ZDF für funk",
        "Untertitelung des ZDF",
        "Untertitelung des ZDF für funk",
        "Untertitel der Amara.org-Community",
        "Untertitelung aufgrund der Amara.org-Community",
        // French
        "Sous-titres réalisés par la communauté d'Amara.org",
        "Sous-titres réalisés para la communauté d'Amara.org",
        "Sous-titrage Société Radio-Canada",
        "Sous-titrage ST' 501",
        // Spanish
        "Subtítulos realizados por la comunidad de Amara.org",
        "Subtítulos por la comunidad de Amara.org",
        "Subtitulado por la comunidad de Amara.org",
        // Italian
        "Sottotitoli creati dalla comunità Amara.org",
        "Sottotitoli e revisione a cura di QTSS",
        "Sottotitoli a cura di QTSS",
        // Portuguese
        "Legendas pela comunidade Amara.org",
        // Dutch
        "Ondertitels ingediend door de Amara.org gemeenschap",
        "Ondertiteld door de Amara.org gemeenschap",
        "Ondertiteling door de Amara.org gemeenschap",
        // Polish
        "Napisy stworzone przez społeczność Amara.org",
        "Napisy wykonane przez społeczność Amara.org",
        // Norwegian / Danish
        "Undertekster av Ai-Media",
        "Undertekster af Ai-Media",
        // Turkish
        "Altyazı M.K.",
        // Russian
        "Субтитры сделал DimaTorzok",
        "Субтитры создавал DimaTorzok",
        "Субтитры подготовлены сообществом Amara.org",
        "Редактор субтитров А.Синецкая Корректор А.Егорова",
        // Chinese
        "字幕by索兰娅",
        "字幕由Amara.org社区提供",
        "字幕志愿者 杨茜茜",
        // Arabic
        "ترجمة نانسي قنقر"
    )

    private val NORMALIZED_CREDITS: Set<String> = KNOWN_SUBTITLE_CREDITS.map { normalizeCredit(it) }.toSet()

    private val INSTRUCTION_MARKERS = setOf(
        "ask", "answer", "compose", "create", "draft", "email", "generate", "make",
        "message", "prompt", "reply", "respond", "response", "summarize", "tell",
        "translate", "write", "claude", "chatgpt", "ai", "llm",
        "likho", "banao", "bhejo", "batao"
    )

    private val STOP_WORDS = setOf(
        "a", "an", "and", "are", "as", "at", "be", "but", "by", "can", "could",
        "for", "from", "had", "has", "have", "he", "her", "him", "his", "i", "if",
        "in", "into", "is", "it", "its", "just", "me", "my", "of", "on", "or", "our",
        "please", "she", "so", "that", "the", "their", "them", "then", "there", "this",
        "to", "um", "uh", "was", "we", "were", "what", "when", "where", "who", "with",
        "would", "you", "your"
    )

    private val ASSISTANT_PREAMBLE = Regex(
        "(?i)^\\s*(sure|certainly|absolutely|here(?:'s| is)|i(?:'d| would) be happy to|i can)\\b"
    )

    private val MODELS_SUPPORTING_VERBOSE_JSON = setOf(
        "whisper-1",
        "whisper-large-v3",
        "whisper-large-v3-turbo"
    )

    fun responseFormat(model: String): String =
        if (model.trim().lowercase() in MODELS_SUPPORTING_VERBOSE_JSON) "verbose_json" else "json"

    /** The language to force when the user picked English/Hindi/Hinglish but Whisper heard something else; else null. */
    fun retryLanguage(body: String, lang: String): String? {
        val heard = runCatching { JSONObject(body).optString("language") }.getOrDefault("").lowercase()
        // Auto: Whisper often takes Hindi for Punjabi, or writes it in Urdu script. Ask again as Hindi.
        if (lang == "auto") return if (heard in setOf("punjabi", "pa", "urdu", "ur")) "hi" else null
        if (lang !in setOf("en", "hi", "hinglish")) return null
        if (heard.isEmpty() || heard in setOf("english", "hindi", "urdu", "en", "hi", "ur")) return null
        return if (lang == "en") "en" else "hi"
    }

    /**
     * Parses Whisper JSON / verbose_json response. Returns "" if silence/hallucination is detected.
     */
    fun parseTranscriptionResponse(body: String, hint: String? = null): String {
        val json = runCatching { JSONObject(body) }.getOrNull()
        if (json != null && json.has("text")) {
            var text = json.optString("text", "").trim()
            val all = json.optJSONArray("segments")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
            val good = all.filterNot { isJunkSegment(it) }
            if (good.size < all.size) text = good.joinToString(" ") { it.optString("text").trim() }.trim()
            val segments = JSONArray(good)
            if (text.isEmpty() || isHallucination(text, segments) || isHintEcho(text, hint.orEmpty(), good)) return ""
            return text
        }
        return body.lines().joinToString(" ").trim()
    }

    /** Whisper's own signs of a bad segment: unsure non-speech, or a repetition loop. */
    private fun isJunkSegment(s: JSONObject): Boolean =
        (s.optDouble("no_speech_prob", 0.0) > 0.6 && s.optDouble("avg_logprob", 0.0) < -1) || s.optDouble("compression_ratio", 0.0) > 2.4

    /** On unclear audio Whisper writes back the style hint it was given. */
    private fun isHintEcho(text: String, hint: String, segments: List<JSONObject>): Boolean {
        val n = normalizeCredit(text)
        return n.split(" ").size >= 3 && " ${normalizeCredit(hint)} ".contains(" $n ") &&
            segments.any { !(it.has("text") && it.optString("text").isBlank()) && it.optDouble("no_speech_prob", 0.0) >= HALLUCINATION_NO_SPEECH_THRESHOLD }
    }

    fun isHallucination(text: String, segments: JSONArray?): Boolean {
        val normalized = text.lowercase().trim { it.isWhitespace() || !it.isLetterOrDigit() }
        val matchesKnown = normalized in HALLUCINATION_PHRASES || isSubtitleCredit(text)
        if (!matchesKnown) return false

        // When verbose_json segments exist, require no_speech_prob >= 0.1 in every segment
        // so genuine short dictations like "Thank you" are preserved.
        if (segments != null && segments.length() > 0) {
            for (i in 0 until segments.length()) {
                val seg = segments.optJSONObject(i) ?: return false
                val rawVal = seg.opt("no_speech_prob")
                if (rawVal !is Number) return false
                val prob = rawVal.toDouble()
                if (prob < HALLUCINATION_NO_SPEECH_THRESHOLD || prob > 1.0) return false
            }
            return true
        }
        // Fallback when provider returned plain JSON without segments: only suppress exact subtitle credits
        // or classic YouTube outro hallucinations ("thanks for watching", "please subscribe").
        return isSubtitleCredit(text) || normalized in setOf(
            "thanks for watching", "thank you for watching", "please subscribe", "like and subscribe"
        )
    }

    fun isSubtitleCredit(text: String): Boolean {
        val norm = normalizeCredit(text)
        if (norm.isEmpty()) return false
        if (norm in NORMALIZED_CREDITS) return true
        val lastSpace = norm.lastIndexOf(' ')
        if (lastSpace <= 0) return false
        val tail = norm.substring(lastSpace + 1)
        if (tail.length == 4 && tail.all { it in '0'..'9' } && (tail.startsWith("19") || tail.startsWith("20"))) {
            return norm.substring(0, lastSpace) in NORMALIZED_CREDITS
        }
        return false
    }

    internal fun normalizeCredit(text: String): String {
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFKD)
        val stripped = decomposed.replace(Regex("\\p{M}+"), "").lowercase()
        val sb = StringBuilder()
        var pendingSpace = false
        for (ch in stripped) {
            if (ch.isLetterOrDigit()) {
                if (pendingSpace && sb.isNotEmpty()) sb.append(' ')
                pendingSpace = false
                sb.append(ch)
            } else {
                pendingSpace = true
            }
        }
        return sb.toString()
    }

    /** Strips <dictation> wrappers and surrounding quotes; returns "" if EMPTY sentinel. */
    fun sanitizePostProcessed(value: String, rawTranscript: String): String {
        var result = value.replace(Regex("</?dictation>"), "").trim()
        if (result.isEmpty()) return ""
        val quoted = result.length > 1 &&
            (result.first() == '"' || result.first() == '“') &&
            (result.last() == '"' || result.last() == '”')
        if (quoted && !(rawTranscript.startsWith("\"") || rawTranscript.startsWith("“"))) {
            result = result.substring(1, result.length - 1).trim()
        }
        if (result == "EMPTY") return ""
        return result
    }

    fun shouldDistrustEmptyCleanup(rawTranscript: String): Boolean =
        rawTranscript.count { it.isLetterOrDigit() } >= MIN_CHARS_TO_DISTRUST_EMPTY

    /**
     * 12-word sliding-window detector: flags when the LLM echoes chunks of the system prompt
     * that were not spoken in the raw transcript.
     */
    fun echoesPrompt(output: String, rawTranscript: String, promptParts: List<String>): Boolean {
        fun passages(value: String): Set<String> {
            val tokens = value.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val width = 12
            if (tokens.size < width) return emptySet()
            val out = HashSet<String>()
            for (i in 0..(tokens.size - width)) {
                out += tokens.subList(i, i + width).joinToString(" ")
            }
            return out
        }
        val unspoken = passages(output) - passages(rawTranscript)
        if (unspoken.isEmpty()) return false
        return promptParts.any { part ->
            val p = passages(part)
            unspoken.any { it in p }
        }
    }

    /**
     * Detects when the cleanup LLM answered or executed a dictated instruction instead of cleaning it.
     */
    fun appearsToHaveExecutedInstruction(
        rawTranscript: String,
        cleanedTranscript: String,
        isTranslateMode: Boolean = false
    ): Boolean {
        if (isTranslateMode) return false
        val rawTokens = significantTokens(rawTranscript)
        val cleanedTokens = significantTokens(cleanedTranscript)
        if (rawTokens.isEmpty() || cleanedTokens.isEmpty()) return false

        val rawMarkers = rawTokens.intersect(INSTRUCTION_MARKERS)
        if (rawMarkers.isEmpty()) return false

        val preservedMarkers = rawMarkers.intersect(cleanedTokens)
        val overlap = rawTokens.intersect(cleanedTokens)
        val overlapRatio = overlap.size.toDouble() / maxOf(rawTokens.size, 1).toDouble()

        val cleanedHasPreamble = ASSISTANT_PREAMBLE.containsMatchIn(cleanedTranscript)
        val rawHasPreamble = ASSISTANT_PREAMBLE.containsMatchIn(rawTranscript)

        return (cleanedHasPreamble && !rawHasPreamble) ||
            (preservedMarkers.isEmpty() && overlapRatio < 0.35)
    }

    private fun significantTokens(text: String): Set<String> =
        text.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length > 1 && it !in STOP_WORDS }
            .toSet()

    /** Rough sound of each word, so "मीटिंग" / "miting" / "meeting" compare equal. */
    private fun sounds(text: String): List<String> =
        Translit.toRoman(text).lowercase().replace("ph", "f").replace("w", "v")
            .split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
            .map { it.take(1) + it.drop(1).replace(Regex("[aeiouy]"), "").replace(Regex("(.)\\1+"), "$1") }

    private val CORRECTION = Regex("\\b(?:sorry|no actually|i mean|wait|rather|scratch|never mind|cut|delete|nahi nahi|matlab|balki|jagah|kaat|hata|chhodo|chodo|rehne do|leave him)\\b|सॉरी|मतलब|नहीं नहीं|काट|हटा|छोड़ो|रहने दो", RegexOption.IGNORE_CASE)

    private val REPLY = Regex("^\\W*(thank|thanks|you're welcome|you are welcome|welcome|sure|no problem|my pleasure|happy to|glad)\\b", RegexOption.IGNORE_CASE)
    private val SPOKEN_REPLY = Regex("थैंक|धन्यवाद|शुक्रिया|श्योर|वेलकम|شکریہ")

    private val HINDI_WORDS = "hai hain nahi nahin mein hun vahan mujhe mera meri aur bhi kya lekin wahan yahan aap tum raha rahi tha thi hoga liye ka ki ke ko se karna jana jaana lana chalna".split(" ").toSet()
    private fun hindiWords(t: String) = Translit.toRoman(t).lowercase().split(Regex("[^a-z]+")).count { it in HINDI_WORDS }

    /** Spoken Hindi came back as English. */
    private fun translated(raw: String, out: String): Boolean {
        val said = hindiWords(raw.split(CORRECTION).last()) // taken-back words do not count
        return said >= 3 && !Translit.hasNonLatinIndic(out) && hindiWords(out) < said * 0.7
    }

    /** The model replied to the speaker, or dropped a big part of what was said. */
    private fun changedWhatWasSaid(raw: String, out: String): Boolean {
        val said = sounds(stripFillers(raw))
        val written = sounds(out)
        if (said.isEmpty() || written.isEmpty()) return false
        val heard = said.toSet()
        // added words or whole lines the speaker never said
        if (written.size > said.size * 1.2 + 3) return true
        // spellings can't be compared across scripts ("क्वेश्चन" -> "question"), so there only look for a reply
        if (Translit.hasNonLatinIndic(raw) && !Translit.hasNonLatinIndic(out)) {
            if (REPLY.containsMatchIn(out) && !SPOKEN_REPLY.containsMatchIn(raw)) return true
        } else if (written.count { it in heard } < written.size * 0.4) return true
        if (Regex("[?？]\\s*$").containsMatchIn(raw) && out.none { it == '?' || it == '？' } &&
            written.count { it in heard } < written.size * 0.7) return true
        // words went missing: a self-correction may take back half, plain tidying hardly any
        val spare = if (CORRECTION.containsMatchIn(raw)) said.size / 2 + 2 else said.size / 5 + 1
        return said.size - written.size > spare
    }

    data class GuardedOutcome(
        val text: String,
        val isEmptyFiller: Boolean = false,
        val rejectedReason: String? = null
    )

    /**
     * Applies all post-processing guardrails in one pass.
     * If a guardrail triggers (prompt echo, instruction execution, or distrusted EMPTY),
     * safely falls back to the raw transcript instead of pasting garbage or losing speech.
     */
    /** Pure hesitation sounds; plain "um" is a real word in German and Portuguese, so it is left to the cleanup model. */
    private const val SOUND = "(?<![\\p{L}\\p{M}-])(?:u+m{2,}|u{2,}m+|u+h+m*|h+m{2,}|e+r+m+|अं+|उम्+)(?![\\p{L}\\p{M}-])"
    private val HESITATION = Regex(",? *$SOUND(?= *(?:[.?!]|$))|$SOUND[,…]* *", RegexOption.IGNORE_CASE)
    private fun stripFillers(text: String): String = text.replace(HESITATION, "").trim()

    fun applyPostProcessGuards(
        rawTranscript: String,
        llmOutput: String,
        systemPrompt: String,
        isTranslateMode: Boolean = false
    ): GuardedOutcome = guard(rawTranscript, llmOutput, systemPrompt, isTranslateMode).let { it.copy(text = stripFillers(it.text)) }

    private fun guard(
        rawTranscript: String,
        llmOutput: String,
        systemPrompt: String,
        isTranslateMode: Boolean = false
    ): GuardedOutcome {
        val cleaned = sanitizePostProcessed(llmOutput, rawTranscript)
        if (cleaned.isEmpty()) {
            return if (shouldDistrustEmptyCleanup(rawTranscript)) {
                GuardedOutcome(rawTranscript, isEmptyFiller = false, rejectedReason = "distrusted_empty")
            } else {
                GuardedOutcome("", isEmptyFiller = true)
            }
        }
        if (echoesPrompt(cleaned, rawTranscript, listOf(systemPrompt))) {
            return GuardedOutcome(rawTranscript, rejectedReason = "prompt_echo")
        }
        if (appearsToHaveExecutedInstruction(rawTranscript, cleaned, isTranslateMode)) {
            return GuardedOutcome(rawTranscript, rejectedReason = "instruction_execution")
        }
        if (!isTranslateMode && changedWhatWasSaid(rawTranscript, cleaned)) {
            return GuardedOutcome(rawTranscript, rejectedReason = "changed_meaning")
        }
        if (!isTranslateMode && translated(rawTranscript, cleaned)) {
            return GuardedOutcome(rawTranscript, rejectedReason = "translated")
        }
        return GuardedOutcome(cleaned)
    }
}
