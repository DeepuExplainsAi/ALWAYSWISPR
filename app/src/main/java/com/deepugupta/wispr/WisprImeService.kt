/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Wispr Voice Keyboard (IME) for Android — zero Accessibility required.
 * Features a glowing orange particle orb mic button and a compact luminous orange
 * silk-ribbon mesh waveform driven by an adaptive dB noise-floor normalizer.
 */
class WisprImeService : InputMethodService() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private lateinit var recorder: Recorder
    private var recording = false
    private var busy = false
    private var statusView: TextView? = null
    private var modeBtn: Button? = null
    private var idleRow: LinearLayout? = null
    private var recPill: LinearLayout? = null
    private var orbView: OrbMicView? = null
    private var waveView: SilkWaveView? = null

    private val levelRun = object : Runnable {
        override fun run() {
            if (!recording) return
            waveView?.pushLevel(recorder.level())
            h.postDelayed(this, 40)
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = Store.get(applicationContext)
        recorder = Recorder(applicationContext)
    }

    override fun onCreateInputView(): View {
        val dark = store.bool("dark")
        val bg = if (dark) Color.parseColor("#120D09") else Color.parseColor("#FAF6F0")
        val surface = if (dark) Color.parseColor("#241912") else Color.parseColor("#EFE7DC")
        val ink = if (dark) Color.parseColor("#F7EFE6") else Color.parseColor("#1C1611")

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(14), dp(10), dp(14), dp(14))
        }

        // Top bar: status + mode switch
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
        modeBtn = pillButton(modeLabel(), surface, ink, 12.5f) {
            val next = when (store.str("mode")) {
                "polish" -> "write"
                "write" -> "translate"
                else -> "polish"
            }
            store.put("mode", next)
            modeBtn?.text = modeLabel()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(34))
        }
        topRow.addView(statusView)
        topRow.addView(modeBtn)
        root.addView(topRow)

        // Center container switching between larger Glowing Orange Orb (idle/work) and compact Silk-Ribbon Pill (recording)
        val stage = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(88)
            ).apply { topMargin = dp(8) }
        }

        // Idle / Working row: spacer | Larger 76dp Glowing Orange Orb | Backspace
        idleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        val leftSpacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(54))
        }
        val orbWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        orbView = OrbMicView(this).apply {
            contentDescription = "Tap to speak"
            layoutParams = FrameLayout.LayoutParams(dp(76), dp(76), Gravity.CENTER)
            setOnClickListener {
                if (!busy && !recording) startRecording()
            }
        }
        orbWrap.addView(orbView)

        val bkspBtn = pillButton("⌫", surface, ink, 16f) {
            currentInputConnection?.deleteSurroundingText(1, 0)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(48))
        }
        idleRow?.addView(leftSpacer)
        idleRow?.addView(orbWrap)
        idleRow?.addView(bkspBtn)
        stage.addView(idleRow)

        // Recording pill: compact height (52dp), same sleek waveform height (44dp)
        recPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#140A04"))
                cornerRadius = dp(26).toFloat()
                setStroke(dp(1), Color.parseColor("#55FF8A1F"))
            }
            setPadding(dp(6), dp(4), dp(6), dp(4))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(52),
                Gravity.CENTER
            )
        }
        val cancelBtn = circleButton("✕", Color.parseColor("#2B231D"), Color.WHITE) {
            cancelRecording()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        }
        waveView = SilkWaveView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                marginStart = dp(6)
                marginEnd = dp(6)
            }
        }
        val doneBtn = circleButton("✓", Color.parseColor("#FF7A14"), Color.WHITE) {
            stopAndDictate()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        }
        recPill?.addView(cancelBtn)
        recPill?.addView(waveView)
        recPill?.addView(doneBtn)
        stage.addView(recPill)
        root.addView(stage)

        // Bottom row: Switch Keyboard | Space | Enter
        val botRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        val switchBtn = pillButton("🌐 Keyboard", surface, ink, 13.5f) {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            if (!switchToPreviousInputMethod()) {
                imm.showInputMethodPicker()
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginEnd = dp(6) }
        }
        val spaceBtn = pillButton("Space", surface, ink, 13.5f) {
            currentInputConnection?.commitText(" ", 1)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1.4f).apply { marginEnd = dp(6) }
        }
        val enterBtn = pillButton("↵ Enter", surface, ink, 13.5f) {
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
        Beep.play(this, true)
        idleRow?.visibility = View.GONE
        recPill?.visibility = View.VISIBLE
        waveView?.startAnim()
        statusView?.text = "Listening… tap ✓ to type"
        h.removeCallbacks(levelRun)
        h.post(levelRun)
    }

    private fun cancelRecording() {
        if (!recording) return
        recording = false
        h.removeCallbacks(levelRun)
        waveView?.stopAnim()
        recorder.cancel()
        resetUi("Cancelled")
    }

    private fun stopAndDictate() {
        if (!recording) return
        recording = false
        h.removeCallbacks(levelRun)
        waveView?.stopAnim()
        val file = recorder.stop()
        Beep.play(this, false)
        if (file == null) {
            resetUi("Too short — speak a bit longer.")
            return
        }
        busy = true
        recPill?.visibility = View.GONE
        idleRow?.visibility = View.VISIBLE
        orbView?.setWorking(true)
        statusView?.text = "Writing it down…"
        Engine.submit(
            applicationContext,
            file,
            onStatus = { msg -> h.post { statusView?.text = msg } },
            onDone = { ok, text, _ ->
                h.post {
                    busy = false
                    orbView?.setWorking(false)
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
        recPill?.visibility = View.GONE
        idleRow?.visibility = View.VISIBLE
        orbView?.setWorking(false)
        statusView?.text = msg
    }

    private fun pillButton(label: String, bgColor: Int, textColor: Int, sp: Float, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(12), dp(4), dp(12), dp(4))
            setOnClickListener { onClick() }
        }

    private fun circleButton(label: String, bgColor: Int, textColor: Int, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(bgColor)
            }
            setPadding(0, 0, 0, 0)
            setOnClickListener { onClick() }
        }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    override fun onDestroy() {
        h.removeCallbacks(levelRun)
        waveView?.stopAnim()
        if (recording) recorder.cancel()
        super.onDestroy()
    }

    /** Larger glowing orange particle orb mic button for the keyboard. */
    private class OrbMicView(ctx: Context) : View(ctx) {
        private val pBg = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pDot = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        private val pRim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val path = Path()
        private var phase = 0f
        private var spin = 0f
        private var lastT = 0L
        private var working = false

        fun setWorking(w: Boolean) {
            working = w
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val now = SystemClock.uptimeMillis()
            val dt = if (lastT == 0L) 0.016f else min(0.05f, (now - lastT) / 1000f)
            lastT = now
            phase += dt * (if (working) 5.0f else 1.8f)
            spin += dt * 4.4f

            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w / 2f
            val cy = h / 2f
            val r = min(w, h) * 0.45f

            pBg.shader = RadialGradient(
                cx, cy * 0.8f, r * 0.95f,
                intArrayOf(Color.parseColor("#471E05"), Color.parseColor("#170802"), Color.parseColor("#0B0401")),
                floatArrayOf(0f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, r, pBg)

            canvas.save()
            path.reset()
            path.addCircle(cx, cy, r - 2f, Path.Direction.CW)
            canvas.clipPath(path)

            val rows = 7
            val cols = 18
            for (row in 0 until rows) {
                val off = (row - (rows - 1) / 2f) / ((rows - 1) / 2f)
                for (col in 0 until cols) {
                    val u = col / (cols - 1f)
                    val x = cx - r + u * 2f * r
                    val amp = r * 0.40f * sin(PI.toFloat() * u)
                    val y = cy + sin(u * PI.toFloat() * 2f + phase + off * 0.85f) * amp * (1f - abs(off) * 0.35f) + off * r * 0.14f
                    val alpha = ((0.26f + 0.58f * sin(PI.toFloat() * u)) * (1f - abs(off) * 0.5f) * 255f).toInt().coerceIn(0, 255)
                    val green = (145 + (65 * (1f - abs(off))).toInt()).coerceIn(0, 255)
                    pDot.color = Color.argb(alpha, 255, green, 55)
                    canvas.drawCircle(x, y, max(1.2f, w * 0.011f * (1.2f - abs(off) * 0.45f)), pDot)
                }
            }

            pLine.color = Color.parseColor("#FFD29A")
            pLine.strokeWidth = max(1.5f, w * 0.016f)
            path.reset()
            for (i in 0..44) {
                val u = i / 44f
                val x = cx - r + u * 2f * r
                val y = cy + sin(u * PI.toFloat() * 2f + phase) * r * 0.40f * sin(PI.toFloat() * u)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, pLine)
            canvas.restore()

            pRim.color = Color.argb(225, 255, 148, 45)
            pRim.strokeWidth = max(1.5f, w * 0.018f)
            canvas.drawCircle(cx, cy, r - 1f, pRim)

            if (working) {
                pRim.color = Color.parseColor("#FFF1DC")
                pRim.strokeWidth = max(2.2f, w * 0.028f)
                val deg = (spin * 180f / PI.toFloat()) % 360f
                canvas.drawArc(cx - r + 1f, cy - r + 1f, cx + r - 1f, cy + r - 1f, deg, 100f, false, pRim)
            }
            postInvalidateOnAnimation()
        }
    }

    /**
     * Compact luminous orange silk-ribbon mesh waveform with adaptive dB noise-floor normalizer.
     * Renders overlapping translucent sinusoidal ribbons, harmonic mesh filaments, and a glowing core.
     */
    private class SilkWaveView(ctx: Context) : View(ctx) {
        private val pRibbon = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        private val pMesh = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val pCore = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        private val pathTop = Path()
        private val pathBot = Path()
        private var running = false
        private var level = 0.14f
        private var noiseFloorDB = -55.0
        private var peakCeilingDB = -37.0
        private var startMs = 0L

        fun startAnim() {
            running = true
            level = 0.16f
            noiseFloorDB = -55.0
            peakCeilingDB = -37.0
            startMs = SystemClock.uptimeMillis()
            postInvalidateOnAnimation()
        }

        fun stopAnim() {
            running = false
        }

        fun pushLevel(rawRms: Float) {
            val rms = max(rawRms.toDouble(), 0.00001)
            val levelDB = 20.0 * log10(rms)
            val cl = min(levelDB, peakCeilingDB - 18.0)
            if (cl <= noiseFloorDB) noiseFloorDB += (cl - noiseFloorDB) * 0.12
            else if (cl <= noiseFloorDB + 4.0) noiseFloorDB += (cl - noiseFloorDB) * 0.02
            val minCeil = noiseFloorDB + 18.0
            peakCeilingDB = if (levelDB >= peakCeilingDB) {
                peakCeilingDB + (levelDB - peakCeilingDB) * 0.55
            } else {
                peakCeilingDB + (max(levelDB, minCeil) - peakCeilingDB) * 0.04
            }
            peakCeilingDB = max(peakCeilingDB, minCeil)
            val span = max((peakCeilingDB + 8.0) - noiseFloorDB, 26.0)
            var norm = ((levelDB - noiseFloorDB) / span).coerceIn(0.0, 1.0)
            val active = levelDB >= noiseFloorDB + 3.0
            if (norm < 0.06 && !active) norm = 0.0
            else if (active) norm = max(norm, 0.14)
            val target = norm.toFloat()
            level += (target - level) * (if (target > level) 0.45f else 0.14f)
        }

        private fun waveY(u: Float, t: Float, freq: Float, speed: Float, phaseOff: Float, amp: Float): Float {
            val env = sin(PI.toFloat() * u).pow(1.35f)
            val w1 = sin(u * PI.toFloat() * freq + t * speed + phaseOff)
            val w2 = 0.45f * sin(u * PI.toFloat() * (freq * 1.8f) - t * (speed * 0.72f) + phaseOff * 1.4f)
            val w3 = 0.22f * cos(u * PI.toFloat() * (freq * 2.7f) + t * (speed * 1.25f))
            return env * amp * (w1 + w2 + w3) * 0.65f
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 2f || h <= 2f) return
            val cy = h / 2f
            val t = (SystemClock.uptimeMillis() - startMs) / 1000f
            val energy = max(0.18f, level)
            val maxAmp = (h * 0.42f) * (0.28f + 0.72f * energy)
            val steps = 54

            // 5 overlapping luminous orange silk ribbons + vertical mesh strands
            val freqs = floatArrayOf(2.4f, 3.2f, 4.1f, 2.9f, 5.0f)
            val speeds = floatArrayOf(2.6f, -3.1f, 3.8f, -2.2f, 4.4f)
            val phases = floatArrayOf(0f, 1.1f, 2.3f, 3.7f, 4.9f)
            val scales = floatArrayOf(1.0f, 0.86f, 0.72f, 0.94f, 0.58f)
            val colors = intArrayOf(
                Color.argb(120, 232, 93, 4),
                Color.argb(155, 255, 138, 31),
                Color.argb(185, 255, 194, 122),
                Color.argb(135, 255, 118, 20),
                Color.argb(215, 255, 240, 212)
            )

            // Fine vertical harmonic silk mesh between primary upper & lower envelopes
            pMesh.color = Color.argb(58, 255, 168, 72)
            pMesh.strokeWidth = max(1f, resources.displayMetrics.density * 0.7f)
            for (i in 1 until steps step 2) {
                val u = i / steps.toFloat()
                val x = u * w
                val yA = cy + waveY(u, t, freqs[0], speeds[0], phases[0], maxAmp)
                val yB = cy - waveY(u, t, freqs[1], speeds[1], phases[1], maxAmp * 0.9f)
                canvas.drawLine(x, yA, x, yB, pMesh)
            }

            // Layered glowing silk ribbons
            for (r in freqs.indices) {
                pathTop.reset()
                pathBot.reset()
                val amp = maxAmp * scales[r]
                for (i in 0..steps) {
                    val u = i / steps.toFloat()
                    val x = u * w
                    val dy = waveY(u, t, freqs[r], speeds[r], phases[r], amp)
                    if (i == 0) {
                        pathTop.moveTo(x, cy + dy)
                        pathBot.moveTo(x, cy - dy * 0.85f)
                    } else {
                        pathTop.lineTo(x, cy + dy)
                        pathBot.lineTo(x, cy - dy * 0.85f)
                    }
                }
                pRibbon.color = colors[r]
                pRibbon.strokeWidth = max(1.2f, resources.displayMetrics.density * (if (r == 4) 1.35f else 1.05f))
                canvas.drawPath(pathTop, pRibbon)
                pRibbon.alpha = (pRibbon.alpha * 0.65f).toInt()
                canvas.drawPath(pathBot, pRibbon)
            }

            // Hot glowing center axis
            pCore.shader = LinearGradient(
                0f, cy, w, cy,
                intArrayOf(Color.TRANSPARENT, Color.argb(175, 255, 165, 65), Color.argb(235, 255, 244, 223), Color.argb(175, 255, 165, 65), Color.TRANSPARENT),
                floatArrayOf(0f, 0.22f, 0.5f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
            pCore.strokeWidth = max(1.4f, resources.displayMetrics.density * 1.2f)
            canvas.drawLine(0f, cy, w, cy, pCore)

            if (running) postInvalidateOnAnimation()
        }
    }
}
