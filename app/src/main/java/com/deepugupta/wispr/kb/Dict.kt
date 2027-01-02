// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
package com.deepugupta.wispr.kb

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln

/**
 * Offline words for suggestions, autocorrect and glide typing. Pure Kotlin, nothing leaves the phone.
 * Lines are "word frequency" with frequency 0..255 (AOSP scale).
 */
class Dict {
    private val freq = HashMap<String, Int>(90_000) // lower case -> frequency
    private val shown = HashMap<String, String>()   // lower case -> how it is written, when not lower case
    private var sorted = emptyArray<String>()
    private val mine = HashSet<String>()     // the user's own: never corrected

    private val next = HashMap<String, HashMap<String, Int>>() // word -> what the user typed after it, how often

    fun follow(before: String, word: String) {
        next.getOrPut(before.lowercase()) { HashMap() }.merge(word, 1, Int::plus)
    }

    /** What usually comes after [before]: only pairs typed at least twice, most used first. */
    fun after(before: String, n: Int = 3): List<String> =
        next[before.lowercase()]?.entries?.filter { it.value >= 2 }?.sortedByDescending { it.value }?.take(n)?.map { it.key }.orEmpty()

    fun load(lines: Sequence<String>) {
        for (l in lines) {
            val i = l.lastIndexOf(' ')
            if (i <= 0) continue
            add(l.substring(0, i), l.substring(i + 1).toIntOrNull() ?: continue)
        }
        sorted = freq.keys.toTypedArray().apply { sort() }
    }

    private fun add(word: String, f: Int) {
        val k = word.lowercase()
        if (f <= (freq[k] ?: -1)) return
        freq[k] = f
        if (word != k) shown[k] = word else shown.remove(k)
    }

    /** A word the user keeps: suggested, and never autocorrected again. */
    fun learn(word: String) {
        val k = word.lowercase()
        mine.add(k)
        val fresh = k !in freq
        add(word, maxOf(freq[k] ?: 0, LEARNED))
        if (fresh) sorted = sorted.toMutableList().apply { add(-(binarySearch(k) + 1), k) }.toTypedArray()
    }

    fun knows(word: String) = word.lowercase() in freq

    /** Written the way the person started it: "Th" -> "The", "TH" -> "THE". */
    private fun cased(k: String, typed: String): String {
        val w = shown[k] ?: k
        return when {
            typed.length > 1 && typed.all { !it.isLetter() || it.isUpperCase() } -> w.uppercase()
            typed.firstOrNull()?.isUpperCase() == true -> w.replaceFirstChar { it.uppercase() }
            else -> w
        }
    }

    fun complete(prefix: String, n: Int = 3): List<String> {
        val p = prefix.lowercase()
        if (p.isEmpty()) return emptyList()
        var i = sorted.binarySearch(p).let { if (it < 0) -it - 1 else it }
        val best = ArrayList<String>(n + 1)
        while (i < sorted.size && sorted[i].startsWith(p)) {
            val w = sorted[i++]
            val at = best.indexOfFirst { freq.getValue(it) < freq.getValue(w) }
            if (at >= 0) best.add(at, w) else if (best.size < n) best.add(w)
            if (best.size > n) best.removeAt(n)
        }
        return best.map { cased(it, prefix) }
    }

