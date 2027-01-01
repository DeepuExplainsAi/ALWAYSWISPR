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

/**
 * A keyboard language. [rows] are its letter rows, the last one sits between Shift and delete; [shifted] is the second layer of scripts without capitals
 * (keys separated by spaces), null where Shift just makes capitals.
 */
class Lang(
    val code: String, val name: String, val rows: List<String>, val shifted: List<String>? = null, val comma: String = ",", val period: String = ".",
    val accents: Map<Char, String> = emptyMap(),
)

object Layouts {
    const val SHIFT = ":shift"
    const val DEL = ":del"
    const val SPACE = ":space"
    const val ENTER = ":enter"
    /** Holding a key with this opens emoji. */
    const val EMOJI = ":emoji"

    private val ALTS = mapOf(
        'q' to "1", 'w' to "2", 'e' to "3éèêë", 'r' to "4", 't' to "5", 'y' to "6", 'u' to "7úùûü", 'i' to "8íìîï",
        'o' to "9óòôöõ", 'p' to "0", 'a' to "@áàâäã", 's' to "#ß", 'd' to "₹", 'f' to "_", 'g' to "&", 'h' to "-",
        'j' to "+", 'k' to "(", 'l' to ")", 'z' to "*", 'x' to "\"", 'c' to "'ç", 'v' to ":", 'b' to ";", 'n' to "!ñ", 'm' to "?", 'е' to "ё",
    )

    private fun chars(s: String, accents: Map<Char, String> = emptyMap()) =
        s.map { Key(it.toString(), alt = (ALTS[it].orEmpty() + accents[it].orEmpty()).toList().distinct().joinToString("")) }
    private fun spaced(s: String, accents: Map<Char, String> = emptyMap()) = s.split(' ').map {
        if (it.length == 1) chars(it, accents)[0] else Key(it)
    }

    private fun bottom(mode: String, modeLabel: String, comma: String, period: String, space: String, globe: Boolean) = listOfNotNull(
        Key(mode, modeLabel, 1.5f), Key(comma, alt = if (comma == ",") EMOJI else ""),
        Key(":lang", "🌐").takeIf { globe }, Key(SPACE, space, if (globe) 4f else 5f),
        Key(period, alt = ".,?!'\"-:;@"), Key(ENTER, "⏎", 1.5f),
    )

    /** The symbol pages get the 1234 key next to the space bar, which gives up the room. */
    private fun withPad(row: List<Key>) = row.flatMap {
        if (it.id == SPACE) listOf(Key(":num", "1234"), Key(SPACE, it.label, it.w - 1f)) else listOf(it)
    }

    private val QWERTY = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")

    /** Devanagari in InScript order, plain and shifted. */
    private val HINDI = listOf("ौ ै ा ी ू ब ह ग द ज ड", "ो े ् ि ु प र क त च ट", "ं म न व ल स य श ष")
    private val HINDI_SHIFT = listOf("औ ऐ आ ई ऊ भ ङ घ ध झ ढ", "ओ ए अ इ उ फ ऱ ख थ छ ठ", "ँ ण ऩ ऴ ळ ऋ ञ ृ ः")

    /** InScript is the same for the other Indian scripts: Unicode lays their blocks out like Devanagari's. */
    private fun indic(code: String, name: String, block: Int, period: String = ".", more: String = ""): Lang {
        fun move(rows: List<String>) = rows.map { row ->
            row.split(' ').map { (it[0] + (block - 0x0900)) }.filter { Character.isDefined(it) }.joinToString(" ")
        }
        val shifted = move(HINDI_SHIFT).toMutableList()
        if (more.isNotEmpty()) shifted[2] = shifted[2] + " " + more
        return Lang(code, name, move(HINDI), shifted, period = period)
    }

    /** The whole alphabet in order, five rows, as on Gboard's हिन्दी keyboard. */
    private val VARNAMALA get() = listOf("अ आ इ ई उ ऊ ए ऐ ओ औ", "क ख ग घ च छ ज झ ़ ं", "ट ठ ड ढ ण त थ द ध न", "प फ ब भ म य र ल व श", "ष स ह ज्ञ क्ष श्र ऋ ्")
    private const val SIGNS = "ािीुूेैोौ"

