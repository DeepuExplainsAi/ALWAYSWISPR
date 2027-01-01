// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
package com.deepugupta.wispr.kb

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import com.deepugupta.wispr.R
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/** Draws one layout of keys and turns touches into taps, long presses, cursor drags and glides. */
@SuppressLint("ViewConstructor")
class KeysView(ctx: Context, private val on: Listener) : View(ctx) {
    interface Listener {
        fun down(key: Key)
        fun tap(key: Key)
        fun cursor(steps: Int)
        /** False when no word fits, so the touch still counts as a tap. */
        fun glide(trace: List<Pair<Float, Float>>, keys: Map<Char, Pair<Float, Float>>, keyWidth: Float): Boolean
        /** Delete handles its own holding and swiping. */
        fun delete(action: Int, x: Float)
        fun spaceHeld()
    }

    class Colors(val key: Int, val special: Int, val ink: Int, val hint: Int, val accent: Int, val onAccent: Int, val popup: Int,
        /** An Enter that always has its own colour, as Gboard's blue one. */
        val enter: Int? = null, val onEnter: Int = 0)

    private val dp = resources.displayMetrics.density
    /** Menu entries are drawn like Gboard's: an icon in a circle with its name under it. */
    private val icons = mapOf(
        ":emoji" to R.drawable.kb_m_emoji, ":clip" to R.drawable.kb_m_clip, ":aiedit" to R.drawable.kb_m_aiedit, ":ai" to R.drawable.kb_m_ai,
        ":cursor" to R.drawable.kb_m_cursor, ":langs" to R.drawable.kb_m_langs, ":numrow" to R.drawable.kb_m_numrow, ":glide" to R.drawable.kb_m_glide,
        ":correct" to R.drawable.kb_m_correct, ":sound" to R.drawable.kb_m_sound, ":vibrate" to R.drawable.kb_m_vibrate, ":theme" to R.drawable.kb_m_theme,
        ":height" to R.drawable.kb_m_height, ":pill" to R.drawable.kb_m_pill, ":hand" to R.drawable.kb_m_hand, ":app" to R.drawable.kb_m_app,
        ":caps" to R.drawable.kb_m_caps, ":emojirow" to R.drawable.kb_m_emoji, ":suggest" to R.drawable.kb_m_suggest, ":shots" to R.drawable.kb_m_shots,
        ":asr" to R.drawable.kb_m_asr,
    ).mapValues { context.getDrawable(it.value)!!.mutate() }
    private val shiftIcon = context.getDrawable(R.drawable.kb_shift)!!.mutate()
    private val delIcon = context.getDrawable(R.drawable.kb_backspace)!!.mutate()
    private val enterIcon = context.getDrawable(R.drawable.kb_enter)!!.mutate()
    var rows: List<List<Key>> = emptyList()
        set(v) { field = v; cancelTouch(); requestLayout(); invalidate() }
    var colors = Colors(0, 0, 0, 0, 0, 0, 0)
    var rowHeight = 56f
    /** Height in rows, the same on every page so the keyboard never jumps. */
    var slots = 4
    var shifted = false
        set(v) { field = v; invalidate(); relabelled() }
    var caps = false
    /** Off: letters sit straight on the picture; only the space bar, ?123 and Enter keep a shape. */
    var borders = true
    /** On a photo: Gboard's pill space bar, quieter Shift and Delete. */
    var photo = false
    private var face = Typeface.DEFAULT
    private var scale = 1f
    /** The person's font, boldness and letter size (percent). */
    fun look(font: String, bold: Boolean, size: Int) {
        face = Typeface.create(font.ifEmpty { "sans-serif" }, if (bold) Typeface.BOLD else Typeface.NORMAL)
        scale = size.coerceIn(70, 130) / 100f
        invalidate()
    }
    /** The number pad: every key a pill, everything that is not a digit a shade lighter. */
    var numpad = false
    var searching = false
        set(v) { field = v; invalidate() }
    private val searchIcon = context.getDrawable(R.drawable.kb_search)!!.mutate()
    var glide = false

