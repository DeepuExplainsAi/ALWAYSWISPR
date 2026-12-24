/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Floating Wispr Orb & compact luminous orange 3D silk-ribbon recording pill:
 *  - Idle: 56dp glowing dark-glass orange particle orb.
 *  - Recording: compact 176x42dp dark pill [X] [voice bars] [✓].
 *  - Writing: orbiting luminous amber arc around the orb.
 */
class BubbleView(ctx: Context) : View(ctx) {

    enum class Mode { IDLE, REC, WORK, RETRY, PASTE }
    enum class Zone { ORB, CANCEL, WAVE, DONE }

    private val dp = resources.displayMetrics.density
    private fun d(v: Float) = v * dp

    var mode: Mode = Mode.IDLE
        private set
    private var expanded = false
    private var reveal = 1f
    private var revealAnim: ValueAnimator? = null
    private var phase = 0f
    private var lastT = 0L
    private val bars = VoiceBars()

    // Larger 56dp Orb, compact 176x42dp waveform pill
    private val orbBox get() = d(56f)
    private val pillW get() = d(140f)
    private val pillH get() = d(36f)

    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val rect = RectF()
    private var shaderKey = ""

    private val retryIcon = ctx.getDrawable(R.drawable.ic_b_retry)?.mutate()?.apply { setTint(Color.WHITE) }
    private val pasteIcon = ctx.getDrawable(R.drawable.ic_b_paste)?.mutate()?.apply { setTint(Color.WHITE) }

    init {
        contentDescription = "Start Wispr dictation"
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastT = SystemClock.uptimeMillis()
        postInvalidateOnAnimation()
    }

    fun setMode(m: Mode) {
        if (mode == m) return
        val wasExp = expanded
        mode = m
        expanded = m == Mode.REC
        if (expanded) {
            bars.reset()
        }
        contentDescription = when (m) {
            Mode.IDLE -> "Start Wispr dictation"
            Mode.REC -> "Recording: tap X to cancel or checkmark to finish"
            Mode.WORK -> "Writing down your speech"
            Mode.RETRY -> "Tap to retry failed dictation"
            Mode.PASTE -> "Tap to paste into text box"
        }
        if (wasExp != expanded) {
            requestLayout()
            revealAnim?.cancel()
            revealAnim = ValueAnimator.ofFloat(0.84f, 1f).apply {
                duration = 170
                interpolator = DecelerateInterpolator()
                addUpdateListener { reveal = it.animatedValue as Float; invalidate() }
                start()
            }
        }
        invalidate()
    }

    fun pushLevel(amplitude: Float) {
        bars.push(amplitude)
        invalidate()
    }

