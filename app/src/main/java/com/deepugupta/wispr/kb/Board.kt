// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
package com.deepugupta.wispr.kb

import android.database.ContentObserver
import android.graphics.drawable.Drawable
import android.media.ThumbnailUtils
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import com.deepugupta.wispr.Asr
import com.deepugupta.wispr.Media
import com.deepugupta.wispr.ClipHistory
import com.deepugupta.wispr.Screenshots
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.ClipboardManager
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.SpannableString
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.deepugupta.wispr.BubbleView
import com.deepugupta.wispr.Crypto
import com.deepugupta.wispr.DeleteKey
import com.deepugupta.wispr.R
import com.deepugupta.wispr.Store
import com.deepugupta.wispr.press
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * The Advanced keyboard: a strip (menu, suggestions, mode, mic pill) over a full set of keys. Typing is
 * offline; voice, AI and clipboard stay with the Wispr service, reached through [Host].
 */
class Board(private val ime: InputMethodService, private val host: Host) : KeysView.Listener {
    interface Host {
        fun panel(tab: String)
        fun switchKeyboard()
        fun openApp()
        fun rebuild()
        fun markForDelete(n: Int?)
        fun search(kind: String, query: String): Boolean
        fun askPhotos()
        fun ask(text: String): Boolean
    }

    private val store = Store.get(ime.applicationContext)
    private val dp = ime.resources.displayMetrics.density
    private fun dp(v: Int) = (v * dp + 0.5f).toInt()

    private enum class Page { LETTERS, SYM, SYM2, NUMBERS, CURSOR, MENU, LANGS }

    private var page = Page.LETTERS
    private var pillOpen = false
    private var shift = 0 // 0 off, 1 next letter, 2 locked
    private var shiftAt = 0L
    private var more = false
    private var signsFor: Char? = null
    /** Not null while GIFs or stickers are being searched: the keys type here, not into the app. */
    private var query: StringBuilder? = null
    private var queryKind = "gifs"
    private lateinit var searchBox: LinearLayout
    private lateinit var searchText: TextView
    private lateinit var searchRows: LinearLayout
    private lateinit var emojiRow: LinearLayout
    private var selecting = false
    private var field = ""
    /** A password box: nothing is suggested, remembered or copied from it. */
    var secret = false
        private set
    private var incognito = false
    private var inputType = 0
    private var plain = false // no suggestions or autocorrect in this box
    private var typedShift = false
    /** The space after a picked suggestion was ours: punctuation takes its place, as in Gboard. */
    private var autoSpace = false
    /** What autocorrect replaced, so one Delete brings it back. */
    private var fixed: Pair<String, String>? = null
    private var glided: String? = null
    private var undoing = false // suggestions must not cover Undo/Redo between two taps

    private lateinit var keys: KeysView
    private lateinit var chips: List<TextView>
    private lateinit var chipRow: LinearLayout
    private lateinit var tools: LinearLayout
    private lateinit var menu: ImageView
    private lateinit var modeKey: TextView
    private lateinit var colors: KeysView.Colors

    lateinit var strip: FrameLayout private set
    lateinit var row: LinearLayout private set
    lateinit var status: TextView private set
    lateinit var retry: TextView private set
    lateinit var mic: BubbleView private set
    lateinit var view: LinearLayout private set

    private val ic: InputConnection? get() = ime.currentInputConnection
    private val dummy = View(ime)
    /** The same hold-to-repeat and swipe-to-cut, on the words typed into a search. */
    private val queryDelete = DeleteKey(
        one = { backspace() },
        before = { query?.toString().orEmpty() },
        cut = { n -> query?.let { it.setLength(maxOf(0, it.length - n)); showQuery() } },
        preview = { n -> marked = n ?: 0; showQuery() }
    )
    private val deleteKey = DeleteKey(
        one = ::backspace,
        before = { ic?.getTextBeforeCursor(2000, 0)?.toString().orEmpty() },
        cut = { n -> if (n > 0) ic?.deleteSurroundingText(n, 0); update() },
        preview = host::markForDelete
    )

    private val clearStatus = Runnable { status.text = "" }

