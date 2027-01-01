// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
package com.deepugupta.wispr

/** Spoken points ("pehla point …, doosra point …") as a numbered list, when no AI can be reached. */
object Points {
    private val NUMBERS = listOf("first|pehla|pahla|one|1|ek|पहला|एक", "second|doosra|dusra|two|2|do|दूसरा|दो",
        "third|teesra|tisra|three|3|teen|तीसरा|तीन", "fourth|chautha|four|4|char|चौथा|चार", "fifth|paanchva|panchva|five|5|paanch|पांचवा|पांच")
    private const val POINT = "(?:point|number|पॉइंट|नंबर)"
    private val MARK = Regex("(?<![\\p{L}\\p{M}\\p{N}])(?:(${NUMBERS.joinToString("|")}) $POINT|$POINT (${NUMBERS.joinToString("|")}))(?![\\p{L}\\p{M}\\p{N}])[ ,:.-]*", RegexOption.IGNORE_CASE)

    fun layout(text: String): String {
        val marks = MARK.findAll(text).toList()
        val counted = marks.withIndex().all { (i, m) ->
            val said = m.groupValues[1].ifEmpty { m.groupValues[2] }.lowercase()
            i < NUMBERS.size && said in NUMBERS[i].split('|')
        }
        if (marks.size < 2 || !counted) return text
        val head = text.substring(0, marks[0].range.first).trim()
        val items = marks.mapIndexed { i, m ->
            val end = marks.getOrNull(i + 1)?.range?.first ?: text.length
            "${i + 1}. " + text.substring(m.range.last + 1, end).trim().trimEnd(',', '.', '।').replaceFirstChar { it.uppercase() }
        }
        return (listOf(head) + items).filter { it.isNotEmpty() }.joinToString("\n")
    }
}