    private class Cell(val key: Key, val r: RectF)
    private var cells = emptyList<Cell>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trail = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()

    private var cell: Cell? = null
    private var pointer = -1
    private var downX = 0f
    private var downY = 0f
    private var cursorX = 0f
    private var cursorMode = false
    private val trace = ArrayList<Pair<Float, Float>>()
    private var gliding = false
    private var alts: List<String> = emptyList()
    private var altAt = 0
    private var altLeft = 0f
    private var altWidth = 0f

    private val hold = Runnable {
        val c = cell ?: return@Runnable
        when {
            c.key.id == Layouts.SPACE -> { cell = null; on.spaceHeld() }
            c.key.alt == Layouts.EMOJI -> { cell = null; on.tap(Key(Layouts.EMOJI)) }
            c.key.alt.isNotEmpty() -> {
                alts = c.key.alt.map { it.toString() }
                altAt = 0
                altWidth = minOf(40f * dp, width.toFloat() / alts.size)
                altLeft = (c.r.centerX() - altWidth / 2).coerceIn(0f, max(0f, width - alts.size * altWidth))
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            }
        }
        invalidate()
    }

    /** Screen readers and UI tests keep the old keys unless told that the children changed, not just this view. */
    private fun relabelled() {
        if (context.getSystemService(AccessibilityManager::class.java)?.isEnabled != true) return
        @Suppress("DEPRECATION")
        val e = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        e.contentChangeTypes = AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE
        sendAccessibilityEventUnchecked(e)
    }

    override fun onMeasure(w: Int, h: Int) =
        setMeasuredDimension(MeasureSpec.getSize(w), (slots * rowHeight * dp).toInt())

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = place()
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = place()

    private fun place() {
        if (rows.isEmpty() || width == 0) return
        // the widest row sets the key size; shorter rows are centred
        val units = rows.maxOf { r -> r.sumOf { it.w.toDouble() } }.toFloat()
        val unit = width / units
        // measured on Gboard: the number row is a little shorter, the space bar row a little taller
        val tall = rows.mapIndexed { y, r ->
            if (y == 0 && r.all { it.id.length == 1 && it.id[0].isDigit() }) 0.94f else if (y == rows.lastIndex) 1.06f else 1f
        }
        val h = height / tall.sum()
        var top = 0f
        cells = rows.flatMapIndexed { y, row ->
            var x = (width - row.sumOf { it.w.toDouble() }.toFloat() * unit) / 2
            val from = top
            top += tall[y] * h
            row.map { k -> Cell(k, RectF(x, from, x + k.w * unit, top)).also { x += k.w * unit } }
        }
        relabelled()
    }

    private fun at(x: Float, y: Float): Cell? = cells.minByOrNull {
        val dx = max(0f, max(it.r.left - x, x - it.r.right))
        val dy = max(0f, max(it.r.top - y, y - it.r.bottom))
        dx * dx + dy * dy
    }

    private fun shownLabel(k: Key) = if (k.id.length == 1 && shifted) k.label.uppercase() else k.label

