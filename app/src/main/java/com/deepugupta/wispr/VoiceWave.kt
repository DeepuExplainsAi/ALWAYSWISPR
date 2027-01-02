/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Fine orange mesh wave driven by the voice: flat and still in silence. Same maths as desktop/ui/bubble.html. */
class VoiceWave {
    private var tint = 0
    fun tint(color: Int) { tint = color }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()
    private var floorDb = -50f
    private var level = 0f
    private var phase = 0f

    fun reset() { floorDb = -50f; level = 0f; phase = 0f }

    /** [amplitude] is 0..1, about 25 times a second. The quietest recent sound is the room noise. */
    fun push(amplitude: Float) {
        var target = 0f
        if (amplitude > 0f) { // a recorder that is still starting reports 0, which is not the room
            val db = 20f * log10(amplitude)
            floorDb = min(min(db, floorDb + 0.1f), -30f)
            target = sqrt(((db - max(floorDb, -55f) - 6f) / 24f).coerceIn(0f, 1f))
        }
        level += (target - level) * if (target > level) 0.5f else 0.2f
        if (level < 0.02f) level = 0f
        if (level > 0f) phase += 0.12f + 0.2f * level
    }

    fun draw(c: Canvas, left: Float, width: Float, cy: Float, height: Float) {
        paint.strokeWidth = height / 45f
        for (i in 0 until STRANDS) {
            val k = i / (STRANDS - 1f)
            path.reset()
            for (n in 0..POINTS) {
                val x = n / POINTS.toFloat()
                val env = sin(PI.toFloat() * x).coerceAtLeast(0f).pow(1.3f) /* float PI overshoots: a negative here is NaN and Android drops the whole path */ * (0.65f + 0.35f * sin(14f * x - 0.7f * phase))
                val wave = 0.65f * sin(19f * x - phase + 3.6f * k) + 0.35f * sin(31f * x + 0.6f * phase + 6f * k)
                val y = cy + height * 0.6f * level * env * wave * (0.45f + 0.55f * k)
                if (n == 0) path.moveTo(left, y) else path.lineTo(left + width * x, y)
            }
            // deep to theme orange (#E85D04 to #FF8A1F): no backdrop, so it must read on white and black
            paint.color = Color.argb(120 + (125 * k).toInt(), 232 + (23 * k).toInt(), 93 + (45 * k).toInt(), 4 + (27 * k).toInt())
            if (tint != 0) paint.color = tint and 0x00FFFFFF or ((120 + (125 * k).toInt()) shl 24)
            c.drawPath(path, paint)
        }
    }

    private companion object { const val STRANDS = 12; const val POINTS = 64 }
}