    /** [after] is the letter before the cursor: behind a consonant the vowel row shows its signs, का कि की. */
    fun varnamala(after: Char?, more: Boolean, numberRow: Boolean, globe: Boolean): List<List<Key>> {
        val consonant = after != null && (after in 'क'..'ह' || after in '\u0958'..'\u095F' || after == '़')
        val vowels = if (!consonant) spaced(VARNAMALA[0])
            else listOf(Key("ृ", "${after}ृ".trimStart('़'))) + SIGNS.map { Key(it.toString(), "${after}$it".trimStart('़')) }
        val rows = if (more) listOf(spaced("१ २ ३ ४ ५ ६ ७ ८ ९ ०"), spaced("ँ ः ॅ ॉ ऑ ृ ङ ञ ड़ ढ़"))
            else listOf(vowels) + VARNAMALA.subList(1, 4).map({ spaced(it) })
        val last = if (more) spaced("ऍ ऎ ऒ ळ ऱ ॐ ॥ ₹") else spaced(VARNAMALA[4])
        return listOfNotNull(chars("1234567890").takeIf { numberRow && !more }) + rows +
            listOf(listOf(Key(":more", if (more) "2/2" else "1/2")) + last + Key(DEL, "⌫")) +
            listOf(listOfNotNull(
                Key(":sym", "?१२३", 1.5f), Key(",", alt = EMOJI), Key(":lang", "🌐").takeIf { globe },
                Key(SPACE, "हिन्दी", if (globe) 3f else 4f), Key(":cursor", "◂▸"), Key("।", alt = ".,?!'\"-:;@"), Key(ENTER, "⏎", 1.5f),
            ))
    }

    /** A language typed on another one's keys. */
    internal fun same(of: String, code: String, name: String): Lang =
        builtIn.first { it.code == of }.let { Lang(code, name, it.rows, it.shifted, it.comma, it.period) }