    override fun onDraw(c: Canvas) {
        val gapX = 3f * dp
        val gapY = 4.5f * dp
        val round = 7f * dp
        paint.textAlign = Paint.Align.CENTER
        for (s in cells) {
            val k = s.key
            val special = numpad && k.id != Layouts.ENTER && !(k.id.length == 1 && k.id[0].isDigit()) || k.action && k.id != Layouts.SPACE || k.alt == Layouts.EMOJI || k.alt.startsWith(".,")
            val accent = k.on || (k.id == Layouts.SHIFT && caps)
            val pressed = s === cell && !gliding
            val icon = icons[k.id]
            if (icon != null) {
                val r = minOf(16f * dp, s.r.height() * 0.28f)
                val name = minOf(11f * dp, s.r.height() * 0.24f)
                val x = s.r.centerX()
                val y = s.r.top + r + 2f * dp
                paint.color = if (accent) colors.accent else colors.key
                paint.alpha = Color.alpha(paint.color) * (if (pressed) 150 else 255) / 255
                c.drawRoundRect(x - r * 1.5f, y - r, x + r * 1.5f, y + r, r, r, paint)
                val half = (r * 0.7f).toInt()
                icon.setTint(if (accent) colors.onAccent else colors.ink)
                icon.setBounds(x.toInt() - half, y.toInt() - half, x.toInt() + half, y.toInt() + half)
                icon.draw(c)
                paint.color = colors.ink
                paint.typeface = Typeface.DEFAULT
                paint.textSize = name
                fit(k.label, s.r.width())
                c.drawText(k.label, x, y + r + name, paint)
                continue
            }
            val blue = colors.enter.takeIf { k.id == Layouts.ENTER }
            val solid = accent || blue != null || (k.id == Layouts.ENTER && Color.alpha(colors.key) < 255)
            paint.color = when { blue != null -> blue; solid -> colors.accent; special -> colors.special; else -> colors.key }
            val bare = !borders && !solid && !pressed && k.id != Layouts.SPACE && k.id != ":sym" && k.id != ":abc"
            paint.alpha = if (bare) 0 else Color.alpha(paint.color) * (if (pressed) 150 else 255) / 255
            val pill = numpad || k.id == Layouts.ENTER || (photo && k.id == Layouts.SPACE) || k.id == ":sym" || k.id == ":abc"
            val corner = if (pill) s.r.height() / 2 else round
            c.drawRoundRect(s.r.left + gapX, s.r.top + gapY, s.r.right - gapX, s.r.bottom - gapY, corner, corner, paint)
            val ink = when { blue != null -> colors.onEnter; solid -> colors.onAccent; else -> colors.ink }
            paint.color = ink
            val label = shownLabel(k)
            paint.textSize = if (k.action && label.length > 1) 15f * dp else rowHeight * 0.5f * dp * scale
            paint.typeface = if (special && k.action) Typeface.DEFAULT_BOLD else face
            if (k.id == Layouts.SPACE) {
                paint.color = colors.hint
                if (photo) { paint.textSize = rowHeight * 0.3f * dp }
            }
            fit(label, s.r.width() - 4 * gapX)
            if (photo) paint.setShadowLayer(1.5f * dp, 0f, 0.7f * dp, 0xD0000000.toInt())
            // drawn icons, not emoji, so they stay grey like Gboard's
            val drawn = when (k.id) { Layouts.SHIFT -> shiftIcon; Layouts.DEL -> delIcon; Layouts.ENTER -> if (searching) searchIcon else enterIcon; else -> null }
            if (drawn != null) {
                // a filled arrow says Shift is on, an outline says it is off
                drawn.setTint(ink)
                val half = (if (k.id == Layouts.SHIFT && shifted) 14f else 12f) * dp
                drawn.setBounds((s.r.centerX() - half).toInt(), (s.r.centerY() - half).toInt(), (s.r.centerX() + half).toInt(), (s.r.centerY() + half).toInt())
                drawn.alpha = if (photo && !solid) 170 else 255
                drawn.draw(c)
            } else if (k.id == ":lang") grey(c, ":langs", s.r.centerX(), s.r.centerY(), 11f * dp)
            else c.drawText(label, s.r.centerX(), s.r.centerY() - (paint.ascent() + paint.descent()) / 2, paint)
            paint.clearShadowLayer()
            if (k.alt == Layouts.EMOJI) {
                grey(c, ":emoji", s.r.centerX(), s.r.top + s.r.height() * 0.28f, 7f * dp)
            }
            // with the number row up, the keys stay clean
            if (slots == 4 && k.id.length == 1 && k.alt.isNotEmpty() && k.id[0].isLetter()) {
                paint.color = colors.hint
                paint.textSize = 9f * dp
                c.drawText(k.alt.take(1), s.r.right - 9f * dp, s.r.top + 15f * dp, paint)
            }
        }
        if (gliding && trace.size > 1) {
            path.reset()
            val from = max(0, trace.size - 40)
            path.moveTo(trace[from].first, trace[from].second)
            for (i in from + 1 until trace.size) path.lineTo(trace[i].first, trace[i].second)
            trail.color = colors.accent
            trail.alpha = 190
            trail.strokeWidth = 7f * dp
            c.drawPath(path, trail)
        }
        // bubble over the finger: a preview of the key, or the long-press choices
        val s = cell ?: return
        if (gliding || s.key.action) return
        val top = s.r.top - 46f * dp
        val list = alts.ifEmpty { listOf(s.key.label) }
        val left = if (alts.isEmpty()) s.r.centerX() - altWidth / 2 else altLeft
        paint.color = colors.popup
        c.drawRoundRect(left, top, left + list.size * altWidth, s.r.top + 2f * dp, round, round, paint)
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 22f * dp
        list.forEachIndexed { i, a ->
            val x = left + i * altWidth
            if (alts.isNotEmpty() && i == altAt) {
                paint.color = colors.accent
                c.drawRoundRect(x + 3 * dp, top + 3 * dp, x + altWidth - 3 * dp, s.r.top - dp, round, round, paint)
            }
            paint.color = if (alts.isNotEmpty() && i == altAt) colors.onAccent else colors.ink
            c.drawText(if (shifted) a.uppercase() else a, x + altWidth / 2, top + 32f * dp, paint)
        }
    }

