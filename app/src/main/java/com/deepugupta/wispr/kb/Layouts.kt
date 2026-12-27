// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
package com.deepugupta.wispr.kb

/**
 * One key. [id] starting with ':' is an action ("kb.*" style actions live in [Board]); anything else is typed.
 * [w] is the width in letter-key units, [alt] the long-press choices.
 */
class Key(val id: String, val label: String = id, val w: Float = 1f, val alt: String = "", val on: Boolean = false) {
    /** A lone ":" is a character like any other. */
    val action get() = id.length > 1 && id[0] == ':'
}

object Layouts {
    const val SHIFT = ":shift"
    const val DEL = ":del"
    const val SPACE = ":space"
    const val ENTER = ":enter"

    private val ALTS = mapOf(
        'q' to "1", 'w' to "2", 'e' to "3éèêë", 'r' to "4", 't' to "5", 'y' to "6", 'u' to "7úùûü", 'i' to "8íìîï",
        'o' to "9óòôöõ", 'p' to "0", 'a' to "@áàâäã", 's' to "#ß", 'd' to "₹", 'f' to "_", 'g' to "&", 'h' to "-",
        'j' to "+", 'k' to "(", 'l' to ")", 'z' to "*", 'x' to "\"", 'c' to "'ç", 'v' to ":", 'b' to ";", 'n' to "!ñ", 'm' to "?",
    )

    private fun chars(s: String) = s.map { Key(it.toString(), alt = ALTS[it].orEmpty()) }
    private fun spaced(s: String) = s.split(' ').map { Key(it) }

    private fun bottom(mode: String, modeLabel: String, comma: String, period: String, hindi: Boolean) = listOf(
        Key(mode, modeLabel, 1.5f), Key(comma, alt = if (comma == ",") "'\"" else ""),
        Key(":lang", if (hindi) "EN" else "अ"), Key(SPACE, "space", 4f), Key(period, alt = ".,?!'-:;@"), Key(ENTER, "⏎", 1.5f),
    )

    /** [field]: "email" and "url" swap the comma for what those boxes need. */
    fun letters(numberRow: Boolean, field: String = ""): List<List<Key>> = listOfNotNull(
        chars("1234567890").takeIf { numberRow },
        chars("qwertyuiop"),
        chars("asdfghjkl"),
        listOf(Key(SHIFT, "⇧", 1.5f)) + chars("zxcvbnm") + Key(DEL, "⌫", 1.5f),
        bottom(":sym", "?123", when (field) { "email" -> "@"; "url" -> "/"; else -> "," }, ".", false),
    )

    private val HINDI = listOf(
        "ौ ै ा ी ू ब ह ग द ज ड" to "औ ऐ आ ई ऊ भ ङ घ ध झ ढ",
        "ो े ् ि ु प र क त च ट" to "ओ ए अ इ उ फ ऱ ख थ छ ठ",
        "ं म न व ल स य श ष" to "ँ ण ऩ ऴ ळ ऋ ञ ृ ः",
    )

    /** Devanagari (InScript order); shift gives the second letter of each key. */
    fun hindi(shift: Boolean): List<List<Key>> = HINDI.map { spaced(if (shift) it.second else it.first) }.let { r ->
        listOf(r[0], r[1], listOf(Key(SHIFT, "⇧", 1.5f)) + r[2] + Key(DEL, "⌫", 1.5f), bottom(":sym", "?123", ",", "।", true))
    }

    fun symbols(page: Int): List<List<Key>> = if (page == 1) listOf(
        spaced("1 2 3 4 5 6 7 8 9 0"),
        spaced("@ # ₹ _ & - + ( ) /"),
        listOf(Key(":sym2", "=\\<", 1.5f)) + spaced("* \" ' : ; ! ?") + Key(DEL, "⌫", 1.5f),
        bottom(":abc", "ABC", ",", ".", false),
    ) else listOf(
        spaced("~ ` | • √ π ÷ × ¶ ∆"),
        spaced("£ ¢ € ¥ ^ ° = { } \\"),
        listOf(Key(":sym", "?123", 1.5f)) + spaced("% © ® ™ ✓ [ ]") + Key(DEL, "⌫", 1.5f),
        bottom(":abc", "ABC", "<", ">", false),
    )

    fun numbers(): List<List<Key>> = listOf(
        spaced("1 2 3 - *"),
        spaced("4 5 6 + #"),
        spaced("7 8 9 /") + Key(DEL, "⌫"),
        spaced(", 0 . =") + Key(ENTER, "⏎"),
    )

    fun editPad(selecting: Boolean): List<List<Key>> = listOf(
        listOf(Key(":home", "⇤"), Key(":up", "▲"), Key(":end", "⇥"), Key(DEL, "⌫")),
        listOf(Key(":left", "◀"), Key(":select", "Select", on = selecting), Key(":right", "▶"), Key(":all", "All")),
        listOf(Key(":cut", "Cut"), Key(":down", "▼"), Key(":copy", "Copy"), Key(":paste", "Paste")),
        listOf(Key(":abc", "ABC", 2f), Key(SPACE, "space", 2f)),
    )

    /** Everything that is not a letter, one tap away. [on] lists the switched-on items. */
    fun menu(on: Set<String>, height: String, pill: String, hand: String): List<List<Key>> {
        fun k(id: String, label: String) = Key(id, label, on = id in on)
        return listOf(
            listOf(k(":emoji", "😊 Emoji"), k(":clip", "Clipboard"), k(":aiedit", "✦ AI edit"), k(":ai", "✦ AI menu")),
            listOf(k(":cursor", "Cursor pad"), k(":lang", "हिंदी"), k(":numrow", "Number row"), k(":glide", "Glide")),
            listOf(k(":correct", "Autocorrect"), k(":sound", "Sound"), k(":vibrate", "Vibrate"), k(":theme", "Theme")),
            listOf(k(":height", "Height $height"), k(":pill", "Pill $pill"), k(":hand", "Hand $hand"), k(":app", "Settings")),
            listOf(Key(":abc", "ABC", 2f), Key(":switch", "Other keyboard", 2f)),
        )
    }
}