    /**
     * The one word a mistyped word most likely was, or null. Deliberately careful: the owner types Hinglish,
     * so only a slip of one letter (swapped, missed, extra, or the key next door) towards a common word counts.
     */
    fun correct(word: String, evenMine: Boolean = false): String? {
        SHORT[word.lowercase()]?.let { m -> return cased(m, word) }
        val w = word.lowercase()
        if (w in mine && !evenMine) return null
        if (w == "i") return "I".takeIf { word == "i" }
        if (w.length < 2 || w.length > 24 || !w.all { it in 'a'..'z' || it == '\'' }) return null
        // "dont" is listed only as a rare word; the apostrophe form is what was meant
        CONTRACTIONS[w]?.let { return cased(it.lowercase(), word).let { c -> if (it.startsWith("I'")) it else c } }
        if (w in freq && w !in mine) return shown[w]?.takeIf { word == w && it.drop(1) == w.drop(1) && it == "I" }
        if (w.length < 3) return null
        var best: String? = null
        var score = 0f
        fun offer(c: String, weight: Float) {
            val f = freq[c] ?: return
            if (c != w && f >= COMMON && f * weight > score) { score = f * weight; best = c }
        }
        for (i in w.indices) {
            val head = w.substring(0, i)
            val tail = w.substring(i + 1)
            if (i + 1 < w.length) offer(head + w[i + 1] + w[i] + w.substring(i + 2), 1.3f)
            offer(head + tail, if (i > 0 && w[i] == w[i - 1]) 1.1f else 0.8f)
            for (c in NEAR[w[i]].orEmpty()) offer(head + c + tail, 1f)
        }
        for (i in 1..w.length) for (c in "abcdefghijklmnopqrstuvwxyz'") offer(w.substring(0, i) + c + w.substring(i), 0.9f)
        return best?.let { cased(it, word) }
    }

    /**
     * What a space may put in place of [word] without being asked, or null. A word missing from the lists is
     * usually Hinglish ("kshe", "kro"), not a mistake, so only near-certain slips are changed on their own.
     */
    fun autocorrect(word: String): String? {
        if (word.lowercase() in SHORT) return null
        val best = correct(word) ?: return null
        val w = word.lowercase()
        if (w == "i" || w in CONTRACTIONS || w in SLIPS) return best
        val b = best.lowercase()
        val at = w.indices.filter { w.length == b.length && w[it] != b[it] }
        val swapped = at.size == 2 && at[1] == at[0] + 1 && w[at[0]] == b[at[1]] && w[at[1]] == b[at[0]]
        return best.takeIf { swapped && w.length >= 4 }
    }

    /**
     * Glide typing, after the SHARK2 idea FlorisBoard (Apache-2.0) uses: a word is scored by how near the finger went to
     * its keys (location), how alike the two drawings are wherever they sit (shape), and how common the word is.
     * [trace] is the finger path and [keys] the key centres, both in the same units; [keyWidth] scales the errors.
     */
    fun glide(trace: List<Pair<Float, Float>>, keys: Map<Char, Pair<Float, Float>>, keyWidth: Float, n: Int = 3): List<String> {
        if (trace.size < 2 || keyWidth <= 0f) return emptyList()
        fun near(p: Pair<Float, Float>) = keys.filterValues { hypot(it.first - p.first, it.second - p.second) < keyWidth * 1.3f }.keys
        val starts = near(trace.first())
        val ends = near(trace.last())
        val drawn = resample(trace)
        val drawnShape = shape(drawn)
        val length = length(trace)
        val found = ArrayList<Pair<Float, String>>()
        for ((w, f) in freq) {
            if (w.length < 2 || w.first() !in starts || w.last() !in ends) continue
            val path = ArrayList<Pair<Float, Float>>(w.length)
            var last = ' '
            for (c in w) {
                if (c == '\'') continue
                val k = keys[c]
                if (k == null) { path.clear(); break }
                if (c != last) path.add(k)
                last = c
            }
            if (path.size < 2) continue
            if (abs(length(path) - length) > maxOf(length * 0.35f, keyWidth * 1.5f)) continue
            val ideal = resample(path)
            var off = 0f
            var weighted = 0f
            var weights = 0f
            for (i in ideal.indices) {
                val d = distance(ideal[i], drawn[i])
                val weight = if (i < ENDS || i >= ideal.size - ENDS) 3f else 1f // people aim at the first and last key
                off += d
                weighted += d * weight
                weights += weight
            }
            if (off / ideal.size >= 1.2f * keyWidth) continue
            val idealShape = shape(ideal)
            var other = 0f
            for (i in idealShape.indices) other += distance(idealShape[i], drawnShape[i])
            val s = other / idealShape.size / SHAPE_STD
            val l = weighted / weights / keyWidth / LOCATION_STD
            found.add((s * s + l * l) / 2 - FREQUENCY * f / 255f to w)
        }
        return found.sortedBy { it.first }.take(n).map { cased(it.second, "") }
    }