    /** Builds the views; [dark] picks the palette. */
    fun build(dark: Boolean): View {
        fun c(hex: String) = Color.parseColor(hex)
        colors = Themes.colors(ime, store.str("kbTheme"), dark)

        fun text(size: Float) = TextView(ime).apply {
            gravity = Gravity.CENTER
            setTextColor(colors.ink)
            textSize = size
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        fun pill(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(16).toFloat() }

        fun icon(res: Int, name: String, tap: () -> Unit) = ImageView(ime).apply {
            setImageResource(res)
            setColorFilter(colors.ink)
            if (store.str("kbTheme") == Themes.PHOTO) imageAlpha = 190
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = name
            setOnClickListener { tap() }
        }
        menu = icon(R.drawable.kb_menu, "Keyboard menu") {
            // over suggestions this button brings the tools (undo, redo...) back
            if (chipRow.visibility == View.VISIBLE) suggest(emptyList()) else show(if (page == Page.MENU) Page.LETTERS else Page.MENU)
        }
        modeKey = text(12f).apply {
            compoundDrawablePadding = dp(3)
            setOnClickListener { nextMode() }
        }
        tools = LinearLayout(ime).apply {
            listOf(
                icon(R.drawable.kb_m_ai, "Ask AI") { startSearch("ai") },
                icon(R.drawable.kb_undo, "Undo") { history(false) },
                icon(R.drawable.kb_redo, "Redo") { history(true) },
                icon(R.drawable.kb_settings, "Settings") { host.openApp() },
                icon(R.drawable.kb_palette, "Theme") { host.panel("theme") },
            ).forEach { addView(it, LinearLayout.LayoutParams(0, -1, 1f)) }
        }
        chips = List(3) { i -> text(15f).apply { setOnClickListener { pick(i) } } }
        chipRow = LinearLayout(ime).apply { chips.forEach { addView(it, LinearLayout.LayoutParams(0, -1, 1f)) } }
        chipRow.visibility = View.GONE
        chipRow.showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        chipRow.dividerDrawable = GradientDrawable().apply { setColor(this@Board.colors.special); setSize(dp(1), 0) }
        chipRow.dividerPadding = dp(11)
        // just-copied text: one round pill in the middle, like Gboard's
        clipPill = text(14f).apply {
            visibility = View.GONE
            maxWidth = dp(190)
            background = pill(colors.key).apply { cornerRadius = dp(18).toFloat() }
            setPadding(dp(14), 0, dp(16), 0)
            compoundDrawablePadding = dp(8)
            setOnClickListener { if (shotOffer != null) sendShot() else paste() }
        }
        // the tools make way for suggestions, and both for a message
        val idle = FrameLayout(ime).apply {
            addView(tools, FrameLayout.LayoutParams(-1, -1))
            addView(chipRow, FrameLayout.LayoutParams(-1, -1))
            addView(clipPill, FrameLayout.LayoutParams(-2, dp(36), Gravity.CENTER))
        }
        status = text(12f).apply {
            maxLines = 2
            setTextColor(colors.hint)
            visibility = View.GONE
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    // a finished message gives the suggestions their place back; "…" means still working
                    removeCallbacks(clearStatus)
                    if (!s.isNullOrEmpty() && '…' !in s) postDelayed(clearStatus, 4000)
                    visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
                    idle.visibility = if (s.isNullOrEmpty()) View.VISIBLE else View.INVISIBLE
                }
            })
        }
        retry = text(13f).apply {
            this.text = "↻ Retry"
            setTextColor(colors.onAccent)
            typeface = Typeface.DEFAULT_BOLD
            background = pill(colors.accent)
            setPadding(dp(10), 0, dp(10), 0)
            visibility = View.GONE
        }
        val middle = LinearLayout(ime).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(FrameLayout(ime).apply {
                addView(idle, FrameLayout.LayoutParams(-1, -1))
                addView(status, FrameLayout.LayoutParams(-1, -1))
            }, LinearLayout.LayoutParams(0, -1, 1f))
            addView(retry, LinearLayout.LayoutParams(-2, dp(30)))
            addView(modeKey, LinearLayout.LayoutParams(-2, -1))
        }
        row = LinearLayout(ime).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(menu, LinearLayout.LayoutParams(dp(44), -1))
            addView(middle, LinearLayout.LayoutParams(0, -1, 1f))
        }
        mic = BubbleView(ime).apply {
            orbDp = 46f
            val room = ime.resources.displayMetrics.widthPixels / dp - 12
            pillDp = minOf(room, when (store.str("kbPill")) { "M" -> 176f; "L" -> 250f; else -> 132f })
            pillHeightDp = 40f
            // at rest the Wispr wave in Gboard's grey; the orange pill is Wispr listening
            restFill = colors.key
            restInk = colors.ink
            pillAccent = colors.accent
            pillOnAccent = colors.onAccent
            pillQuiet = colors.special
            pillCross = colors.ink
            waveTint = colors.accent
        }
        strip = FrameLayout(ime).apply {
            clipChildren = false
            addView(row, FrameLayout.LayoutParams(-1, -1).apply { rightMargin = dp(48) })
            addView(mic, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL))
        }
        keys = KeysView(ime, this).apply {
            colors = this@Board.colors
            borders = store.bool("kbBorders")
            photo = store.str("kbTheme") == Themes.PHOTO
            look(store.str("kbFont"), store.bool("kbBold"), store.str("kbSize").toIntOrNull() ?: 100)
            // Gboard's proportions: a row follows the screen's width, so keys keep their shape on every phone
            val m = ime.resources.displayMetrics
            val wide = minOf(m.widthPixels, m.heightPixels) / m.density
            val share = when (store.str("kbHeight")) { "XS" -> 0.10f; "S" -> 0.11f; "M-" -> 0.117f; "L" -> 0.133f; "L+", "Gboard" -> 0.14f; "XL" -> 0.145f; else -> 0.121f }
            rowHeight = (wide * share).coerceIn(32f, 68f)
        }
        view = LinearLayout(ime).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            setPadding(dp(1), dp(3), dp(1), dp(4))
            searchText = text(17f).apply { gravity = Gravity.CENTER_VERTICAL }
            searchRows = LinearLayout(ime).apply { orientation = LinearLayout.VERTICAL; background = pill(colors.key) }
            searchBox = LinearLayout(ime).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
                setPadding(dp(8), dp(4), dp(8), dp(4))
                addView(LinearLayout(ime).apply {
                    addView(text(22f).apply { this.text = "←"; contentDescription = "Close search"; setOnClickListener { endSearch() } }, LinearLayout.LayoutParams(dp(44), -1))
                    addView(searchText, LinearLayout.LayoutParams(0, -1, 1f))
                }, LinearLayout.LayoutParams(-1, dp(44)))
                addView(searchRows, LinearLayout.LayoutParams(-1, -2))
            }
            listOf("Happy birthday", "Good morning", "Thank you").forEach { word ->
                searchRows.addView(text(15f).apply {
                    this.text = "🔍  $word"
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(16), 0, dp(16), 0)
                    setOnClickListener { find(word) }
                }, LinearLayout.LayoutParams(-1, dp(40)))
            }
            addView(searchBox, LinearLayout.LayoutParams(-1, -2))
            emojiRow = LinearLayout(ime)
            addView(emojiRow, LinearLayout.LayoutParams(-1, dp(40)))
            fillEmojiRow()
            addView(strip, LinearLayout.LayoutParams(-1, dp(48)))
            val hand = store.str("kbHand")
            val side = if (hand == "Off") 0 else ime.resources.displayMetrics.widthPixels / 6
            addView(keys, LinearLayout.LayoutParams(-1, -2).apply {
                leftMargin = if (hand == "Right") side else 0
                rightMargin = if (hand == "Left") side else 0
            })
        }
        showMode()
        show(page)
        if (store.str("kbTheme") == Themes.PHOTO) { // Gboard lays a shade behind its top bar, edge to edge
            view.setPadding(0, 0, 0, dp(4))
            strip.setBackgroundColor(Themes.SHADE)
        }
        return view
    }

    /** The mic sits at the end of the strip; while recording its pill takes the middle. */
    fun recording(on: Boolean) {
        if (on != pillOpen) buzz()
        pillOpen = on
        (mic.layoutParams as FrameLayout.LayoutParams).gravity = (if (on) Gravity.CENTER_HORIZONTAL else Gravity.END) or Gravity.CENTER_VERTICAL
        mic.requestLayout()
    }

    /** Height of the strip and keys, without the search box above them. */
    val keysHeight get() = (if (emojiRow.visibility == View.VISIBLE) emojiRow.height else 0) + strip.height + keys.height + view.paddingTop + view.paddingBottom

    fun openMenu() = show(Page.MENU)

    private val recentEmoji get() = store.str("kbEmojiRecent").split(' ').filter { it.isNotEmpty() }

    /** An emoji typed from the emoji page moves to the front of the row. */
    fun used(text: String) {
        if (text.isEmpty() || text.length > 12 || text.codePointAt(0) < 0x2600) return
        store.put("kbEmojiRecent", (listOf(text) + recentEmoji).distinct().take(10).joinToString(" "))
        fillEmojiRow()
    }

    private fun fillEmojiRow() {
        emojiRow.visibility = if (store.bool("kbEmojiRow") && !secret) View.VISIBLE else View.GONE
        emojiRow.removeAllViews()
        (recentEmoji + "😂 😘 😀 ❤️ 😭 ❣️ 😄 💀 🫡 😉".split(' ')).distinct().take(10).forEach { e ->
            emojiRow.addView(TextView(ime).apply {
                text = e
                textSize = 22f
                gravity = Gravity.CENTER
                setOnClickListener { type(e) }
            }, LinearLayout.LayoutParams(0, -1, 1f))
        }
    }

    fun startSearch(kind: String) {
        queryKind = kind
        searchText.ellipsize = if (kind == "ai") TextUtils.TruncateAt.START else TextUtils.TruncateAt.END
        query = StringBuilder()
        searchBox.visibility = View.VISIBLE
        keys.searching = true
        showQuery()
        show(Page.LETTERS)
        suggest(emptyList())
    }

    val askingAi get() = query != null && queryKind == "ai"

    fun typedQuestion() = query?.toString()?.trim().orEmpty()

    fun endSearch() {
        query = null
        searchBox.visibility = View.GONE
        keys.searching = false
        show(page)
        update()
    }

    private fun showQuery() {
        val q = query ?: return
        cursorOn = true
        blink.run()
        searchRows.visibility = if (queryKind != "ai") View.VISIBLE else View.GONE // stays while typing: the keys never jump
        vowelsAfter(q.lastOrNull())
    }

    private var cursorOn = true
    private var marked = 0 // characters selected by swiping on delete
    private val blink = object : Runnable {
        override fun run() {
            searchText.removeCallbacks(this)
            val q = query ?: return
            // the hidden cursor keeps its width, so the words never shift
            val cursor = SpannableString("|").apply { if (!cursorOn) setSpan(ForegroundColorSpan(Color.TRANSPARENT), 0, 1, 0) }
            searchText.text = if (q.isEmpty()) TextUtils.concat(cursor, if (queryKind == "ai") "Ask AI anything" else "Search KLIPY") else TextUtils.concat(SpannableString(q).apply {
                setSpan(BackgroundColorSpan(0x664C8DFF), (length - marked).coerceAtLeast(0), length, 0)
            }, cursor)
            cursorOn = !cursorOn
            searchText.postDelayed(this, 500)
        }
    }

    private fun vowelsAfter(c: Char?) {
        val last = c?.takeIf { it in '\u0915'..'\u0939' || it in '\u0958'..'\u095F' || it == '़' }
        if (last != signsFor) { signsFor = last; if (page == Page.LETTERS && lang.code == "hi") show(page) }
    }

    private fun find(words: String) {
        if (queryKind == "ai") { if (host.ask(words)) endSearch() }
        else if (host.search(queryKind, words)) endSearch() // busy with dictation: keep the words
    }

    /** A tick when the keyboard or the pill opens, if Vibrate is on. */
    fun buzz() {
        if (store.bool("kbVibrate")) keys.post { keys.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP) }
    }

    /** Icon and short word for the current mode; no background. */
    fun showMode() {
        val mode = store.str("mode")
        val (icon, word) = when (mode) {
            "polish" -> R.drawable.kb_mode_polish to "Polish"
            "translate" -> R.drawable.kb_translate to "Translate"
            else -> R.drawable.kb_mode_write to "Write"
        }
        val drawn = ime.getDrawable(icon)!!.mutate().apply { setTint(colors.ink); setBounds(0, 0, dp(18), dp(18)) }
        modeKey.setCompoundDrawables(drawn, null, null, null)
        modeKey.text = word
        modeKey.contentDescription = "Mode: $mode"
    }

    private fun nextMode() {
        val all = listOf("write", "polish", "translate")
        setMode(all[(all.indexOf(store.str("mode")) + 1) % all.size])
    }

    private fun setMode(m: String) {
        store.put("mode", m)
        showMode()
    }

    /** A new text box: pick the layout and what is safe to do in it. */
    fun start(info: EditorInfo?, restarting: Boolean = false) {
        watchShots()
        val type = info?.inputType ?: 0
        val cls = type and InputType.TYPE_MASK_CLASS
        val variation = type and InputType.TYPE_MASK_VARIATION
        val password = cls == InputType.TYPE_CLASS_TEXT && variation in PASSWORDS ||
            cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        // an app restarting the same box must not throw the person back to the letters
        val same = restarting && type == inputType
        if (!same && query != null) { query = null; searchBox.visibility = View.GONE; keys.searching = false }
        inputType = type
        secret = password
        fillEmojiRow()
        incognito = (info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
        field = when {
            cls != InputType.TYPE_CLASS_TEXT -> ""
            variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> "email"
            variation == InputType.TYPE_TEXT_VARIATION_URI -> "url"
            else -> ""
        }
        plain = secret || field.isNotEmpty() || type and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0
        if (same) return update()
        shift = 0; selecting = false; fixed = null; glided = null; undoing = false
        show(if (numeric(cls)) Page.NUMBERS else Page.LETTERS)
        update()
    }

    private val used get() = store.str("kbLangs").split(',').let { on -> Layouts.languages.filter { it.code in on } }.ifEmpty { listOf(Layouts.english) }
    /** Passwords, mail and web addresses are always typed in English. */
    private val lang get() = if (secret || field.isNotEmpty()) Layouts.english
        else used.let { u -> u.firstOrNull { it.code == store.str("kbLang") } ?: u[0] }
    /** Suggestions, autocorrect and glide have English and Hinglish words only. */
    private val english get() = lang.code == "en"
    private val translit get() = !plain && lang.code == "hi_abc"
    private fun String.isLatin() = isNotEmpty() && all { it in 'a'..'z' || it in 'A'..'Z' }
    private val capitals get() = lang.shifted == null

    private var langPage = 0

    private fun numeric(type: Int) = (type and InputType.TYPE_MASK_CLASS).let {
        it == InputType.TYPE_CLASS_NUMBER || it == InputType.TYPE_CLASS_PHONE || it == InputType.TYPE_CLASS_DATETIME
    }

    private fun show(p: Page) {
        // a new page rises in softly; redrawing the same one (Shift, a menu switch) stays still
        if (p != page) {
            keys.animate().cancel()
            keys.alpha = 0.3f
            keys.translationY = 10f * ime.resources.displayMetrics.density
            keys.animate().alpha(1f).translationY(0f).setDuration(140).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
        page = p
        keys.glide = store.bool("kbGlide") && !secret && field.isEmpty() && (english || lang.code == "hi_abc") && query == null
        keys.slots = if (store.bool("kbNumRow") || secret) 5 else 4
        keys.rows = when (p) {
            Page.LETTERS -> if (lang.code == "hi") Layouts.varnamala(signsFor, more, store.bool("kbNumRow"), used.size > 1)
                else Layouts.letters(lang, shift > 0, store.bool("kbNumRow") || secret, used.size > 1 && !secret && field.isEmpty(), field)
            Page.SYM -> Layouts.symbols(1)
            Page.SYM2 -> Layouts.symbols(2)
            Page.NUMBERS -> Layouts.numbers(!numeric(inputType))
            Page.CURSOR -> Layouts.editPad(selecting)
            Page.LANGS -> Layouts.languageList(used.map { it.code }, langPage)
            Page.MENU -> Layouts.menu(
                listOf(":numrow" to "kbNumRow", ":glide" to "kbGlide", ":correct" to "kbCorrect", ":sound" to "kbSound", ":vibrate" to "kbVibrate", ":caps" to "kbCaps", ":suggest" to "kbSuggest", ":shots" to "kbShots".takeIf { Screenshots.allowed(ime) }.orEmpty(), ":emojirow" to "kbEmojiRow", ":asr" to "asr")
                    .filter { it.second.isNotEmpty() && store.bool(it.second) }.map { it.first }.toSet(),
                store.str("kbHeight").replace("Gboard", "L+"), store.str("kbPill"), store.str("kbHand"), Asr.available
            )
        }
        keys.numpad = p == Page.NUMBERS
        keys.shifted = shift > 0 && p == Page.LETTERS && capitals
        keys.caps = shift == 2
    }

    // ---------- keys ----------
    override fun down(key: Key) {
        if (store.bool("kbVibrate")) keys.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
        if (store.bool("kbSound")) (ime.getSystemService(Context.AUDIO_SERVICE) as AudioManager).playSoundEffect(
            when (key.id) {
                Layouts.DEL -> AudioManager.FX_KEYPRESS_DELETE
                Layouts.SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR
                Layouts.ENTER -> AudioManager.FX_KEYPRESS_RETURN
                else -> AudioManager.FX_KEYPRESS_STANDARD
            }, 0.6f
        )
    }

    override fun delete(action: Int, x: Float) {
        undoing = false
        val e = MotionEvent.obtain(0, SystemClock.uptimeMillis(), action, x, 0f, 0)
        // inside a search they work on the typed words, never on the app's text
        (if (query != null) queryDelete else deleteKey).onTouch(dummy, e)
        e.recycle()
    }

    override fun spaceHeld() = host.switchKeyboard()

    override fun cursor(steps: Int) {
        if (query != null) return
        repeat(minOf(20, kotlin.math.abs(steps))) { arrow(if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT) }
    }

    private fun arrow(code: Int) = press(code, if (selecting) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0)

    /** Ctrl+Z / Ctrl+Shift+Z: the app's own history, so typed, pasted and dictated text all come back. */
    private fun history(redo: Boolean) {
        fixed = null; glided = null
        undoing = true
        suggest(emptyList())
        val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        press(KeyEvent.KEYCODE_Z, if (redo) ctrl or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else ctrl)
    }

    private fun press(code: Int, meta: Int) {
        val now = SystemClock.uptimeMillis()
        ic?.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta))
        ic?.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, meta))
    }

    override fun tap(key: Key) {
        status.text = ""
        retry.visibility = View.GONE
        val id = key.id
        if (id != ":undo" && id != ":redo") undoing = false
        if (query != null && key.action && id !in SEARCH_KEYS) endSearch()
        if (!key.action) return type(if (shift > 0 && page == Page.LETTERS && id.length == 1) id[0].uppercaseChar().toString() else id)
        fun flip(k: String) { store.put(k, !store.bool(k)); show(page) }
        fun cycle(k: String, all: List<String>) { store.put(k, all[(all.indexOf(store.str(k)) + 1) % all.size]); host.rebuild() }
        when (id) {
            Layouts.SHIFT -> {
                val now = SystemClock.uptimeMillis()
                shift = when { shift == 1 && now - shiftAt < 400 -> 2; shift > 0 -> 0; else -> 1 }
                shiftAt = now
                show(page)
            }
            Layouts.SPACE -> type(" ")
            Layouts.ENTER -> enter()
            ":sym" -> show(Page.SYM)
            ":sym2" -> show(Page.SYM2)
            ":num" -> show(Page.NUMBERS)
            ":more" -> { more = !more; show(page) }
            ":abc" -> { selecting = false; show(Page.LETTERS) }
            ":lang" -> { val u = used; store.put("kbLang", u[(u.indexOf(lang) + 1) % u.size].code); shift = 0; show(Page.LETTERS); update() }
            ":langs" -> show(Page.LANGS)
            ":cursor" -> show(Page.CURSOR)
            ":emoji" -> { show(Page.LETTERS); host.panel("emoji") }
            ":clip" -> { show(Page.LETTERS); host.panel("clip") }
            ":aiedit" -> { show(Page.LETTERS); host.panel("edit") }
            ":ai" -> { show(Page.LETTERS); host.panel("home") }
            ":app" -> host.openApp()
            ":switch" -> host.switchKeyboard()
            ":theme" -> { show(Page.LETTERS); host.panel("theme") }
            ":numrow" -> flip("kbNumRow")
            ":langprev" -> { langPage--; show(page) }
            ":langnext" -> { langPage++; show(page) }
            ":glide" -> flip("kbGlide")
            ":correct" -> flip("kbCorrect")
            ":sound" -> flip("kbSound")
            ":vibrate" -> flip("kbVibrate")
            ":caps" -> flip("kbCaps")
            ":suggest" -> flip("kbSuggest")
            ":asr" -> { flip("asr"); if (store.bool("asr")) Asr.warm(ime) }
            ":emojirow" -> { flip("kbEmojiRow"); fillEmojiRow() }
            ":shots" -> if (Screenshots.allowed(ime)) flip("kbShots") else host.askPhotos()
            ":height" -> cycle("kbHeight", listOf("XS", "S", "M-", "M", "L", "L+", "XL"))
            ":pill" -> cycle("kbPill", listOf("S", "M", "L"))
            ":hand" -> cycle("kbHand", listOf("Off", "Left", "Right"))
            ":undo" -> history(false)
            ":redo" -> history(true)
            ":left" -> arrow(KeyEvent.KEYCODE_DPAD_LEFT)
            ":right" -> arrow(KeyEvent.KEYCODE_DPAD_RIGHT)
            ":up" -> arrow(KeyEvent.KEYCODE_DPAD_UP)
            ":down" -> arrow(KeyEvent.KEYCODE_DPAD_DOWN)
            ":home" -> arrow(KeyEvent.KEYCODE_MOVE_HOME)
            ":end" -> arrow(KeyEvent.KEYCODE_MOVE_END)
            ":select" -> { selecting = !selecting; show(page) }
            ":all" -> ic?.performContextMenuAction(android.R.id.selectAll)
            ":cut" -> { ic?.performContextMenuAction(android.R.id.cut); selecting = false; show(page) }
            ":copy" -> ic?.performContextMenuAction(android.R.id.copy)
            ":paste" -> ic?.performContextMenuAction(android.R.id.paste)
            else -> if (id.startsWith(":use_")) {
                val code = id.removePrefix(":use_")
                val on = used.map { it.code }
                val next = if (code in on) on - code else on + code
                if (next.isNotEmpty()) store.put("kbLangs", next.joinToString(",")) // one language always stays
                show(page)
            }
        }
    }

    private fun enter() {
        query?.let { return find(it.toString().trim()) }
        if (translit) wordBefore().takeIf { it.isNotEmpty() && it.isLatin() }?.let { word ->
            ic?.deleteSurroundingText(word.length, 0)
            ic?.commitText(Translit.hindi(word), 1)
        }
        val options = ime.currentInputEditorInfo?.imeOptions ?: 0
        val action = options and EditorInfo.IME_MASK_ACTION
        if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED && options and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0)
            ic?.performEditorAction(action)
        else ime.sendKeyChar('\n')
        fixed = null; glided = null
    }

    private fun wordBefore(): String {
        val t = ic?.getTextBeforeCursor(48, 0)?.toString().orEmpty()
        return t.takeLastWhile { it.isLetter() || it == '\'' || Character.getType(it).toByte() == Character.NON_SPACING_MARK || Character.getType(it).toByte() == Character.COMBINING_SPACING_MARK }
    }

    private fun type(s: String) {
        query?.let { q ->
            if (queryKind == "ai" && s.length == 1 && s[0] in " .,?!" && english && store.bool("kbCorrect")) {
                val word = q.takeLastWhile { it.isLetter() || it == '\'' }.toString()
                word.takeIf { it.isNotEmpty() }?.let { dict?.autocorrect(it) }?.let { q.setLength(q.length - word.length); q.append(it) }
            }
            if (q.length < if (queryKind == "ai") 1000 else 40) q.append(s)
            if (shift == 1) { shift = 0; show(page) }
            return showQuery()
        }
        val c = ic ?: return
        // a word typed right after a glided one is a new word
        if (glided != null && s.length == 1 && s[0].isLetter() && c.getTextBeforeCursor(1, 0)?.lastOrNull()?.isLetter() == true) c.commitText(" ", 1)
        glided = null
        fixed = null
        val ours = autoSpace
        autoSpace = false
        val separator = s.length == 1 && s[0] in " .,?!;:।\n"
        c.beginBatchEdit()
        if (ours && s.length == 1 && s[0] in ".,?!;:।" && c.getTextBeforeCursor(1, 0)?.toString() == " ") c.deleteSurroundingText(1, 0)
        if (separator && translit) {
            val word = wordBefore()
            if (word.isLatin()) {
                val deva = Translit.hindi(word)
                c.deleteSurroundingText(word.length, 0)
                c.commitText(deva, 1)
                fixed = word + s to deva + s // one Delete brings the English letters back
            }
        }
        if (separator && !plain && english && store.bool("kbCorrect")) {
            val word = wordBefore()
            val better = word.takeIf { it.isNotEmpty() }?.let { dict?.autocorrect(it) }
            if (better != null && better != word) {
                c.deleteSurroundingText(word.length, 0)
                c.commitText(better, 1)
                fixed = word + s to better + s
            }
        }
        val before = if (s == " " && !secret) c.getTextBeforeCursor(2, 0)?.toString().orEmpty() else ""
        // two spaces make a full stop, as people expect
        if (before.length == 2 && before[1] == ' ' && before[0].isLetterOrDigit()) {
            c.deleteSurroundingText(1, 0)
            c.commitText(". ", 1)
        } else c.commitText(s, 1)
        c.endBatchEdit()
        if (s == " ") remember()
        if (shift == 1 && s.length == 1 && s[0].isLetter()) { shift = 0; show(page) }
        if (shift == 1 && !capitals) { shift = 0; show(page) }
        if (s == " " && (page == Page.SYM || page == Page.SYM2)) show(Page.LETTERS)
        update()
    }

    fun backspace() {
        query?.let { q ->
            if (q.isNotEmpty()) q.setLength(q.offsetByCodePoints(q.length, -1))
            return showQuery()
        }
        val c = ic ?: return
        val undo = fixed
        val glide = glided
        autoSpace = false
        fixed = null; glided = null
        when {
            undo != null && c.getTextBeforeCursor(undo.second.length, 0)?.toString() == undo.second -> {
                c.deleteSurroundingText(undo.second.length, 0)
                c.commitText(undo.first, 1)
                if (!translit) keep(undo.first.dropLast(1)) // they meant it: never correct this word again
            }
            glide != null && c.getTextBeforeCursor(glide.length, 0)?.toString() == glide -> c.deleteSurroundingText(glide.length, 0)
            else -> ime.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
        update()
    }

    override fun glide(trace: List<Pair<Float, Float>>, keys: Map<Char, Pair<Float, Float>>, keyWidth: Float): Boolean {
        val c = ic ?: return false
        val found = dict?.glide(trace, keys, keyWidth, 4).orEmpty()
        if (found.isEmpty()) return false
        undoing = false
        val before = c.getTextBeforeCursor(1, 0)?.toString().orEmpty()
        val space = if (before.isEmpty() || before[0].isWhitespace() || before[0] in "([{\"'") "" else " "
        val word = found[0].let { if (shift == 2) it.uppercase() else if (shift == 1) it.replaceFirstChar(Char::uppercase) else it }
        status.text = ""
        val written = if (translit) Translit.hindi(word) else word
        c.commitText(space + written, 1)
        glided = space + written
        fixed = null
        if (shift == 1) { shift = 0; show(page) }
        suggest(found.drop(1).take(3))
        return true
    }

    // ---------- suggestions ----------
    private var offered: List<String> = emptyList()

    private fun suggest(list: List<String>, keepTyped: String = "") {
        clipOffer = null
        shotOffer = null
        clipPill.visibility = View.GONE
        offered = if (keepTyped.isEmpty()) list.take(3) else listOf(keepTyped) + list.take(2)
        // best word in the middle, where the thumb is
        chips.forEachIndexed { i, chip ->
            val w = offered.getOrNull(ORDER[i])
            chip.text = if (w != null && w == keepTyped) "“$w”" else w.orEmpty()
            chip.typeface = if (i == 1) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        typedShift = keepTyped.isNotEmpty()
        tools.visibility = if (offered.isEmpty()) View.VISIBLE else View.GONE
        chipRow.visibility = if (offered.isEmpty()) View.GONE else View.VISIBLE
        menu.setImageResource(if (offered.isEmpty()) R.drawable.kb_menu else R.drawable.kb_back)
        menu.contentDescription = if (offered.isEmpty()) "Keyboard menu" else "Show tools"
    }

    private var clipOffer: String? = null
    private lateinit var clipPill: TextView

    private fun clipTime() = ime.getSystemService(ClipboardManager::class.java)?.primaryClipDescription?.timestamp ?: 0

    /** What was copied in the last two minutes, offered once for pasting, like Gboard. */
    private fun offerClip() {
        if (secret) return
        if (offerShot()) return
        val cm = ime.getSystemService(ClipboardManager::class.java) ?: return
        val about = cm.primaryClipDescription ?: return
        if (about.timestamp == clipUsed || System.currentTimeMillis() - about.timestamp > 120_000) return
        if (about.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
        val text = cm.primaryClip?.getItemAt(0)?.text?.toString()?.takeIf { it.isNotBlank() } ?: return
        suggest(listOf(text))
        clipOffer = text
        val icon = ime.getDrawable(R.drawable.kb_clipboard)!!.mutate().apply { setTint(colors.ink) }
        showPill(icon, 18, text.trim().replace('\n', ' '))
    }

    private fun showPill(icon: Drawable, size: Int, label: String) {
        icon.setBounds(0, 0, dp(size), dp(size))
        clipPill.setCompoundDrawables(icon, null, null, null)
        clipPill.text = label
        clipPill.visibility = View.VISIBLE
        tools.visibility = View.GONE
        chipRow.visibility = View.GONE
    }

    private var shotOffer: Screenshots.Shot? = null
    private var shotUsed = -1L
    private var shotSaved = -1L
    private var watching = false
    private val shotWatch = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(self: Boolean) { if (query == null) update() }
    }

    private fun offerShot(): Boolean {
        if (!store.bool("kbShots")) return false
        val shot = Screenshots.latest(ime)?.takeIf { it.id != shotUsed && it.time > clipTime() } ?: return false
        val thumb = Screenshots.thumbnail(ime, shot) ?: return false
        // a screenshot goes into the Clipboard page too, as in Gboard
        if (shot.id != shotSaved && store.bool("keepHist")) Thread { runCatching { ClipHistory.addImage(ime, shot.uri, shot.time) } }.start()
        shotSaved = shot.id
        suggest(emptyList())
        shotOffer = shot
        val round = RoundedBitmapDrawableFactory.create(ime.resources, ThumbnailUtils.extractThumbnail(thumb, dp(28), dp(28))).apply { isCircular = true }
        showPill(round, 28, "Screenshot")
        return true
    }

    private fun sendShot() {
        val shot = shotOffer ?: return
        shotUsed = shot.id
        suggest(emptyList())
        val file = Screenshots.copy(ime, shot)
        if (file == null || !Media.insert(ime, file)) status.text = "This box does not take pictures"
    }

    /** Typing drops whatever is offered, as in Gboard. */
    private fun dropOffer() {
        if (clipOffer != null) clipUsed = clipTime()
        shotOffer?.let { shotUsed = it.id }
    }

    /** A screenshot taken while the keyboard is up shows at once. */
    private fun watchShots() {
        if (watching || !Screenshots.allowed(ime)) return
        watching = true
        ime.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, shotWatch)
    }

    fun close() = ime.contentResolver.unregisterContentObserver(shotWatch)

    private fun paste() {
        val text = clipOffer ?: return
        clipUsed = clipTime()
        ic?.commitText(text, 1)
        suggest(emptyList())
    }

    private fun pick(i: Int) {
        val word = offered.getOrNull(ORDER[i]) ?: return
        val c = ic ?: return
        val glide = glided
        if (glide != null && c.getTextBeforeCursor(glide.length, 0)?.toString() == glide) {
            val new = glide.takeWhile { it == ' ' } + word
            c.deleteSurroundingText(glide.length, 0)
            c.commitText(new, 1)
            glided = new
            return
        }
        if (typedShift && ORDER[i] == 0 && dict?.knows(word) == false) keep(word)
        c.deleteSurroundingText(wordBefore().length, 0)
        c.commitText("$word ", 1)
        autoSpace = true
        fixed = null
        remember()
        update()
    }

    /** Shift for a new sentence, and words for what is being typed. */
    fun update() {
        if (!::keys.isInitialized || query != null) return
        val info = ime.currentInputEditorInfo
        if (shift != 2 && page == Page.LETTERS && capitals) {
            // sentences start with a capital even where the app forgot to ask; never in passwords, mail or web addresses
            val type = info?.inputType ?: 0
            val asks = if (type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT) type or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES else type
            val want = if (store.bool("kbCaps") && !secret && field.isEmpty() && (ic?.getCursorCapsMode(asks) ?: 0) != 0) 1 else 0
            if (want != shift && SystemClock.uptimeMillis() - shiftAt > 600) { shift = want; keys.shifted = want > 0 }
        }
        if (undoing) return suggest(emptyList())
        glided?.let {
            if (ic?.getTextBeforeCursor(it.length, 0)?.toString() == it) return
            glided = null // the cursor moved away: those chips belong to another word
        }
        if (page == Page.LETTERS && lang.code == "hi") {
            vowelsAfter(ic?.getTextBeforeCursor(1, 0)?.lastOrNull())
        }
        if (translit) {
            val word = wordBefore()
            if (word.isEmpty()) { suggest(emptyList()); return offerClip() }
            dropOffer()
            return if (word.isLatin()) suggest(listOf(Translit.hindi(word)), word) else suggest(emptyList())
        }
        val word = if (plain || !english) "" else wordBefore()
        if (word.isEmpty()) {
            suggest(nextWords())
            return if (offered.isEmpty()) offerClip() else Unit
        }
        if (!store.bool("kbSuggest")) return suggest(emptyList())
        val words = dict ?: return suggest(emptyList()) // still loading: never block a keypress
        dropOffer()
        // a word the person kept is never auto-changed again, but the likely right one stays on offer
        val fix = words.correct(word, evenMine = true)
        val list = (listOfNotNull(fix) + words.complete(word, 4)).filter { it != word }.distinct()
        suggest(list, if (words.knows(word) && fix == null) "" else word)
    }

    // ---------- words ----------
    private val learned get() = File(ime.filesDir, "words.enc")

    private fun keep(word: String) {
        if (secret || incognito || word.isEmpty()) return
        (dict ?: return).learn(word)
        disk.execute { runCatching {
            val old = if (learned.exists()) String(Crypto.decrypt(learned.readBytes())) else ""
            learned.writeBytes(Crypto.encrypt((old + word + "\n").toByteArray()))
        } }
    }

    private val pairs get() = File(ime.filesDir, "pairs.enc")

    /** The last two words of the running sentence, when a space has just closed the second. */
    private fun remember() {
        if (secret || incognito || plain) return
        val m = PAIR.find(ic?.getTextBeforeCursor(64, 0) ?: return) ?: return
        val (before, word) = m.destructured
        (dict ?: return).follow(before, word)
        disk.execute { runCatching {
            val old = if (pairs.exists()) String(Crypto.decrypt(pairs.readBytes())).lines().filter { it.isNotBlank() } else emptyList()
            pairs.writeBytes(Crypto.encrypt((old + "$before $word").takeLast(3000).joinToString("\n").toByteArray()))
        } }
    }

    /** After a space: the words that usually come next. */
    private fun nextWords(): List<String> {
        if (plain || secret || !english || !store.bool("kbSuggest")) return emptyList()
        val before = LAST.find(ic?.getTextBeforeCursor(64, 0) ?: return emptyList())?.groupValues?.get(1) ?: return emptyList()
        return dict?.after(before).orEmpty()
    }

    private fun load() = synchronized(LOCK) {
        dict ?: Dict().also { d ->
            fun lines(name: String) = ime.assets.open("dict/$name").bufferedReader().readLines().asSequence()
            d.load(lines("en.txt") + lines("hinglish.txt"))
            runCatching { String(Crypto.decrypt(learned.readBytes())).lines().filter { it.isNotBlank() }.forEach(d::learn) }
            runCatching { String(Crypto.decrypt(pairs.readBytes())).lines().forEach { l -> l.split(' ').takeIf { it.size == 2 }?.let { d.follow(it[0], it[1]) } } }
            dict = d
        }
    }

    /** Read the words off the main thread, before the first key. */
    fun warm() { if (dict == null) Thread { runCatching { load() } }.start() }

    private companion object {
        val ORDER = intArrayOf(1, 0, 2)
        val PAIR = Regex("([\\p{L}\\p{M}']+) ([\\p{L}\\p{M}']+) $")
        val LAST = Regex("([\\p{L}\\p{M}']+) $")
        val SEARCH_KEYS = setOf(Layouts.SHIFT, Layouts.SPACE, Layouts.ENTER, ":sym", ":sym2", ":num", ":abc", ":lang", ":more")
        val PASSWORDS = setOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
        val LOCK = Any()
        /** One thread, so saved words are written in order and never while a key waits. */
        val disk: ExecutorService = Executors.newSingleThreadExecutor()
        @Volatile var dict: Dict? = null
        var clipUsed = 0L // outlives the view, which is rebuilt on every opening
    }
}