    /** A long name shrinks to its own box instead of running into the next one. */
    private fun fit(text: String, width: Float) {
        val wide = paint.measureText(text)
        if (wide > width) paint.textSize *= width / wide
    }

    private fun grey(c: Canvas, name: String, x: Float, y: Float, half: Float) {
        val icon = icons.getValue(name)
        icon.setTint(colors.hint)
        icon.setBounds((x - half).toInt(), (y - half).toInt(), (x + half).toInt(), (y + half).toInt())
        icon.draw(c)
    }

    private fun press(i: Int, e: MotionEvent) {
        pointer = e.getPointerId(i)
        downX = e.getX(i); downY = e.getY(i)
        cell = at(downX, downY)
        cursorMode = false
        gliding = false
        alts = emptyList()
        altWidth = 40f * dp
        trace.clear()
        trace.add(downX to downY)
        val c = cell ?: return
        on.down(c.key)
        if (c.key.id == Layouts.DEL) on.delete(MotionEvent.ACTION_DOWN, downX)
        else postDelayed(hold, 320)
    }

    /** The finger left (or a second one arrived): type what it was on. */
    private fun release() {
        removeCallbacks(hold)
        val c = cell ?: return
        cell = null
        when {
            gliding -> if (!on.glide(trace.toList(), glideKeys(), c.r.width())) on.tap(c.key)
            alts.isNotEmpty() -> on.tap(Key(alts[altAt]))
            c.key.id == Layouts.DEL -> on.delete(MotionEvent.ACTION_UP, 0f)
            !cursorMode -> on.tap(c.key)
        }
        alts = emptyList()
        gliding = false
        invalidate()
    }

    private fun glideKeys() = cells.filter { it.key.id.length == 1 && it.key.id[0] in 'a'..'z' }
        .associate { it.key.id[0] to (it.r.centerX() to it.r.centerY()) }

