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
import kotlin.math.pow
import kotlin.math.sin

/** Three ribbons of thin white strands; each strand is slightly shifted, which gives the mesh look. */
object SilkWave {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()
    private val ribbons = arrayOf(7f to 3.0f, 11f to -3.8f, 16f to 4.6f)
    private const val STEPS = 64

    fun draw(c: Canvas, left: Float, width: Float, cy: Float, height: Float, t: Float, level: Float, density: Float) {
        paint.strokeWidth = 0.7f * density
        val amp = height * 0.48f * (0.3f + 0.7f * level)
        ribbons.forEachIndexed { k, (freq, speed) ->
            for (j in 0 until 10) {
                val f = j / 9f
                paint.color = Color.argb((255 * (0.18f + 0.5f * f)).toInt(), 255, 255, 255)
                path.rewind()
                for (i in 0..STEPS) {
                    val u = i / STEPS.toFloat()
                    val env = sin(PI.toFloat() * u).coerceAtLeast(0f).pow(0.7f)
                    val wave = sin(u * freq + t * speed + f * 1.4f + k * 2) * (0.65f + 0.35f * sin(u * 5.3f - t * 2 + k + f))
                    val y = cy + env * amp * (0.25f + 0.75f * f) * wave
                    if (i == 0) path.moveTo(left, y) else path.lineTo(left + u * width, y)
                }
                c.drawPath(path, paint)
            }
        }
    }
}