    private fun distance(a: Pair<Float, Float>, b: Pair<Float, Float>) = hypot(a.first - b.first, a.second - b.second)

    /** Centred on its own middle and scaled by its longer side, so only the drawing is left. */
    private fun shape(p: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        var x = 0f; var y = 0f
        var left = p[0].first; var right = left; var top = p[0].second; var bottom = top
        for ((px, py) in p) {
            x += px; y += py
            left = minOf(left, px); right = maxOf(right, px); top = minOf(top, py); bottom = maxOf(bottom, py)
        }
        x /= p.size; y /= p.size
        val side = maxOf(right - left, bottom - top, 1f)
        return p.map { (it.first - x) / side to (it.second - y) / side }
    }

    private fun length(p: List<Pair<Float, Float>>): Float {
        var t = 0f
        for (i in 1 until p.size) t += hypot(p[i].first - p[i - 1].first, p[i].second - p[i - 1].second)
        return t
    }

    /** [SAMPLES] points spread evenly along the path. */
    private fun resample(p: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val step = length(p) / (SAMPLES - 1)
        val out = ArrayList<Pair<Float, Float>>(SAMPLES)
        out.add(p[0])
        var i = 1
        var from = p[0]
        var walked = 0f
        while (out.size < SAMPLES && i < p.size) {
            val d = hypot(p[i].first - from.first, p[i].second - from.second)
            val need = step * out.size - walked
            if (d >= need && d > 0f) {
                val t = need / d
                from = from.first + (p[i].first - from.first) * t to from.second + (p[i].second - from.second) * t
                walked += need
                out.add(from)
            } else {
                walked += d
                from = p[i++]
            }
        }
        while (out.size < SAMPLES) out.add(p.last())
        return out
    }

    private companion object {
        const val SAMPLES = 64
        /** Glide scoring, tuned on simulated swipes over these word lists. */
        const val ENDS = 4
        const val SHAPE_STD = 0.11f
        const val LOCATION_STD = 0.35f
        const val FREQUENCY = 6f
        const val COMMON = 90
        const val LEARNED = 140
        /** Hinglish as it is typed in a hurry, and the word meant: offered as a suggestion, never forced. */
        val SHORT = ("kshe:kaise kse:kaise kro:karo kr:kar krna:karna krne:karne krke:karke krdo:kardo krta:karta skta:sakta skte:sakte " +
            "nhi:nahi nai:nahi bta:bata btao:batao rha:raha rhi:rahi rhe:rahe gya:gaya gyi:gayi pta:pata rkh:rakh rkho:rakho " +
            "kyu:kyun mje:mujhe mjhe:mujhe mra:mera tmhe:tumhe phle:pehle phele:pehle bhot:bahut bht:bahut acha:accha " +
            "thk:thik kch:kuch sth:saath sb:sab ab:ab hmara:hamara bnao:banao bna:bana dkh:dekh dkho:dekho lga:laga lgta:lagta " +
            "seach:search serch:search").split(' ').associate { it.substringBefore(':') to it.substringAfter(':') }.filter { it.key != it.value }
        val SLIPS = setOf("teh", "adn", "hte", "taht", "waht")
        val CONTRACTIONS = mapOf(
            "dont" to "don't", "doesnt" to "doesn't", "didnt" to "didn't", "isnt" to "isn't", "wasnt" to "wasn't",
            "cant" to "can't", "couldnt" to "couldn't", "wouldnt" to "wouldn't", "shouldnt" to "shouldn't",
            "im" to "I'm", "ive" to "I've", "youre" to "you're", "thats" to "that's", "whats" to "what's",
        )
        val NEAR: Map<Char, String> = run {
            val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
            val at = rows.flatMapIndexed { y, r -> r.mapIndexed { x, c -> c to (x + listOf(0f, 0.5f, 1.5f)[y] to y) } }.toMap()
            at.mapValues { (c, p) -> at.filter { (d, q) -> d != c && abs(p.first - q.first) <= 1f && abs(p.second - q.second) <= 1 }.keys.joinToString("") }
        }
    }
}
