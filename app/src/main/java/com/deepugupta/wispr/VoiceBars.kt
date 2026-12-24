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
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/** Orange bars that move only with the voice: each new reading enters on the right, silence is a row of dots. */
class VoiceBars {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF8A1F"); strokeCap = Paint.Cap.ROUND }
    private val levels = FloatArray(18)
    private var floorDb = -50f

    fun reset() { levels.fill(0f); floorDb = -50f }

    /** [amplitude] is 0..1. The quietest recent sound is the room noise; only what is louder moves a bar. */
    fun push(amplitude: Float) {
        val db = 20f * log10(max(amplitude, 0.00001f))
        floorDb = min(min(db, floorDb + 0.1f), -30f)
        levels.copyInto(levels, 0, 1)
        levels[levels.size - 1] = ((db - max(floorDb, -55f) - 6f) / 28f).coerceIn(0f, 1f)
    }

    fun draw(c: Canvas, left: Float, width: Float, cy: Float, height: Float) {
        val step = width / levels.size
        paint.strokeWidth = step * 0.5f
        levels.forEachIndexed { i, v ->
            val x = left + step * (i + 0.5f)
            val half = v * (height - paint.strokeWidth) / 2f + 0.1f
            c.drawLine(x, cy - half, x, cy + half, paint)
        }
    }
}
