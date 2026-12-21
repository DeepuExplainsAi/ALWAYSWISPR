/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Zero-Accessibility Voice Keyboard (IME) for Android.
 *
 * Why this exists:
 * Payment and banking apps can block actions whenever a sideloaded
 * AccessibilityService is enabled. By switching to Wispr Voice Keyboard (an InputMethodService),
 * users can keep Accessibility turned completely OFF and dictate into every app with 0% payment blocks.
 */
class WisprImeService : InputMethodService() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private lateinit var recorder: Recorder
    private var recording = false
    private var busy = false
    private var statusView: TextView? = null
    private var micBtn: Button? = null
    private var cancelBtn: Button? = null
    private var modeBtn: Button? = null

    override fun onCreate() {
        super.onCreate()
        store = Store.get(applicationContext)
        recorder = Recorder(applicationContext)
    }

    override fun onCreateInputView(): View {
        val dark = store.bool("dark")
        val bg = if (dark) Color.parseColor("#18161C") else Color.parseColor("#FAF8F5")
        val surface = if (dark) Color.parseColor("#26222D") else Color.parseColor("#ECE8E1")
        val ink = if (dark) Color.parseColor("#F5F2EB") else Color.parseColor("#1C1A17")
        val accent = Color.parseColor("#E85D2F")

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }

        // Top row: status + mode badge
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        statusView = TextView(this).apply {
            text = "Wispr Voice Keyboard"
            setTextColor(ink)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        modeBtn = pillButton(modeLabel(), surface, ink) {
            val next = when (store.str("mode")) {
                "polish" -> "write"
                "write" -> "translate"
                else -> "polish"
            }
            store.put("mode", next)
            modeBtn?.text = modeLabel()
        }
        topRow.addView(statusView)
        topRow.addView(modeBtn)
        root.addView(topRow)

        // Main row: Cancel | Mic | Backspace
        val mainRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }

        cancelBtn = pillButton("✕", surface, ink) { cancelRecording() }.apply {
            visibility = View.INVISIBLE
            layoutParams = LinearLayout.LayoutParams(dp(56), dp(52)).apply { marginEnd = dp(8) }
        }

        micBtn = pillButton("🎙 Tap to Speak", accent, Color.WHITE) {
            if (busy) return@pillButton
            if (recording) stopAndDictate() else startRecording()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(56), 1f)
        }

        val bkspBtn = pillButton("⌫", surface, ink) {
            currentInputConnection?.deleteSurroundingText(1, 0)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(56), dp(52)).apply { marginStart = dp(8) }
        }

        mainRow.addView(cancelBtn)
        mainRow.addView(micBtn)
        mainRow.addView(bkspBtn)
        root.addView(mainRow)

        // Bottom row: Switch Keyboard | Space | Enter
        val botRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        val switchBtn = pillButton("🌐 Keyboard", surface, ink) {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            if (!switchToPreviousInputMethod()) {
                imm.showInputMethodPicker()
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginEnd = dp(6) }
        }
        val spaceBtn = pillButton("Space", surface, ink) {
            currentInputConnection?.commitText(" ", 1)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1.4f).apply { marginEnd = dp(6) }
        }
        val enterBtn = pillButton("↵ Enter", surface, ink) {
            currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f)
        }
        botRow.addView(switchBtn)
        botRow.addView(spaceBtn)
        botRow.addView(enterBtn)
        root.addView(botRow)

        return root
    }

    private fun modeLabel(): String {
        val m = store.str("mode").replaceFirstChar { it.uppercase() }
        val l = if (store.str("lang") == "hinglish") "Hinglish" else store.str("lang").uppercase()
        return "$m · $l"
    }

    private fun startRecording() {
        if (!Perms.mic(this)) {
            statusView?.text = "Allow Microphone permission in the Wispr app first."
            return
        }
        if (store.apiKey.isBlank()) {
            statusView?.text = "Add your Groq / API key in the Wispr app first."
            return
        }
        if (!recorder.start()) {
            statusView?.text = "Couldn't open microphone. Try again."
            return
        }
        recording = true
        if (store.bool("sounds")) Beep.start()
        micBtn?.text = "✓ Done (Tap to Type)"
        cancelBtn?.visibility = View.VISIBLE
        statusView?.text = "Listening… speak clearly"
    }

    private fun cancelRecording() {
        if (!recording) return
        recording = false
        recorder.cancel()
        resetUi("Cancelled")
    }

    private fun stopAndDictate() {
        if (!recording) return
        recording = false
        val file = recorder.stop()
        if (store.bool("sounds")) Beep.stop()
        cancelBtn?.visibility = View.INVISIBLE
        if (file == null) {
            resetUi("Too short — hold/speak a bit longer.")
            return
        }
        busy = true
        micBtn?.text = "Writing…"
        statusView?.text = "Transcribing & cleaning…"
        Engine.submit(
            applicationContext,
            file,
            onStatus = { msg -> h.post { statusView?.text = msg } },
            onDone = { ok, text, _ ->
                h.post {
                    busy = false
                    if (ok && text.isNotBlank()) {
                        val ic = currentInputConnection
                        if (ic != null) {
                            val before = ic.getTextBeforeCursor(1, 0)
                            val pad = if (!before.isNullOrEmpty() && !before.last().isWhitespace()) " " else ""
                            ic.commitText(pad + text, 1)
                            if (store.bool("autoCopy")) Clip.copy(applicationContext, text)
                            resetUi("Typed ✓")
                        } else {
                            Clip.copy(applicationContext, text)
                            resetUi("Copied to clipboard")
                        }
                    } else {
                        resetUi(text.ifBlank { "Didn't catch that. Try again." })
                    }
                }
            }
        )
    }

    private fun resetUi(msg: String) {
        micBtn?.text = "🎙 Tap to Speak"
        cancelBtn?.visibility = View.INVISIBLE
        statusView?.text = msg
    }

    private fun pillButton(label: String, bgColor: Int, textColor: Int, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener { onClick() }
        }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    override fun onDestroy() {
        if (recording) recorder.cancel()
        super.onDestroy()
    }
}
