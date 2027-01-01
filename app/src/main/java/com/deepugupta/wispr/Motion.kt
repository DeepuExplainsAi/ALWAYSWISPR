// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
package com.deepugupta.wispr

import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

/** The app's few movements: windows rise in and sink out, buttons give a little under the finger. */

private fun View.rise() = 28f * resources.displayMetrics.density

fun View.popIn(from: Float = 0f, end: Runnable? = null) {
    animate().cancel()
    alpha = from; translationY = rise(); scaleX = 0.95f; scaleY = 0.95f
    animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(DecelerateInterpolator(1.8f)).withEndAction(end)
}

fun View.popOut(end: () -> Unit) {
    animate().cancel()
    animate().alpha(0f).translationY(rise()).scaleX(0.95f).scaleY(0.95f).setDuration(170).setInterpolator(AccelerateInterpolator()).withEndAction(end)
}

fun View.press(down: Boolean) {
    if (down) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    val to = if (down) 0.91f else 1f
    animate().scaleX(to).scaleY(to).setDuration(if (down) 70 else 220)
        .setInterpolator(if (down) DecelerateInterpolator() else OvershootInterpolator(3f))
}

/** Press movement for an ordinary button; its click still works as usual. */
@Suppress("ClickableViewAccessibility")
fun <T : View> T.pressable(): T = apply {
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> v.press(true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.press(false)
        }
        false
    }
}
