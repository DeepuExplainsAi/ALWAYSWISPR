package com.deepugupta.wispr

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import java.text.BreakIterator

/** Length of the last [n] words of [before], with the spaces that follow them. */
fun wordsBack(before: String, n: Int): Int {
    var i = before.length
    repeat(n) {
        while (i > 0 && before[i - 1].isWhitespace()) i--
        while (i > 0 && !before[i - 1].isWhitespace()) i--
    }
    return before.length - i
}

/** Length of the last [n] characters of [before]; an emoji or a Hindi syllable is never split. */
fun charsBack(before: String, n: Int): Int {
    val it = BreakIterator.getCharacterInstance().apply { setText(before) }
    var i = it.last()
    repeat(n) { if (i > 0) i = it.previous() }
    return before.length - i
}

/**
 * Gboard-like delete: tap = one character, hold = repeat (whole words after a while),
 * swipe left = select one more character per step, swipe back right = fewer, lift = delete them.
 */
class DeleteKey(
    private val one: () -> Unit,
    private val before: () -> String,
    private val cut: (Int) -> Unit,
    private val preview: (Int?) -> Unit
) : View.OnTouchListener {
    private val h = Handler(Looper.getMainLooper())
    private var downX = 0f
    private var repeats = 0
    private var swiping = false
    private var text = ""
    private var length = 0
    private val tick = object : Runnable {
        override fun run() {
            repeats++
            if (repeats <= CHARS) one() else cut(wordsBack(before(), 1))
            h.postDelayed(this, if (repeats < CHARS) 55L else 150L)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(v: View, e: MotionEvent): Boolean {
        val step = 10 * v.resources.displayMetrics.density // per character, so exactly the wanted part gets selected
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                stop()
                downX = e.rawX; repeats = 0; swiping = false; length = 0
                v.isPressed = true
                v.press(true)
                h.postDelayed(tick, 380)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = downX - e.rawX
                if (!swiping && repeats == 0 && dx > step * 2) { stop(); swiping = true; text = before() }
                if (swiping) {
                    length = charsBack(text, (dx / step).toInt().coerceAtLeast(0))
                    preview(length)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                stop()
                v.isPressed = false
                v.press(false)
                if (swiping) preview(null)   // cursor back first, then delete
                if (e.actionMasked == MotionEvent.ACTION_UP) {
                    if (swiping) cut(length) else if (repeats == 0) one()
                }
            }
        }
        return true
    }

    fun stop() = h.removeCallbacks(tick)

    private companion object { const val CHARS = 18 }
}
