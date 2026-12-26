// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
package com.deepugupta.wispr

/** The same thing said several ways ("I don't know X, I don't know not-X") goes on separate lines. */
object Parallel {
    private val BREAK = Regex("(?<=[.?!,।])[ \\t]+")

    private fun words(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}']+")).filter { it.isNotEmpty() }.toSet()

    private fun alike(a: String, b: String): Boolean {
        val x = words(a); val y = words(b)
        return minOf(x.size, y.size) >= 5 && x.intersect(y).size >= 0.7 * maxOf(x.size, y.size)
    }

    private fun sentence(s: String): String {
        val t = s.trim().trimEnd(',').replaceFirstChar { it.uppercase() }
        return if (t.last() in ".?!।") t else "$t."
    }

    fun layout(text: String): String = text.split("\n").joinToString("\n") { line ->
        if (line.startsWith("- ")) return@joinToString line
        val out = mutableListOf<String>()
        var plain = ""
        val parts = line.split(BREAK)
        var i = 0
        while (i < parts.size) {
            var end = i + 1
            while (end < parts.size && alike(parts[end - 1], parts[end])) end++
            if (end - i > 1) {
                if (plain.isNotEmpty()) out += plain
                plain = ""
                out += parts.subList(i, end).joinToString("\n") { "- " + sentence(it) }
            } else plain = if (plain.isEmpty()) parts[i] else plain + " " + parts[i]
            i = end
        }
        if (plain.isNotEmpty()) out += plain
        out.joinToString("\n")
    }
}