    fun zoneAt(x: Float): Zone {
        if (!expanded) return Zone.ORB
        val w = width.toFloat()
        val end = d(36f)
        return when {
            x <= end -> Zone.CANCEL
            x >= w - end -> Zone.DONE
            else -> Zone.WAVE
        }
    }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = if (expanded) pillW.toInt() else orbBox.toInt()
        val h = if (expanded) pillH.toInt() else orbBox.toInt()
        setMeasuredDimension(w, h)
    }

    private fun ensureOrbShaders(cx: Float, cy: Float, r: Float) {
        val key = "${cx.toInt()}_${cy.toInt()}_${r.toInt()}_${mode.ordinal}"
        if (shaderKey == key) return
        shaderKey = key
        glow.shader = RadialGradient(
            cx, cy, r * 1.48f,
            intArrayOf(Color.argb(120, 255, 132, 24), Color.argb(44, 232, 93, 4), Color.TRANSPARENT),
            floatArrayOf(0.35f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        body.shader = RadialGradient(
            cx, cy * 0.8f, r * 0.96f,
            intArrayOf(Color.parseColor("#471E05"), Color.parseColor("#170802"), Color.parseColor("#0B0401")),
            floatArrayOf(0f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = if (lastT == 0L) 0.016f else min(0.05f, (now - lastT) / 1000f)
        lastT = now
        phase += dt * (if (mode == Mode.WORK) 5.2f else 1.8f)

        if (expanded) drawPill(c) else drawOrb(c)

        if (isAttachedToWindow && !expanded) postInvalidateOnAnimation()
    }

    private fun drawOrb(c: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) * 0.38f * reveal
        ensureOrbShaders(cx, cy, r)

        c.drawCircle(cx, cy, r * 1.42f, glow)
        c.drawCircle(cx, cy, r, body)

        when (mode) {
            Mode.RETRY, Mode.PASTE -> {
                val icon = if (mode == Mode.RETRY) retryIcon else pasteIcon
                val s = (r * 0.9f).toInt()
                icon?.setBounds((cx - s / 2).toInt(), (cy - s / 2).toInt(), (cx + s / 2).toInt(), (cy + s / 2).toInt())
                icon?.draw(c)
            }
            else -> {
                c.save()
                path.reset()
                path.addCircle(cx, cy, r - 1.5f, Path.Direction.CW)
                c.clipPath(path)
                val rows = 7
                val cols = 18
                for (row in 0 until rows) {
                    val off = (row - (rows - 1) / 2f) / ((rows - 1) / 2f)
                    for (col in 0 until cols) {
                        val u = col / (cols - 1f)
                        val x = cx - r + u * 2f * r
                        val amp = r * 0.40f * sin(PI.toFloat() * u)
                        val y = cy + sin(u * PI.toFloat() * 2f + phase + off * 0.85f) * amp * (1f - abs(off) * 0.35f) + off * r * 0.14f
                        val a = ((0.26f + 0.58f * sin(PI.toFloat() * u)) * (1f - abs(off) * 0.5f) * 255f).toInt().coerceIn(0, 255)
                        val g = (145 + (65 * (1f - abs(off))).toInt()).coerceIn(0, 255)
                        dot.color = Color.argb(a, 255, g, 55)
                        c.drawCircle(x, y, max(1.1f, r * 0.025f * (1.2f - abs(off) * 0.45f)), dot)
                    }
                }
                line.color = Color.parseColor("#FFD29A")
                line.strokeWidth = max(1.2f, r * 0.038f)
                path.reset()
                for (i in 0..40) {
                    val u = i / 40f
                    val x = cx - r + u * 2f * r
                    val y = cy + sin(u * PI.toFloat() * 2f + phase) * r * 0.40f * sin(PI.toFloat() * u)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                c.drawPath(path, line)
                c.restore()
            }
        }

        rim.color = if (mode == Mode.RETRY) Color.parseColor("#FF5C5C") else Color.argb(225, 255, 148, 45)
        rim.strokeWidth = d(1.3f)
        c.drawCircle(cx, cy, r - d(0.6f), rim)

        if (mode == Mode.WORK) {
            arc.color = Color.parseColor("#FFF1DC")
            arc.strokeWidth = d(2.2f)
            val deg = (phase * 57.3f * 1.4f) % 360f
            rect.set(cx - r, cy - r, cx + r, cy + r)
            c.drawArc(rect, deg, 100f, false, arc)
        }
    }

    private fun drawPill(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = d(2f)
        val rad = (h - pad * 2) / 2f

        // solid black pill so the white wave is visible over any app
        fill.color = Color.parseColor("#F2170802")
        c.drawRoundRect(pad, pad, w - pad, h - pad, rad, rad, fill)
        rim.color = Color.argb(150, 255, 138, 31)
        rim.strokeWidth = d(1f)
        c.drawRoundRect(pad, pad, w - pad, h - pad, rad, rad, rim)

        // Left Cancel button [✕]
        val br = d(12f)
        val lx = pad + d(4f) + br
        val cy = h / 2f
        fill.color = Color.parseColor("#2B231D")
        c.drawCircle(lx, cy, br, fill)
        stroke.color = Color.WHITE
        stroke.strokeWidth = d(1.7f)
        val xs = d(4.5f)
        c.drawLine(lx - xs, cy - xs, lx + xs, cy + xs, stroke)
        c.drawLine(lx + xs, cy - xs, lx - xs, cy + xs, stroke)

        // Right Done button [✓]
        val rx = w - pad - d(4f) - br
        fill.shader = LinearGradient(rx, cy - br, rx, cy + br, Color.parseColor("#FF9A3D"), Color.parseColor("#E85D04"), Shader.TileMode.CLAMP)
        c.drawCircle(rx, cy, br, fill)
        fill.shader = null
        path.reset()
        path.moveTo(rx - d(5f), cy + d(0.3f))
        path.lineTo(rx - d(1.5f), cy + d(3.8f))
        path.lineTo(rx + d(5.2f), cy - d(3.6f))
        stroke.color = Color.WHITE
        stroke.strokeWidth = d(2f)
        c.drawPath(path, stroke)

        // Center 22-strand additive luminous orange 3D silk-mesh waveform
        val wl = lx + br + d(6f)
        val wr = rx - br - d(6f)
        val ww = max(10f, wr - wl)
        bars.draw(c, wl, ww, cy, h - d(12f))
    }
}