    private val builtIn = listOf(
        Lang("en", "English", QWERTY),
        Lang("hi_abc", "abc → हिन्दी", QWERTY, period = "।"),
        Lang("hi", "हिन्दी", VARNAMALA, period = "।"),
        Lang("mr", "मराठी", HINDI, HINDI_SHIFT),
        indic("bn", "বাংলা", 0x0980, "।", more = "ৎ ড় ঢ় য়"),
        indic("pa", "ਪੰਜਾਬੀ", 0x0A00, "।", more = "ੰ ੱ ੜ"),
        indic("gu", "ગુજરાતી", 0x0A80),
        indic("or", "ଓଡ଼ିଆ", 0x0B00, "।", more = "ୱ ଡ଼ ୟ"),
        indic("ta", "தமிழ்", 0x0B80, more = "எ ஒ ெ ொ"),
        indic("te", "తెలుగు", 0x0C00, more = "ఎ ఒ ె ొ"),
        indic("kn", "ಕನ್ನಡ", 0x0C80, more = "ಎ ಒ ೆ ೊ"),
        indic("ml", "മലയാളം", 0x0D00, more = "എ ഒ െ ൊ ൺ ൻ ർ ൽ ൾ"),
        Lang("ur", "اردو", listOf("قوعرتےءیہپ", "اسدفگحجکل", "زشچطبنم"), listOf("ْ ّ ٰ ڑ ٹ َ ئ ِ ۃ ُ", "آ ص ڈ ث غ ھ ض خ ں", "ذ ژ ؤ ظ ً ٔ ۓ"), "،", "۔"),
        Lang("ar", "العربية", listOf("ضصثقفغعهخحج", "شسيبلاتنمكط", "ذدزرةوىؤئء"), listOf("َ ً ُ ٌ ِ ٍ ّ ْ إ أ آ", "ظ ـ ٱ لا لأ لإ لآ ٰ ٓ ٔ ٕ", "؛ ؟ « » ٪ ٫ ٬ ۔ ، ."), "،"),
        Lang("es", "Español", listOf("qwertyuiop", "asdfghjklñ", "zxcvbnm")),
        Lang("fr", "Français", listOf("azertyuiop", "qsdfghjklm", "wxcvbn")),
        Lang("de", "Deutsch", listOf("qwertzuiop", "asdfghjkl", "yxcvbnm")),
        Lang("pt", "Português", QWERTY),
        Lang("ru", "Русский", listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю")),
    )
    val languages = builtIn + MoreLangs.list()
    val english = languages[0]

    /** [field]: "email" and "url" swap the comma for what those boxes need. */
    fun letters(lang: Lang, shift: Boolean, numberRow: Boolean, globe: Boolean, field: String = ""): List<List<Key>> {
        val rows = if (shift && lang.shifted != null) lang.shifted.map { spaced(it) } else lang.rows.map { if (' ' in it) spaced(it, lang.accents) else chars(it, lang.accents) }
        val comma = when (field) { "email" -> "@"; "url" -> "/"; else -> lang.comma }
        return listOfNotNull(
            chars("1234567890").takeIf { numberRow },
            *rows.dropLast(1).toTypedArray(),
            listOf(Key(SHIFT, "⇧", 1.5f)) + rows.last() + Key(DEL, "⌫", 1.5f),
            bottom(":sym", "?123", comma, lang.period, lang.name, globe),
        )
    }

    /** The on/off list, like Gboard's: only what is switched on is in the 🌐 key's round. */
    fun languageList(on: List<String>, page: Int = 0): List<List<Key>> {
        val pages = languages.map { Key(":use_" + it.code, it.name, on = it.code in on) }.chunked(3).chunked(4)
        val at = page.mod(pages.size)
        return pages[at] + listOf(listOf(Key(":langprev", "‹"), Key(":abc", "Done ${at + 1}/${pages.size}", 2f), Key(":langnext", "›")))
    }

    fun symbols(page: Int): List<List<Key>> = if (page == 1) listOf(
        spaced("1 2 3 4 5 6 7 8 9 0"),
        spaced("@ # ₹ _ & - + ( ) /"),
        listOf(Key(":sym2", "=\\<", 1.5f)) + spaced("* \" ' : ; ! ?") + Key(DEL, "⌫", 1.5f),
        withPad(bottom(":abc", "ABC", ",", ".", "space", false)),
    ) else listOf(
        spaced("~ ` | • √ π ÷ × ¶ ∆"),
        spaced("£ ¢ € ¥ ^ ° = { } \\"),
        listOf(Key(":sym", "?123", 1.5f)) + spaced("% © ® ™ ✓ [ ]") + Key(DEL, "⌫", 1.5f),
        withPad(bottom(":abc", "ABC", "<", ">", "space", false)),
    )

    /** Four even columns. [abc] only when the pad was opened from the symbols, not by a number box. */
    fun numbers(abc: Boolean): List<List<Key>> {
        fun row(digits: String, side: Key) = digits.map { Key(it.toString()) } + side
        return listOf(
            row("123", Key("-", "−", alt = "-+*/=()%#")),
            row("456", Key(SPACE, "␣")),
            row("789", Key(DEL, "⌫")),
            listOf(if (abc) Key(":abc", "ABC") else Key(",", alt = ",+*#"), Key("0", alt = "0+"), Key("."), Key(ENTER, "⏎")),
        )
    }

    fun editPad(selecting: Boolean): List<List<Key>> = listOf(
        listOf(Key(":home", "⇤"), Key(":up", "▲"), Key(":end", "⇥"), Key(DEL, "⌫")),
        listOf(Key(":left", "◀"), Key(":select", "Select", on = selecting), Key(":right", "▶"), Key(":all", "All")),
        listOf(Key(":cut", "Cut"), Key(":down", "▼"), Key(":copy", "Copy"), Key(":paste", "Paste")),
        listOf(Key(":abc", "ABC"), Key(":undo", "Undo"), Key(":redo", "Redo"), Key(SPACE, "space")),
    )

    /** Everything that is not a letter, one tap away. [on] lists the switched-on items. */
    fun menu(on: Set<String>, height: String, pill: String, hand: String, asr: Boolean): List<List<Key>> {
        fun k(id: String, label: String) = Key(id, label, on = id in on)
        return listOf(
            listOf(k(":emoji", "Emoji"), k(":clip", "Clipboard"), k(":aiedit", "AI edit"), k(":ai", "AI menu")),
            listOf(k(":cursor", "Cursor pad"), k(":langs", "Languages"), k(":numrow", "Number row"), k(":glide", "Glide")),
            listOf(k(":correct", "Autocorrect"), k(":sound", "Sound"), k(":vibrate", "Vibrate"), k(":theme", "Theme")),
            listOf(k(":height", "Height $height"), k(":pill", "Pill $pill"), k(":hand", "Hand $hand"), k(":app", "Settings")),
            listOf(k(":caps", "Auto caps"), k(":suggest", "Suggestions"), k(":shots", "Copy screenshot"), k(":emojirow", "Emoji row")).let { row ->
                // a fifth entry narrows its row instead of the whole menu
                if (asr) (row + k(":asr", "ASR")).map { Key(it.id, it.label, 0.8f, on = it.on) } else row
            },
            listOf(Key(":abc", "ABC"), Key(":switch", "Other keyboard")),
        )
    }
}
