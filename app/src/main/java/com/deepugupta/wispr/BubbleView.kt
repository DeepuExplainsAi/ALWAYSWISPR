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
import android.view.animation.PathInterpolator
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Floating Wispr Orb & compact luminous orange 3D silk-ribbon recording pill:
 *  - Idle: 56dp orange orb with three white waves.
 *  - Recording: 176x46dp transparent bar [X] [voice wave] [✓].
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
    private val wave = VoiceWave()

    // 56dp orb, 176x46dp recording pill; the Advanced keyboard resizes both to sit in its top strip
    var orbDp = 56f
    var pillDp = 176f
    var pillHeightDp = 46f
    /** When set, the resting orb keeps its waves but wears these colours. */
    var restFill = 0
    var restInk = 0
    /** The recording pill's colours; the Advanced keyboard swaps Wispr orange for its own. */
    var pillAccent = 0xFFF26A0A.toInt()
    var pillOnAccent = Color.WHITE
    var pillQuiet = 0x3CFF8A1F
    var pillCross = 0xFFF26A0A.toInt()
    /** 0 keeps the wave orange. */
    var waveTint = 0
        set(v) { field = v; wave.tint(v) }
    private val orbBox get() = d(orbDp)
    private val pillW get() = d(pillDp)
    private val pillH get() = d(pillHeightDp)

    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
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
        contentDescription = "Start Always Wispr dictation"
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
            wave.reset()
        }
        contentDescription = when (m) {
            Mode.IDLE -> "Start Always Wispr dictation"
            Mode.REC -> "Recording: tap X to cancel or checkmark to finish"
            Mode.WORK -> "Writing down your speech"
            Mode.RETRY -> "Tap to retry failed dictation"
            Mode.PASTE -> "Tap to paste into text box"
        }
        if (wasExp != expanded) {
            requestLayout()
            revealAnim?.cancel()
            // the pill spreads out from the orb; the orb pops back when it closes
            reveal = 1f
            if (isAttachedToWindow) revealAnim = ValueAnimator.ofFloat(if (expanded) 0f else 0.5f, 1f).apply {
                duration = 350
                interpolator = PathInterpolator(0.2f, 0f, 0f, 1f) // quick start, long soft landing
                addUpdateListener { reveal = it.animatedValue as Float; invalidate() }
                start()
            }
        }
        invalidate()
    }

    fun pushLevel(amplitude: Float) {
        wave.push(amplitude)
        invalidate()
    }

    fun zoneAt(x: Float): Zone {
        if (!expanded) return Zone.ORB
        val w = width.toFloat()
        val end = d(48f)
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
        body.shader = LinearGradient(
            cx - r * 0.6f, cy - r, cx + r * 0.6f, cy + r,
            intArrayOf(Color.parseColor("#FF9A2E"), Color.parseColor("#F4610A"), Color.parseColor("#D64500")),
            null, Shader.TileMode.CLAMP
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

        val rest = (mode == Mode.IDLE || mode == Mode.WORK) && restFill != 0
        if (rest) fill.color = restFill
        c.drawCircle(cx, cy, r, if (rest) fill else body)
        val ink = if (rest) restInk else Color.WHITE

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
                // Three waves: a bright front one and two soft echoes behind it
                for (k in 2 downTo 0) {
                    line.color = ink and 0x00FFFFFF or ((255 - k * 85) shl 24)
                    line.strokeWidth = r * (0.09f - k * 0.025f)
                    path.reset()
                    for (i in 0..40) {
                        val u = i / 40f
                        val x = cx - r * 0.72f + u * r * 1.44f
                        val y = cy + sin(u * PI.toFloat() * 2f + phase + k * 0.9f) * r * (0.34f - k * 0.04f) * sin(PI.toFloat() * u)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    c.drawPath(path, line)
                }
                c.restore()
            }
        }

        rim.color = if (mode == Mode.RETRY) Color.parseColor("#FF5C5C") else Color.argb(110, 255, 255, 255)
        rim.strokeWidth = d(1.3f)
        c.drawCircle(cx, cy, r - d(0.6f), rim)

        if (mode == Mode.WORK) {
            arc.color = if (rest) restInk else Color.parseColor("#FFF1DC")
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

        // Cancel is quiet, done is solid; both spread out from the middle while the pill opens
        val open = reveal.coerceAtLeast(0f)
        val br = d(15f) * min(1f, 0.4f + 0.6f * open)
        val cx = w / 2f
        val cy = h / 2f
        val half = (cx - pad - d(4f) - d(15f)) * open
        val lx = cx - half
        val rx = cx + half
        fill.color = pillQuiet
        c.drawCircle(lx, cy, br, fill)
        fill.color = pillAccent
        c.drawCircle(rx, cy, br, fill)
        stroke.color = pillCross
        stroke.strokeWidth = d(2.2f)
        val xs = d(4.6f) * min(1f, open)
        c.drawLine(lx - xs, cy - xs, lx + xs, cy + xs, stroke)
        c.drawLine(lx + xs, cy - xs, lx - xs, cy + xs, stroke)
        stroke.color = pillOnAccent
        path.reset()
        path.moveTo(rx - d(5.8f), cy + d(0.3f))
        path.lineTo(rx - d(1.7f), cy + d(4.3f))
        path.lineTo(rx + d(6f), cy - d(4f))
        c.drawPath(path, stroke)

        // Center orange mesh wave
        val wl = lx + br + d(3f)
        val wr = rx - br - d(3f)
        if (wr - wl > d(10f)) wave.draw(c, wl, wr - wl, cy, h - d(8f))
    }
}
