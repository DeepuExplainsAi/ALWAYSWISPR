// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
package com.deepugupta.wispr.kb

/** "abc → हिन्दी": Hindi as people type it in English letters, turned into Devanagari. Works offline. */
object Translit {
    /** Everyday words the rules below would get wrong, shorthand included. */
    private val WORDS = ("hai:है hain:हैं hu:हूँ hoon:हूँ nahi:नहीं nahin:नहीं nhi:नहीं mai:मैं main:मैं me:में mein:में " +
        "ye:ये yeh:यह wo:वो woh:वह kya:क्या kyu:क्यों kyun:क्यों kyon:क्यों ko:को ki:की ka:का ke:के se:से pe:पे par:पर " +
        "aur:और bhi:भी hi:ही to:तो ek:एक kuch:कुछ bahut:बहुत accha:अच्छा acha:अच्छा theek:ठीक thik:ठीक " +
        "kro:करो kr:कर krna:करना krne:करने krke:करके kshe:कैसे kaise:कैसे sahi:सही chahiye:चाहिए liye:लिए " +
        "maine:मैंने tum:तुम aap:आप hum:हम mujhe:मुझे mera:मेरा meri:मेरी naam:नाम yahan:यहाँ wahan:वहाँ kahan:कहाँ " +
        "haan:हाँ han:हाँ ji:जी bhai:भाई gaya:गया gya:गया gayi:गई hua:हुआ hui:हुई raha:रहा rha:रहा rahi:रही rhe:रहे rahe:रहे " +
        "pani:पानी pyar:प्यार dost:दोस्त kyonki:क्योंकि lekin:लेकिन phir:फिर fir:फिर abhi:अभी sab:सब had:हद chiz:चीज़ cheez:चीज़")
        .split(' ').associate { it.substringBefore(':') to it.substringAfter(':') }

    private val CONSONANTS = mapOf(
        "ksh" to "क्ष", "chh" to "छ", "shr" to "श्र", "gy" to "ज्ञ", "kh" to "ख", "gh" to "घ", "ch" to "च", "jh" to "झ",
        "th" to "थ", "dh" to "ध", "ph" to "फ", "bh" to "भ", "sh" to "श",
        "k" to "क", "g" to "ग", "j" to "ज", "t" to "त", "d" to "द", "n" to "न", "p" to "प", "f" to "फ", "b" to "ब",
        "m" to "म", "y" to "य", "r" to "र", "l" to "ल", "v" to "व", "w" to "व", "s" to "स", "h" to "ह", "z" to "ज़",
        "q" to "क", "c" to "क", "x" to "क्स",
    )

    /** Each sound on its own, and as the sign after a consonant. */
    private val VOWELS = mapOf(
        "aa" to ("आ" to "ा"), "ee" to ("ई" to "ी"), "ii" to ("ई" to "ी"), "oo" to ("ऊ" to "ू"), "ai" to ("ऐ" to "ै"), "au" to ("औ" to "ौ"),
        "a" to ("अ" to ""), "i" to ("इ" to "ि"), "u" to ("उ" to "ु"), "e" to ("ए" to "े"), "o" to ("ओ" to "ो"),
    )

    /** At the end of a word a short vowel is nearly always meant long: "mera", "pani". */
    private val LAST = mapOf("a" to ("आ" to "ा"), "i" to ("ई" to "ी"))

    fun hindi(word: String): String {
        val w = word.lowercase()
        WORDS[w]?.let { return it }
        val out = StringBuilder()
        var i = 0
        var bare: String? = null // the consonant just written, still without a vowel
        fun <T> match(map: Map<String, T>) = (3 downTo 1).firstNotNullOfOrNull { n ->
            if (i + n <= w.length) map[w.substring(i, i + n)]?.let { it to n } else null
        }
        while (i < w.length) {
            val vowel = match(VOWELS)
            if (vowel != null) {
                val (sound, n) = vowel
                val v = if (i + n == w.length && i > 0) LAST[w.substring(i)] ?: sound else sound
                out.append(if (bare == null) v.first else v.second)
                bare = null
                i += n
                continue
            }
            val (letter, n) = match(CONSONANTS) ?: return word
            val last = bare
            // "hindi", "rang": an n before another consonant is the dot above
            val dot = w[i] == 'n' && i > 0 && last == null && i + 1 < w.length && w[i + 1] in "dtkgjpb"
            if (dot) { out.append('ं'); i++; continue }
            // written together: doubled letters, "st", and a "y" or "r" after the first consonant of a word
            if (last != null && (last == letter || last == "स" && letter in listOf("त", "थ") || out.length == last.length && letter in listOf("य", "र")))
                out.append('्')
            out.append(letter)
            bare = letter
            i += n
        }
        return out.toString()
    }
}
