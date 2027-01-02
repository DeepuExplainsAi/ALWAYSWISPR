/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.widget.ImageView
import android.widget.ImageButton
import com.deepugupta.wispr.kb.Board
import com.deepugupta.wispr.kb.Themes
import android.view.inputmethod.ExtractedTextRequest
import android.graphics.Typeface
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Wispr Voice Keyboard (IME) for Android — zero Accessibility required.
 *  - Tap the glowing orange Orb: compact luminous orange silk-ribbon mesh waveform -> transcribes, cleans & types directly.
 *  - Hold the Orb (or tap "✦ Menu"): opens the full Mini Window (Modes, Hindi/Hinglish, Edit text, AI models, AI chat)
 *    right inside the keyboard with direct text insertion via InputConnection.
 */
class WisprImeService : InputMethodService() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private lateinit var recorder: Recorder
    private var recording = false
    private var busy = false
    private var busySince = 0L
    /** Bumped for every dictation sent and when the user stops waiting: older replies no longer touch the keys. */
    private var job = 0
    /** App that was being typed into when the recording was sent. */
    private var target: String? = null
    private var panelOpen = false
    private var navInset = 0
    private var statusView: TextView? = null
    private var retryKey: TextView? = null
    private var modeButtons: List<Pair<String, TextView>> = emptyList()
    private var orb: BubbleView? = null
    private var keyboardBox: LinearLayout? = null
    private var sideKeys: List<View> = emptyList()
    private var panelBox: FrameLayout? = null
    private var panelWeb: WebView? = null
    /** The full typing keyboard, only in the Advanced build. */
    private var board: Board? = null

    private val levelRun = object : Runnable {
        override fun run() {
            if (!recording) return
            orb?.pushLevel(recorder.level())
            h.postDelayed(this, 40)
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = Store.get(applicationContext)
        recorder = Recorder(applicationContext)
        getSystemService(ClipboardManager::class.java)?.addPrimaryClipChangedListener(clipWatch)
    }

    private val clipWatch = ClipboardManager.OnPrimaryClipChangedListener {
        if (board?.secret != true) ClipHistory.capture(applicationContext)
        board?.update()
    }
    private var deleteKey: DeleteKey? = null

    override fun onCreateInputView(): View {
        if (store.str("kbTheme") == "auto") store.put("kbDark", resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
        val c = colors()
        val outer = FrameLayout(this).apply {
            if (BuildConfig.ADVANCED) background = Themes.background(context, store.str("kbTheme"), c.bg, store.str("kbBright").toIntOrNull() ?: 60) else setBackgroundColor(c.bg)
            // Android 15+ draws the keyboard behind the navigation bar: keep the bottom row above it.
            reserveNavBar(this, 0)
            setOnApplyWindowInsetsListener { v, insets ->
                @Suppress("DEPRECATION")
                reserveNavBar(v, insets.systemWindowInsetBottom)
                insets
            }
        }
        // Gboard stops the photo above the navigation bar
        if (BuildConfig.ADVANCED && store.str("kbTheme") == Themes.PHOTO) outer.foreground = object : android.graphics.drawable.Drawable() {
            val black = android.graphics.Paint().apply { color = Color.BLACK }
            override fun draw(c: android.graphics.Canvas) = c.drawRect(0f, (bounds.bottom - outer.paddingBottom).toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(), black)
            override fun setAlpha(alpha: Int) {}
            override fun setColorFilter(filter: android.graphics.ColorFilter?) {}
            @Deprecated("Deprecated in Java")
            override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
        }
        if (BuildConfig.ADVANCED) return advancedView(outer)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        keyboardBox = box

        // Back to typing, modes, mini window
        val modes = LinearLayout(this).apply {
            background = round(c.key, 12)
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        modeButtons = listOf("write" to "Write", "polish" to "Polish", "translate" to "Translate").map { (id, label) ->
            id to TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setOnClickListener { store.put("mode", id); showMode() }
                pressable()
                modes.addView(this, LinearLayout.LayoutParams(0, dp(36), 1f))
            }
        }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val back = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = round(c.strong, 14)
            contentDescription = "Switch to your typing keyboard"
            setOnClickListener { switchKeyboard() }
            pressable()
            addView(ImageView(context).apply { setImageResource(R.drawable.kb_keyboard); setColorFilter(c.onStrong) }, dp(22), dp(22))
            addView(TextView(context).apply {
                text = "ABC"
                setTextColor(c.onStrong)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(6), 0, 0, 0)
            })
        }
        top.addView(back, LinearLayout.LayoutParams(dp(76), dp(42)).apply { marginEnd = dp(6) })
        top.addView(modes, LinearLayout.LayoutParams(0, dp(42), 1f))
        top.addView(iconKey(R.drawable.kb_window, "All features", c.key, c.ink) { if (!recording && !busy) openMiniPanel("home") },
            LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginStart = dp(6) })
        box.addView(top)
        showMode()

        statusView = TextView(this).apply {
            text = READY
            gravity = Gravity.CENTER
            maxLines = 2
            setTextColor(c.hint)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        retryKey = TextView(this).apply {
            text = "↻ Retry"
            gravity = Gravity.CENTER
            setTextColor(c.onStrong)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            background = round(c.strong, 15)
            setPadding(dp(14), 0, dp(14), 0)
            visibility = View.GONE
            pressable()
        }
        val status = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        status.addView(statusView, LinearLayout.LayoutParams(0, -1, 1f))
        status.addView(retryKey, LinearLayout.LayoutParams(-2, dp(30)))
        if (Asr.available) status.addView(TextView(this).apply {
            text = "ASR"
            contentDescription = "On-phone speech recognition"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            fun paint() {
                isSelected = store.bool("asr")
                background = round(if (isSelected) c.strong else c.key, 14)
                setTextColor(if (isSelected) c.onStrong else c.ink)
            }
            paint()
            setOnClickListener { store.put("asr", !store.bool("asr")); paint(); if (store.bool("asr")) Asr.warm(context) }
            pressable()
        }, LinearLayout.LayoutParams(dp(46), dp(32)))
        status.addView(iconKey(R.drawable.kb_clipboard, "Clipboard", c.key, c.ink) { if (!recording && !busy) openMiniPanel("clip") }.apply {
            setPadding(dp(11), dp(6), dp(11), dp(6))
        }, 0, LinearLayout.LayoutParams(dp(42), dp(32)))
        status.addView(TextView(this).apply {
            text = "😊"
            contentDescription = "Emoji"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            background = round(c.key, 14)
            setOnClickListener { if (!recording && !busy) openMiniPanel("emoji") }
            pressable()
        }, 0, LinearLayout.LayoutParams(dp(42), dp(32)))
        if (BuildConfig.KLIPY_KEY.isNotEmpty()) status.addView(TextView(this).apply {
            text = "GIF"
            contentDescription = "GIFs and stickers"
            gravity = Gravity.CENTER
            setTextColor(c.ink)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            background = round(c.key, 14)
            setOnClickListener { if (!recording && !busy) openGifs() }
            pressable()
        }, 1, LinearLayout.LayoutParams(dp(42), dp(32)))
        box.addView(status, LinearLayout.LayoutParams(-1, dp(34)).apply { topMargin = dp(6) })

        // Edit | orb | delete. The orb and its recording pill are the same view the floating orb uses.
        val stage = FrameLayout(this)
        val edit = iconKey(R.drawable.kb_edit, "Edit text", c.key, c.ink) { if (!recording && !busy) openMiniPanel("edit") }
        val delete = iconKey(R.drawable.kb_backspace, "Delete", c.key, c.ink) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) }
        deleteKey = DeleteKey(
            one = { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) },
            before = { currentInputConnection?.getTextBeforeCursor(2000, 0)?.toString().orEmpty() },
            cut = { n -> if (n > 0) currentInputConnection?.deleteSurroundingText(n, 0) },
            preview = ::markForDelete
        )
        delete.setOnTouchListener(deleteKey)
        sideKeys = listOf(edit, delete)
        stage.addView(edit, FrameLayout.LayoutParams(dp(56), dp(48), Gravity.START or Gravity.CENTER_VERTICAL))
        stage.addView(delete, FrameLayout.LayoutParams(dp(56), dp(48), Gravity.END or Gravity.CENTER_VERTICAL))
        orb = BubbleView(this).also(::wireOrb)
        stage.addView(orb, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        box.addView(stage, LinearLayout.LayoutParams(-1, dp(68)))

        // Theme | space | enter
        val bottom = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bottom.addView(iconKey(R.drawable.kb_theme, "Dark or light keyboard", c.key, c.ink) { toggleTheme() },
            LinearLayout.LayoutParams(0, dp(52), 0.8f))
        val space = TextView(this).apply {
            text = "space"
            gravity = Gravity.CENTER
            setTextColor(c.ink)
            background = round(c.key, 14)
            setOnClickListener { currentInputConnection?.commitText(" ", 1) }
            pressable()
        }
        bottom.addView(space, LinearLayout.LayoutParams(0, dp(52), 2.4f).apply { marginStart = dp(6); marginEnd = dp(6) })
        bottom.addView(iconKey(R.drawable.kb_enter, "Enter", c.key, c.ink) { sendKeyChar('\n') }, LinearLayout.LayoutParams(0, dp(52), 0.8f))
        box.addView(bottom, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        return withPanel(outer, box)
    }

    private fun withPanel(outer: FrameLayout, box: View): View {
        panelBox = FrameLayout(this).apply { visibility = View.GONE }
        hideAd()
        panelWeb?.destroy()
        panelWeb = null
        pendingSearch = ""
        panelOpen = false

        outer.addView(box, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        outer.addView(panelBox, FrameLayout.LayoutParams(-1, panelHeight(300), Gravity.BOTTOM))
        return outer
    }

    private fun advancedView(outer: FrameLayout): View {
        val b = Board(this, object : Board.Host {
            override fun panel(tab: String) {
                if (recording || busy) return
                if (tab == "gif") openGifs() else openMiniPanel(tab)
            }
            override fun switchKeyboard() = this@WisprImeService.switchKeyboard()
            override fun openApp() = openWispr(null)
            override fun askPhotos() = openWispr("shots")
            override fun ask(text: String): Boolean {
                if (recording || busy) return false
                askInPanel(text)
                return true
            }
            override fun rebuild() {
                if (recording || busy) return
                setInputView(onCreateInputView())
                board?.start(currentInputEditorInfo)
                board?.openMenu() // the setting that was tapped stays in view
                tintNavBar()
            }
            override fun markForDelete(n: Int?) = this@WisprImeService.markForDelete(n)
            override fun search(kind: String, query: String): Boolean {
                if (recording || busy) return false
                pendingSearch = JSONObject().put("kind", kind).put("q", query).toString()
                openMiniPanel("emoji")
                return true
            }
        })
        board?.close() // or every opening leaves one more keyboard watching for screenshots
        board = b
        deleteKey = null
        modeButtons = emptyList()
        b.build(store.bool("kbDark"))
        b.warm()
        keyboardBox = b.view
        statusView = b.status
        retryKey = b.retry
        orb = b.mic.also(::wireOrb)
        sideKeys = listOf(b.row)
        b.view.layoutParams = FrameLayout.LayoutParams(-1, -2)
        return withPanel(outer, b.view)
    }

    private fun wireOrb(o: BubbleView) {
        var downX = 0f
        o.setOnTouchListener { v, e ->
            if (e.action == MotionEvent.ACTION_DOWN) downX = e.x
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.press(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.press(false)
            }
            false
        }
        o.setOnClickListener {
            when {
                busy -> stopWaiting()
                !recording -> startRecording()
                o.zoneAt(downX) == BubbleView.Zone.CANCEL -> cancelRecording()
                o.zoneAt(downX) == BubbleView.Zone.DONE -> stopAndDictate()
            }
        }
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        board?.update()
    }

    private var swipeCursor = -1

    /** Swipe on delete: select what will go, so it is visible in the app itself. null puts the cursor back. */
    private fun markForDelete(n: Int?) {
        val ic = currentInputConnection ?: return
        if (n == null) {
            if (swipeCursor >= 0) ic.setSelection(swipeCursor, swipeCursor)
            swipeCursor = -1
            statusView?.text = ""
            return
        }
        if (swipeCursor < 0) ic.getExtractedText(ExtractedTextRequest(), 0)?.let { swipeCursor = it.startOffset + it.selectionStart }
        if (swipeCursor >= 0) ic.setSelection((swipeCursor - n).coerceAtLeast(0), swipeCursor)
        statusView?.text = if (n == 0) "Swipe left to select" else "Release to delete"
    }

    /** The mini window never takes more than the app can spare: split screen leaves little room. */
    private fun panelHeight(wanted: Int) = minOf(dp(wanted), (resources.displayMetrics.heightPixels * 0.38f).toInt())

    /**
     * Android 15+ draws the keyboard behind the navigation bar, so the last row needs room below it.
     * After the screen was off the reported inset can be 0 or come too late: keep the largest one seen,
     * and never less than the system's own bar height.
     */
    private fun reserveNavBar(v: View, reported: Int) {
        if (Build.VERSION.SDK_INT < 35) return
        val bar = getSystemService(WindowManager::class.java).maximumWindowMetrics.windowInsets
            .getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
        navInset = if (bar == 0) reported else maxOf(navInset, reported, bar) // 0: the bar is at the side
        if (v.paddingBottom != navInset) {
            v.setPadding(0, 0, 0, navInset)
            v.post { v.requestLayout() }
        }
    }

    /** Ask AI from the keyboard: asked and answered in the keyboard's chat; Insert or Copy from there. */
    private fun askInPanel(question: String) {
        pendingAsk = question
        openMiniPanel("chat")
    }

    /** Never cover the whole screen with a text box of our own: the app's box stays visible. */
    override fun onEvaluateFullscreenMode() = false

    override fun onConfigurationChanged(newConfig: Configuration) {
        navInset = 0 // turned or navigation mode changed
        super.onConfigurationChanged(newConfig)
    }

    /** Puts the keys back exactly: an animation cut short by the screen going off must not leave them hidden. */
    private fun settle() {
        deleteKey?.stop()
        swipeCursor = -1
        panelOpen = false
        panelBox?.animate()?.cancel()
        panelBox?.visibility = View.GONE
        dropPanel() // a page left in the background can come back blank: load it fresh next time
        keyboardBox?.apply { animate().cancel(); alpha = 1f; translationY = 0f; scaleX = 1f; scaleY = 1f; visibility = View.VISIBLE }
    }

    private fun dropPanel() {
        panelBox?.removeAllViews()
        hideAd()
        panelWeb?.destroy()
        panelWeb = null
        pendingSearch = ""
    }

    private class Palette(val bg: Int, val key: Int, val ink: Int, val hint: Int, val strong: Int, val onStrong: Int)

    /** Dark by default, like Gboard. */
    private fun colors(): Palette {
        fun c(hex: String) = Color.parseColor(hex)
        // the Advanced keyboard wears Gboard's greys
        if (BuildConfig.ADVANCED) return if (store.bool("kbDark")) Palette(c("#1E1F20"), c("#37393B"), c("#E3E3E3"), c("#A8A8A8"), c("#E3E3E3"), c("#1F1F1F"))
        else Palette(c("#ECEFF1"), c("#FFFFFF"), c("#1F1F1F"), c("#5F6368"), c("#1F1F1F"), c("#FFFFFF"))
        return if (store.bool("kbDark")) Palette(c("#1B1B1F"), c("#303036"), c("#F4F4F5"), c("#B4B4BC"), c("#F4F4F5"), c("#18181B"))
        else Palette(c("#F1F2F4"), c("#FFFFFF"), c("#18181B"), c("#55555C"), c("#2B2B31"), c("#FFFFFF"))
    }

    /** Dark arrows on the light keyboard, light ones on the dark: the system's hide button must stay visible. */
    private fun tintNavBar() {
        if (Build.VERSION.SDK_INT < 30) return
        val light = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        val photo = BuildConfig.ADVANCED && store.str("kbTheme") == Themes.PHOTO
        @Suppress("DEPRECATION")
        if (photo) window.window?.navigationBarColor = Color.BLACK // the picture ends above the bar
        window.window?.insetsController?.setSystemBarsAppearance(if (photo || store.bool("kbDark")) 0 else light, light)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (!restarting) {
            store.recover()
            // Android reuses the view across apps: build it new on every opening, so nothing old can linger
            settle()
            setInputView(onCreateInputView())
            if (busy) { show(BubbleView.Mode.WORK); statusView?.text = "Writing it down…" } // still finishing the last one
            keyboardBox?.popIn(from = 1f) // never invisible, even if the animation stalls
            board?.buzz()
        }
        board?.start(info, restarting)
        if (store.bool("asr")) Asr.warm(this)
        if (recording) {
            // Another app (even the home screen, for a moment) gets the same short wait; ✓ there only copies.
            val back = info?.packageName == spokeIn
            h.removeCallbacks(leftRun)
            if (!back) h.postDelayed(leftRun, KEEP_LISTENING_MS)
            show(BubbleView.Mode.REC); statusView?.text = "Listening… tap ✓ to ${if (back) "type" else "copy"}"; awake(true)
        }
        if (board?.secret != true) ClipHistory.capture(applicationContext)
        keyboardBox?.rootView?.requestApplyInsets()
        tintNavBar()
    }

    private fun toggleTheme() {
        if (recording || busy) return
        store.put("kbTheme", "")
        store.put("kbDark", !store.bool("kbDark"))
        setInputView(onCreateInputView())
        tintNavBar()
    }

    private fun showMode() {
        board?.showMode()
        val c = colors()
        val mode = store.str("mode")
        modeButtons.forEach { (id, b) ->
            val on = id == mode
            b.background = if (on) round(c.strong, 9) else null
            b.setTextColor(if (on) c.onStrong else c.ink)
            b.typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            b.isSelected = on
        }
    }

    private fun round(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

    private fun iconKey(icon: Int, label: String, bg: Int, tint: Int, size: Int = 24, onClick: () -> Unit) =
        ImageButton(this).apply {
            setImageResource(icon)
            setColorFilter(tint)
            contentDescription = label
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = round(bg, 36)
            // square-ish keys get softer corners, the round mic stays round
            if (size == 24) background = round(bg, 14)
            val box = if (size == 24) 42 else 72
            val pad = dp((box - size) / 2)
            setPadding(pad, dp(9), pad, dp(9))
            if (size != 24) setPadding(pad, pad, pad, pad)
            setOnClickListener { onClick() }
        }.pressable()

    private fun switchKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        if (!switchToPreviousInputMethod()) {
            imm.showInputMethodPicker()
        }
    }

    // ---------- Embedded Mini Window (Panel) ----------
    @SuppressLint("SetJavaScriptEnabled")
    private fun ensurePanelWeb(tab: String): WebView {
        panelWeb?.let { return it }
        pageReady = false
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        val wv = WebView(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            with(settings) {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                setGeolocationEnabled(false)
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    pageReady = true
                    pageShow?.invoke()
                }

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                    loader.shouldInterceptRequest(request.url)

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    settle()
                    return true
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val u = request.url
                    if (u.host == HOST) return false
                    if (u.scheme == "https") {
                        runCatching {
                            startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                    return true
                }
            }
            addJavascriptInterface(PanelBridge(), "WisprPanel")
            loadUrl("https://$HOST/assets/web/panel.html#tab=$tab")
        }
        panelBox?.removeAllViews()
        panelBox?.addView(wv)
        panelWeb = wv
        return wv
    }

    @Volatile private var pendingSearch = ""
    private var pendingAsk = ""

    private var adWeb: WebView? = null

    /** A KLIPY ad inside the GIF results, never over the typing keys. Its own WebView with no bridge: ad code must never reach typing. */
    private fun showAd(html: String) {
        val box = panelBox ?: return
        hideAd()
        val ad = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (!request.isForMainFrame) return false
                    // only a tap leaves the keyboard, never the ad on its own
                    if (request.hasGesture() && request.url.scheme == "https")
                        runCatching { startActivity(Intent(Intent.ACTION_VIEW, request.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    return true
                }

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    hideAd()
                    return true
                }
            }
            loadDataWithBaseURL("https://api.klipy.com/", "<meta name=viewport content='width=device-width'><body style='margin:0;display:flex;justify-content:center'>$html", "text/html", "utf-8", null)
        }
        // the clip is laid over the scrolling list, so the ad slides under its edges with the GIFs
        val clip = FrameLayout(this).apply { visibility = View.INVISIBLE }
        clip.addView(ad, FrameLayout.LayoutParams(-1, dp(AD_DP)))
        box.addView(clip, FrameLayout.LayoutParams(-1, 0))
        adWeb = ad
    }

    private fun moveAd(top: Int, listTop: Int, listHeight: Int) {
        val ad = adWeb ?: return
        val clip = ad.parent as View
        val at = (panelWeb?.top ?: 0) + dp(listTop)
        val p = clip.layoutParams as FrameLayout.LayoutParams
        if (p.height != dp(listHeight) || p.topMargin != at) clip.layoutParams = p.apply { height = dp(listHeight); topMargin = at }
        ad.translationY = dp(top).toFloat()
        clip.visibility = View.VISIBLE
    }

    private fun hideAd() {
        val ad = adWeb ?: return
        adWeb = null
        panelBox?.removeView(ad.parent as View)
        (ad.parent as? FrameLayout)?.removeView(ad)
        ad.destroy()
    }

    private fun openGifs() {
        if (BuildConfig.KLIPY_KEY.isNotEmpty()) pendingSearch = JSONObject().put("kind", "gifs").put("q", 0).toString()
        openMiniPanel("emoji")
    }

    private fun openMiniPanel(tab: String) {
        if (tab == "theme") { closeMiniPanel(); openThemes(); return }
        panelOpen = true
        hideAd()
        // the same height as the keys it replaces, so the app behind never jumps
        board?.keysHeight?.takeIf { it > 0 }?.let { h -> panelBox?.let { it.layoutParams = it.layoutParams.apply { height = if (tab == "emoji") h + dp(48) else h } } }
        val loaded = panelWeb != null
        ensurePanelWeb(tab)
        val box = panelBox ?: return
        val web = panelWeb ?: return
        box.animate().cancel()
        box.alpha = 0f
        box.visibility = View.VISIBLE
        // the keys stay until the page has drawn the wanted screen, so no other screen ever flashes
        // a new page opens on its tab by itself; selecting it again would replace search results with Trending
        val select = if (loaded) "window.WisprPanelTab&&WisprPanelTab(${JSONObject.quote(tab)})" else "0"
        pageShow = {
            web.evaluateJavascript(select) {
                web.postVisualStateCallback(0, object : WebView.VisualStateCallback() {
                    override fun onComplete(requestId: Long) {
                        if (!panelOpen) return
                        // the keys stay under the rising panel: no blank flash between the two
                        box.popIn { if (panelOpen) keyboardBox?.visibility = View.GONE }
                    }
                })
            }
        }
        if (loaded && pageReady) pageShow?.invoke()
        h.removeCallbacks(panelStuck)
        h.postDelayed(panelStuck, PANEL_WAIT_MS)
    }

    /** The unseen page lies over the keys and takes every touch: if it never draws, give the keys back. */
    private val panelStuck = Runnable {
        if (panelOpen && panelBox?.alpha == 0f) {
            settle()
            statusView?.text = "Couldn't open that. Try again."
        }
    }

    private var pageReady = false
    private var pageShow: (() -> Unit)? = null

    private fun closeMiniPanel() {
        panelOpen = false
        hideAd()
        keyboardBox?.visibility = View.VISIBLE // already there as the panel fades away
        panelBox?.popOut {
            panelJs("window.WisprPanelTab&&WisprPanelTab('home')") // stops its mic; only once out of sight
            panelBox?.visibility = View.GONE
            showMode()
        }
    }

    private fun panelJs(code: String) {
        h.post { panelWeb?.evaluateJavascript(code, null) }
    }

    private fun panelCb(id: String, ok: Boolean, data: String) =
        panelJs("window.WisprCb&&WisprCb(${JSONObject.quote(id)},$ok,${JSONObject.quote(data)})")

    private fun panelStatus(id: String, msg: String) =
        panelJs("window.WisprStatus&&WisprStatus(${JSONObject.quote(id)},${JSONObject.quote(msg)})")

    private fun commitDirect(text: String) {
        if (text.isBlank()) return
        val ic = currentInputConnection
        val before = ic?.getTextBeforeCursor(1, 0)
        val pad = if (!before.isNullOrEmpty() && !before.last().isWhitespace()) " " else ""
        if (ic != null && ic.commitText(pad + text, 1)) {
            if (store.bool("autoCopy")) Clip.copy(applicationContext, text)
            statusView?.text = "Typed ✓"
        } else {
            Clip.copy(applicationContext, text)
            statusView?.text = "Couldn't type here. Copied: long-press the box and paste."
        }
    }

    inner class PanelBridge {
        @JavascriptInterface fun getSettings(): String = JSONObject(store.publicJson()).put("dark", store.bool("kbDark")).toString()

        /** Edit works on the selection, else on the whole box: nothing can be typed inside a keyboard. */
        @JavascriptInterface fun sourceText(): String {
            val ic = currentInputConnection ?: return ""
            if (secretBox()) return ""
            val sel = ic.getSelectedText(0)
            if (!sel.isNullOrEmpty()) return sel.toString()
            return ic.getExtractedText(ExtractedTextRequest(), 0)?.text?.toString()
                ?: (ic.getTextBeforeCursor(5000, 0)?.toString().orEmpty() + ic.getTextAfterCursor(5000, 0)?.toString().orEmpty())
        }

        @JavascriptInterface fun replaceText(text: String) {
            h.post {
                closeMiniPanel()
                val ic = currentInputConnection ?: return@post
                ic.beginBatchEdit()
                if (ic.getSelectedText(0).isNullOrEmpty()) {
                    val all = ic.getExtractedText(ExtractedTextRequest(), 0)
                    val whole = all?.text
                    if (whole != null) ic.setSelection(all.startOffset, all.startOffset + whole.length)
                    else ic.performContextMenuAction(android.R.id.selectAll)
                }
                val typed = ic.commitText(text, 1)
                ic.endBatchEdit()
                if (typed) statusView?.text = "Inserted ✓"
                else { Clip.copy(applicationContext, text); statusView?.text = "Couldn't type here. Copied: long-press the box and paste." }
            }
        }

        @JavascriptInterface fun setSetting(k: String, v: String): Boolean {
            val value = try { JSONTokener(v).nextValue() } catch (e: Exception) { return false }
            val ok = store.putFromUi(k, value)
            if (ok) h.post { showMode() }
            return ok
        }

        @JavascriptInterface fun models(): String = Models.json(Models.liveIds)

        @JavascriptInterface fun refreshModels(id: String) {
            Engine.io {
                try {
                    val key = store.apiKey
                    if (key.isBlank()) throw GroqError("Add your Groq key in the Always Wispr app first.", false, auth = true)
                    val ids = Groq.listModels(key, store.str("baseUrl").ifBlank { Groq.DEFAULT_BASE })
                    Models.setLive(ids)
                    panelCb(id, true, Models.json(ids))
                } catch (e: GroqError) {
                    panelCb(id, false, e.message ?: "Couldn't load models")
                }
            }
        }

        /** Emoji keys type and delete without closing the window. */
        @JavascriptInterface fun type(text: String) { h.post { currentInputConnection?.commitText(text, 1); board?.used(text) } }
        @JavascriptInterface fun backspace() { h.post { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) } }

        @JavascriptInterface fun klipyKey(): String = BuildConfig.KLIPY_KEY
        @JavascriptInterface fun openThemes() { h.post { closeMiniPanel(); this@WisprImeService.openThemes() } }

        @JavascriptInterface fun adHeight(): Int = if (ADS) AD_DP else 0
        @JavascriptInterface fun showAd(html: String) { h.post { if (panelOpen) this@WisprImeService.showAd(html) } }
        @JavascriptInterface fun moveAd(top: Int, listTop: Int, listHeight: Int) { h.post { this@WisprImeService.moveAd(top, listTop, listHeight) } }
        @JavascriptInterface fun hideAd() { h.post { this@WisprImeService.hideAd() } }
        @JavascriptInterface fun startSearch(kind: String) { h.post { closeMiniPanel(); board?.startSearch(kind) } }
        /** What the keys searched for, handed over once. */
        @JavascriptInterface fun canSearch(): Boolean = board != null
        @JavascriptInterface fun takeSearch(): String = pendingSearch.also { pendingSearch = "" }
        @JavascriptInterface fun sendMedia(kind: String, gif: String, webp: String) {
            h.post {
                // close now: by the time the download ends the panel may be recording something else
                closeMiniPanel()
                Media.send(this@WisprImeService, kind == "gifs", gif, webp) { if (it.isNotEmpty()) statusView?.text = it }
            }
        }

        @JavascriptInterface fun hasTarget(): Boolean = currentInputConnection != null

        @JavascriptInterface fun close() { h.post { closeMiniPanel() } }

        @JavascriptInterface fun dictate() {
            h.post {
                closeMiniPanel()
                h.postDelayed({ startRecording() }, 120)
            }
        }

        @JavascriptInterface fun insert(text: String) {
            h.post {
                closeMiniPanel()
                commitDirect(text)
            }
        }

        @JavascriptInterface fun copy(text: String): Boolean = Clip.copy(applicationContext, text)

        @JavascriptInterface fun clips(): String = JSONArray(ClipHistory.list(applicationContext)).toString()
        @JavascriptInterface fun clipTimes(): String = JSONArray(ClipHistory.listTimes(applicationContext)).toString()
        @JavascriptInterface fun del(action: Int, x: Float) { h.post {
            val px = x * resources.displayMetrics.density
            board?.delete(action, px) ?: deleteKey?.let { key -> // the voice keyboard has no board
                val e = MotionEvent.obtain(0, SystemClock.uptimeMillis(), action, px, 0f, 0)
                key.onTouch(View(this@WisprImeService), e)
                e.recycle()
            }
        } }
        @JavascriptInterface fun takeAsk(): String = pendingAsk.also { pendingAsk = "" }
        @JavascriptInterface fun openAi() { h.post { closeMiniPanel(); openWispr("ai") } }
        @JavascriptInterface fun pins(): String = JSONArray(ClipHistory.pins(applicationContext)).toString()
        @JavascriptInterface fun pinClip(text: String) = ClipHistory.togglePin(applicationContext, text)
        @JavascriptInterface fun removeClip(text: String) = ClipHistory.remove(applicationContext, text)
        @JavascriptInterface fun clearClips() = ClipHistory.clear(applicationContext)
        @JavascriptInterface fun images(): String = JSONArray(ClipHistory.images(applicationContext).map {
            JSONObject().put("name", it.name).put("src", ClipHistory.thumb(it)).put("at", it.lastModified())
        }).toString()
        @JavascriptInterface fun removeImage(name: String) { ClipHistory.image(applicationContext, name)?.delete() }
        @JavascriptInterface fun sendImage(name: String) {
            h.post {
                val file = ClipHistory.image(applicationContext, name) ?: return@post
                closeMiniPanel()
                if (!Media.insert(this@WisprImeService, file)) statusView?.text = "This box does not take pictures"
            }
        }

        @JavascriptInterface fun aiModels(provider: String, id: String) {
            Engine.io {
                val list = runCatching { Ai.models(store, provider) }.getOrDefault(emptyList())
                panelCb(id, true, JSONObject().put("cur", store.str(modelKey(provider))).put("list", JSONArray(list)).toString())
            }
        }
        @JavascriptInterface fun pickModel(provider: String, model: String) { store.put(modelKey(provider), model) }
        private fun modelKey(provider: String) = when (provider) { "gpt" -> "gptModel"; "or" -> "orModel"; "cx" -> "cxModel"; else -> "chatModel" }

        @JavascriptInterface fun chatHistory(): String = Assistant.historyJson()

        @JavascriptInterface fun chat(text: String, id: String) = ask(text, false, id)
        @JavascriptInterface fun searchChat(text: String, id: String) = ask(text, true, id)

        private fun ask(text: String, search: Boolean, id: String) {
            Assistant.chat(
                applicationContext,
                text,
                search,
                onStatus = { m -> panelStatus(id, m) },
                done = { ok, out -> panelCb(id, ok, out) }
            )
        }

        @JavascriptInterface fun editText(selected: String, cmd: String, id: String) {
            val chosen = selected.ifBlank {
                currentInputConnection?.getSelectedText(0)?.toString().orEmpty()
            }
            Engine.editText(
                applicationContext,
                chosen,
                cmd,
                onStatus = { m -> panelStatus(id, m) },
                onDone = { ok, out -> panelCb(id, ok, out) }
            )
        }

        @JavascriptInterface fun voiceStart(): Boolean {
            if (!Perms.mic(applicationContext)) return false
            if (recorder.isRecording) return true
            val ok = recorder.start()
            if (ok) { Beep.play(applicationContext, true); h.post { awake(true) } }
            return ok
        }

        @JavascriptInterface fun voiceLevel(): Float = recorder.level()

        @JavascriptInterface fun voiceStop(id: String) {
            val f = recorder.stop()
            h.post { awake(false) }
            Beep.play(applicationContext, false)
            if (f == null) {
                panelCb(id, false, "Too short. Speak a little longer.")
                return
            }
            Assistant.transcribe(
                applicationContext,
                f,
                onStatus = { m -> panelStatus(id, m) },
                done = { ok, out -> panelCb(id, ok, out) }
            )
        }

        @JavascriptInterface fun voiceCancel() { recorder.cancel(); h.post { awake(false) } }

        @JavascriptInterface fun sizePreset(preset: String) {
            h.post {
                val targetDp = when (preset) {
                    "compact", "s" -> 260
                    "tall", "l" -> 420
                    else -> 300
                }
                panelBox?.layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    panelHeight(targetDp)
                )
                panelBox?.requestLayout()
            }
        }

        @JavascriptInterface fun keyboard() {
            h.post {
                closeMiniPanel()
                switchKeyboard()
            }
        }

        @JavascriptInterface fun openApp() {
            h.post {
                closeMiniPanel()
                runCatching {
                    startActivity(Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
    }

    // ---------- Dictation ----------
    /** Orb, pill or spinning orb. The side keys make room for the pill. */
    private fun show(mode: BubbleView.Mode) {
        orb?.setMode(mode)
        board?.recording(mode == BubbleView.Mode.REC)
        sideKeys.forEach {
            val hide = mode == BubbleView.Mode.REC
            if (!hide && it.visibility != View.VISIBLE) { it.alpha = 0f; it.animate().alpha(1f).setDuration(220) }
            it.visibility = if (hide) View.INVISIBLE else View.VISIBLE
        }
    }

    private fun openThemes() {
        runCatching { startActivity(Intent(this, ThemeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) }
    }

    private fun openWispr(ask: String?) {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (ask != null) i.putExtra("ask", ask)
        runCatching { startActivity(i) }
    }

    private var spokeIn: String? = null

    /** The screen must not switch off while someone is speaking. */
    private fun awake(on: Boolean) {
        val f = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        window.window?.run { if (on) addFlags(f) else clearFlags(f) }
    }

    /** The keyboard stayed away: stop listening and keep the words (copied and in History), never type them elsewhere. */
    private val leftRun = Runnable { stopAndDictate(left = true) }
    private val maxRun = Runnable { stopAndDictate() } // a forgotten mic must not hold the screen on

    private fun startRecording() {
        if (!Perms.mic(this)) {
            statusView?.text = "Allow Microphone permission in the Always Wispr app first."
            openWispr("mic")
            return
        }
        if (store.apiKey.isBlank() && !(store.bool("asr") && Asr.available)) {
            statusView?.text = "Add your Groq / API key in the Always Wispr app first."
            openWispr(null)
            return
        }
        if (!recorder.start()) {
            statusView?.text = "Couldn't open microphone. Try again."
            return
        }
        recording = true
        spokeIn = currentInputEditorInfo?.packageName
        awake(true)
        h.postDelayed(maxRun, 15 * 60 * 1000L)
        retryKey?.visibility = View.GONE
        Beep.play(this, true)
        show(BubbleView.Mode.REC)
        statusView?.text = "Listening… tap ✓ to type"
        h.removeCallbacks(levelRun)
        h.post(levelRun)
    }

    private fun cancelRecording() {
        if (!recording) return
        recording = false
        awake(false)
        h.removeCallbacks(levelRun)
        h.removeCallbacks(leftRun)
        h.removeCallbacks(maxRun)
        recorder.cancel()
        resetUi("Cancelled")
    }

    private fun stopAndDictate(left: Boolean = false) {
        if (!recording) return
        recording = false
        awake(false)
        h.removeCallbacks(levelRun)
        h.removeCallbacks(leftRun)
        h.removeCallbacks(maxRun)
        val file = recorder.stop()
        Beep.play(this, false)
        if (file == null) {
            resetUi("Too short — speak a bit longer.")
            return
        }
        if (recorder.silent) {
            file.delete()
            resetUi("The mic gave only silence. Close other apps using the mic, then try again.")
            return
        }
        busy = true
        target = if (left || currentInputEditorInfo?.packageName != spokeIn) null else spokeIn // null: matches no app, so it is copied
        show(BubbleView.Mode.WORK)
        statusView?.text = "Writing it down…"
        val n = newJob()
        val asking = board?.askingAi == true
        Engine.submit(
            applicationContext,
            file,
            if (asking || left || currentInputEditorInfo?.packageName != spokeIn) "" else typedSoFar(),
            asMode = "write".takeIf { asking },
            onStatus = { msg -> status(n, msg) },
            onDone = { ok, text, id -> finishDictation(n, ok, text, id) }
        )
    }

    private fun retryDictation(id: String) {
        if (recording || busy) return
        busy = true
        target = currentInputEditorInfo?.packageName
        retryKey?.visibility = View.GONE
        show(BubbleView.Mode.WORK)
        statusView?.text = "Writing it down…"
        val n = newJob()
        Engine.retry(applicationContext, id, onStatus = { msg -> status(n, msg) }, onDone = { ok, text, rid -> finishDictation(n, ok, text, rid) })
    }

    private fun newJob(): Int {
        busySince = SystemClock.elapsedRealtime()
        return ++job
    }

    private fun status(n: Int, msg: String) = h.post { if (n == job) statusView?.text = msg }

    /** A slow network must not lock the mic: a second tap after a while frees it. */
    private fun stopWaiting() {
        if (SystemClock.elapsedRealtime() - busySince < STOP_WAITING_MS) return
        job++
        busy = false
        resetUi("Stopped waiting. Tap the orb to speak again.")
    }

    /** Types the result; a failed one keeps its audio, so offer Retry right here. */
    private fun finishDictation(n: Int, ok: Boolean, text: String, id: String) {
        h.post {
            if (n != job) { // the user stopped waiting: keep the words, leave the keys alone
                if (ok && text.isNotBlank()) {
                    Clip.copy(applicationContext, text)
                    Toast.makeText(applicationContext, "Late reply copied. Long-press a text box to paste.", Toast.LENGTH_LONG).show()
                }
                return@post
            }
            busy = false
            show(BubbleView.Mode.IDLE)
            if (ok && text.isNotBlank() && board?.askingAi == true) { // spoken while "Ask AI" is open
                val typed = board?.typedQuestion().orEmpty()
                board?.endSearch()
                askInPanel(listOf(typed, text).filter { it.isNotEmpty() }.joinToString(" "))
                return@post
            }
            if (ok && text.isNotBlank()) {
                // Switched apps while it was writing: never type into the other app.
                if (target != null && currentInputEditorInfo?.packageName == target) commitDirect(text)
                else {
                    Clip.copy(applicationContext, text)
                    val msg = "Copied. Long-press a text box to paste."
                    resetUi(msg)
                    if (target == null) Toast.makeText(applicationContext, msg, Toast.LENGTH_LONG).show()
                }
                return@post
            }
            resetUi(text.ifBlank { "Didn't catch that. Try again." })
            if (text.contains("limit", true)) offerPhoneVoice()
            if (id.isNotEmpty()) retryKey?.apply {
                setOnClickListener { retryDictation(id) }
                visibility = View.VISIBLE
            }
        }
    }

    /** What is already in the box, so misheard words can be fixed to fit the topic. Never from password boxes. */
    private fun secretBox(): Boolean {
        val type = currentInputEditorInfo?.inputType ?: 0
        val variation = type and InputType.TYPE_MASK_VARIATION
        return when (type and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            else -> true // numbers, phones, dates: nothing there helps with words
        }
    }

    private fun typedSoFar(): String =
        if (secretBox()) "" else currentInputConnection?.getTextBeforeCursor(400, 0)?.toString().orEmpty()

    /** The AI limit is used up: the phone's own voice typing still works. */
    private fun offerPhoneVoice() {
        if (Build.VERSION.SDK_INT < 28) return
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val (id, voice) = imm.enabledInputMethodList.firstNotNullOfOrNull { ime ->
            imm.getEnabledInputMethodSubtypeList(ime, true).firstOrNull { it.mode == "voice" }?.let { ime.id to it }
        } ?: return
        statusView?.apply {
            append(" Tap here for phone voice typing.")
            setOnClickListener { setOnClickListener(null); isClickable = false; switchInputMethod(id, voice) }
        }
    }

    private fun resetUi(msg: String) {
        statusView?.setOnClickListener(null)
        statusView?.isClickable = false
        show(BubbleView.Mode.IDLE)
        statusView?.text = msg
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    override fun onFinishInputView(finishingInput: Boolean) {
        pendingSearch = "" // never carried into another text box
        // A keyboard that drops away for a moment (screen off, popup) must not stop the listening.
        if (recording) { h.removeCallbacks(leftRun); h.postDelayed(leftRun, KEEP_LISTENING_MS) }
        else { recorder.cancel(); awake(false) } // the mini window's mic
        settle()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        h.removeCallbacks(levelRun)
        h.removeCallbacks(leftRun)
        deleteKey?.stop()
        getSystemService(ClipboardManager::class.java)?.removePrimaryClipChangedListener(clipWatch)
        board?.close()
        hideAd()
        panelWeb?.destroy()
        panelWeb = null
        pendingSearch = ""
        if (recording) stopAndDictate(left = true) // switched to another keyboard: keep the words
        super.onDestroy()
    }

    companion object {
        /** Off at the owner's wish; true shows KLIPY ads among GIF and sticker results. */
        const val ADS = false
        private const val AD_DP = 50
        private const val KEEP_LISTENING_MS = 8000L
        private const val STOP_WAITING_MS = 5000L
        private const val PANEL_WAIT_MS = 4000L
        private const val READY = "Tap the orb and speak"
        private const val HOST = "appassets.androidplatform.net"
        private val ACCENT = Color.parseColor("#E8620A")
    }
}