    private fun cancelTouch() {
        removeCallbacks(hold)
        if (cell?.key?.id == Layouts.DEL) on.delete(MotionEvent.ACTION_CANCEL, 0f) // stop repeating
        cell = null
        alts = emptyList()
        gliding = false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent?.requestDisallowInterceptTouchEvent(true); press(0, e) }
            // fast typing: the next finger lands before the last one lifts
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (cell?.key?.id == Layouts.DEL) return true
                release(); press(e.actionIndex, e)
            }
            MotionEvent.ACTION_MOVE -> move(e)
            MotionEvent.ACTION_POINTER_UP -> if (e.getPointerId(e.actionIndex) == pointer) release()
            MotionEvent.ACTION_UP -> if (e.getPointerId(e.actionIndex) == pointer) release()
            MotionEvent.ACTION_CANCEL -> cancelTouch()
        }
        invalidate()
        return true
    }

    private fun move(e: MotionEvent) {
        val i = e.findPointerIndex(pointer)
        val c = cell ?: return
        if (i < 0) return
        val x = e.getX(i)
        val y = e.getY(i)
        when {
            c.key.id == Layouts.DEL -> on.delete(MotionEvent.ACTION_MOVE, x)
            alts.isNotEmpty() -> altAt = ((x - altLeft) / altWidth).toInt().coerceIn(0, alts.size - 1)
            c.key.id == Layouts.SPACE -> {
                val step = 12f * dp
                if (!cursorMode && abs(x - downX) > 20f * dp) { cursorMode = true; cursorX = x; removeCallbacks(hold) }
                if (cursorMode) {
                    val steps = ((x - cursorX) / step).toInt()
                    if (steps != 0) { on.cursor(steps); cursorX += steps * step }
                }
            }
            glide && c.key.id.length == 1 && c.key.id[0] in 'a'..'z' -> {
                for (h in 0 until e.historySize) trace.add(e.getHistoricalX(i, h) to e.getHistoricalY(i, h))
                trace.add(x to y)
                // a slide that starts slowly is still a slide: no long-press popup under it
                if (hypot(x - downX, y - downY) > c.r.width() * 0.3f) removeCallbacks(hold)
                if (!gliding && hypot(x - downX, y - downY) > c.r.width() * 0.9f) { gliding = true; removeCallbacks(hold) }
            }
        }
    }

    /** Each key is its own button to TalkBack (and to the device tests). */
    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = nodes

    private val nodes = object : AccessibilityNodeProvider() {
        override fun createAccessibilityNodeInfo(id: Int): AccessibilityNodeInfo? {
            val view = this@KeysView
            if (id == HOST_VIEW_ID) return AccessibilityNodeInfo.obtain(view).also { n ->
                view.onInitializeAccessibilityNodeInfo(n)
                for (i in cells.indices) n.addChild(view, i)
            }
            val s = cells.getOrNull(id) ?: return null
            val at = IntArray(2).also(::getLocationOnScreen)
            val r = Rect().also(s.r::round)
            @Suppress("DEPRECATION")
            return AccessibilityNodeInfo.obtain(view, id).apply {
                setParent(view)
                packageName = context.packageName
                className = "android.widget.Button"
                text = if (s.key.id == Layouts.DEL) "Delete" else shownLabel(s.key)
                @Suppress("DEPRECATION") setBoundsInParent(r)
                setBoundsInScreen(Rect(r).apply { offset(at[0], at[1]) })
                isVisibleToUser = true
                isEnabled = true
                isClickable = true
                addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
                addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS)
            }
        }

        override fun performAction(id: Int, action: Int, args: Bundle?): Boolean {
            val s = cells.getOrNull(id) ?: return false
            return when (action) {
                AccessibilityNodeInfo.ACTION_CLICK -> {
                    if (s.key.id == Layouts.DEL) { on.delete(MotionEvent.ACTION_DOWN, 0f); on.delete(MotionEvent.ACTION_UP, 0f) } else on.tap(s.key)
                    true
                }
                AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> {
                    @Suppress("DEPRECATION")
                    val e = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED).apply { setSource(this@KeysView, id); packageName = context.packageName }
                    parent?.requestSendAccessibilityEvent(this@KeysView, e)
                    true
                }
                else -> false
            }
        }
    }

    override fun onDetachedFromWindow() {
        cancelTouch()
        super.onDetachedFromWindow()
    }
}
