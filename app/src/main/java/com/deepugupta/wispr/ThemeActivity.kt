// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
package com.deepugupta.wispr

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.deepugupta.wispr.kb.Key
import com.deepugupta.wispr.kb.KeysView
import com.deepugupta.wispr.kb.Layouts
import com.deepugupta.wispr.kb.Themes
import java.io.File
import kotlin.math.max

/** Gboard's theme flow: pick a tile or a photo, crop, set brightness, preview, Apply, back to typing. */
class ThemeActivity : Activity() {
    private val store by lazy { Store.get(applicationContext) }
    private val draft by lazy { File(cacheDir, "kbphoto_new.jpg") }
    private var back: (() -> Unit)? = null

    private val dp get() = resources.displayMetrics.density
    private fun dp(v: Int) = (v * dp).toInt()
    private val ink = Color.parseColor("#E3E3E3")
    private val page = Color.parseColor("#1E1F20")
    private val blue = Color.parseColor("#A8C7FA")

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.statusBarColor = page
        window.navigationBarColor = page
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(0) { goBack() }
        list()
        intent.data?.let { crop(load(it)) }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = goBack()
    private fun goBack() { back?.invoke() ?: finish() }

    private fun show(v: View, onBack: (() -> Unit)?) {
        back = onBack
        v.setBackgroundColor(page)
        v.fitsSystemWindows = true
        setContentView(v)
        v.alpha = 0f
        v.translationY = dp(16).toFloat()
        v.animate().alpha(1f).translationY(0f).setDuration(220).setInterpolator(android.view.animation.DecelerateInterpolator())
    }

    private fun text(s: String, size: Float = 14f, color: Int = ink) = TextView(this).apply { text = s; textSize = size; setTextColor(color) }
    private fun round(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun button(label: String, filled: Boolean, click: () -> Unit) = text(label, 15f, if (filled) Color.parseColor("#062E6F") else blue).apply {
        gravity = Gravity.CENTER
        background = round(if (filled) blue else Color.TRANSPARENT, 24)
        setPadding(dp(24), dp(12), dp(24), dp(12))
        setOnClickListener { click() }
    }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16)) }
    private fun row(vararg views: View) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        views.forEachIndexed { i, v ->
            if (i > 0) addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
            addView(v)
        }
    }

    /* ---------- the list ---------- */

    private val names = mapOf("dynamic" to "Dynamic Color", "auto" to "System Auto", "light" to "Default", "dark" to "Default Dark")
    private val systemDark get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private fun list() {
        val body = column()
        body.addView(text("←  Theme", 22f).apply { setPadding(0, 0, 0, dp(16)); setOnClickListener { finish() } })
        val width = (resources.displayMetrics.widthPixels - dp(32) - dp(24)) / 3
        fun group(name: String, tiles: List<View>) {
            body.addView(text(name, 14f, blue).apply { setPadding(0, dp(16), 0, dp(8)) })
            tiles.chunked(3).forEach { line ->
                body.addView(LinearLayout(this).apply {
                    line.forEach { tile ->
                        addView(column().apply {
                            setPadding(0, 0, 0, dp(12))
                            addView(tile, width, width * 2 / 3)
                            names[tile.contentDescription]?.let { addView(text(it, 11f).apply { gravity = Gravity.CENTER }, width, -2) }
                        }, LinearLayout.LayoutParams(width, -2).apply { rightMargin = dp(12) })
                    }
                })
            }
        }
        val chosen = store.str("kbTheme")
        fun tile(id: String) = FrameLayout(this).apply {
            val bg = Themes.background(context, id, page, store.str("kbBright").toIntOrNull() ?: 60)
            background = bg
            clipToOutline = true
            foreground = round(Color.TRANSPARENT, 10).apply { setStroke(dp(1), 0x40FFFFFF) }
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, dp(10).toFloat())
            }
            contentDescription = id
            val theme = Themes.all(context).find { it.id == id }
            // the space bar and Enter of a tiny keyboard
            addView(View(context).apply { background = round(0x80808080.toInt(), 4) }, FrameLayout.LayoutParams(width / 2, dp(7), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(8) })
            addView(View(context).apply { background = round(theme?.accent ?: blue, 6) }, FrameLayout.LayoutParams(dp(11), dp(11), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(8), dp(6)) })
            if (id == "auto") background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.parseColor("#ECEFF1"), Color.parseColor("#ECEFF1"), page, page))
            if (id == chosen) addView(text("✓", 22f, Color.WHITE).apply { gravity = Gravity.CENTER; setShadowLayer(8f, 0f, 0f, Color.BLACK) }, -1, -1)
            setOnClickListener { sheet(if (id == "auto") "auto" else id, Themes.photo(context)) }
        }
        val add = text("+", 30f).apply {
            gravity = Gravity.CENTER
            contentDescription = "Choose a photo"
            background = round(Color.TRANSPARENT, 10).apply { setStroke(dp(1), ink) }
            setOnClickListener { pick() }
        }
        group("My themes", listOfNotNull(add, tile(Themes.PHOTO).takeIf { Themes.photo(this).exists() }))
        Themes.all(this).groupBy { it.group }.forEach { (name, themes) ->
            val ids = if (name == "Default") listOf("dynamic", "auto", "light", "dark").filter { id -> id == "auto" || themes.any { it.id == id } } else themes.map { it.id }
            group(name, ids.map { tile(it) })
        }
        show(ScrollView(this).apply { addView(body) }, null)
    }

    /* ---------- the real keys as a preview ---------- */

    /** Same proportions as the keyboard itself. */
    private val rowDp: Float get() {
        val m = resources.displayMetrics
        val share = when (store.str("kbHeight")) { "XS" -> 0.10f; "S" -> 0.11f; "M-" -> 0.117f; "L" -> 0.133f; "L+", "Gboard" -> 0.14f; "XL" -> 0.145f; else -> 0.121f }
        return (minOf(m.widthPixels, m.heightPixels) / m.density * share).coerceIn(32f, 68f)
    }

    private val fonts = listOf("" to "Default", "sans-serif-light" to "Light", "sans-serif-medium" to "Medium",
        "sans-serif-condensed" to "Condensed", "serif" to "Serif", "monospace" to "Mono", "casual" to "Casual", "cursive" to "Cursive")

    private fun preview(id: String, picture: File, bright: Int, borders: Boolean, font: String = store.str("kbFont"),
        bold: Boolean = store.bool("kbBold"), size: Int = store.str("kbSize").toIntOrNull() ?: 100,
        blur: Int = store.str("kbBlur").toIntOrNull() ?: 0): FrameLayout {
        val theme = Themes.all(this).find { it.id == id }
        val dark = theme?.dark ?: if (id == "auto") systemDark else (id == Themes.PHOTO || store.bool("kbDark"))
        val keys = KeysView(this, object : KeysView.Listener {
            override fun down(key: Key) {}
            override fun tap(key: Key) {}
            override fun cursor(steps: Int) {}
            override fun glide(trace: List<Pair<Float, Float>>, keys: Map<Char, Pair<Float, Float>>, keyWidth: Float) = false
            override fun delete(action: Int, x: Float) {}
            override fun spaceHeld() {}
        }).apply {
            colors = Themes.colors(context, id, dark)
            this.borders = borders
            look(font, bold, size)
            photo = id == Themes.PHOTO
            rowHeight = rowDp
            slots = if (store.bool("kbNumRow")) 5 else 4
            rows = Layouts.letters(Layouts.english, false, store.bool("kbNumRow"), false, "")
        }
        return FrameLayout(this).apply {
            background = Themes.background(context, id, Color.parseColor(if (dark) "#1E1F20" else "#ECEFF1"), bright, picture, blur)
            val ink = Themes.colors(context, id, dark).ink
            fun icon(res: Int) = ImageView(context).apply { setImageResource(res); setColorFilter(ink) }
            addView(column().apply {
                setPadding(0, 0, 0, 0)
                addView(row(icon(R.drawable.kb_window), icon(R.drawable.ic_stat_mic)).apply {
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    if (id == Themes.PHOTO) setBackgroundColor(Themes.SHADE)
                }, -1, -2)
                addView(keys, -1, -2)
            }, -1, -2)
        }
    }

    private fun action(res: Int, label: String, click: () -> Unit) = ImageView(this).apply {
        setImageResource(res)
        setColorFilter(ink)
        contentDescription = label
        setPadding(dp(12), dp(8), dp(12), dp(12))
        setOnClickListener { click() }
    }

    /* ---------- preview sheet: borders, Cancel, Apply ---------- */

    private fun sheet(id: String, picture: File, bright: Int = store.str("kbBright").toIntOrNull() ?: 60) {
        val dialog = Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
        var borders = store.bool("kbBorders")
        var font = store.str("kbFont")
        var bold = store.bool("kbBold")
        var size = store.str("kbSize").toIntOrNull() ?: 100
        var light = bright
        var blur = store.str("kbBlur").toIntOrNull() ?: 0
        val body = column().apply { background = round(page, 24) }
        val holder = FrameLayout(this)
        fun draw() { holder.removeAllViews(); holder.addView(preview(id, picture, light, borders, font, bold, size, blur), -1, -2) }
        if (id == Themes.PHOTO && picture == Themes.photo(this)) body.addView(LinearLayout(this).apply {
            gravity = Gravity.END
            addView(action(R.drawable.kb_edit, "Edit") { dialog.dismiss(); picture.copyTo(draft, true); brightness() })
            addView(action(R.drawable.ic_bin, "Delete") {
                Themes.photo(this@ThemeActivity).delete()
                if (store.str("kbTheme") == Themes.PHOTO) store.put("kbTheme", "")
                dialog.dismiss(); list()
            })
        }, -1, -2)
        body.addView(holder, -1, -2)
        body.addView(Switch(this).apply {
            text = "Key borders"
            setTextColor(ink)
            textSize = 16f
            isChecked = borders
            setPadding(0, dp(16), 0, dp(16))
            setOnCheckedChangeListener { _, on -> borders = on; draw() }
        }, -1, -2)
        body.addView(Switch(this).apply {
            text = "Bold letters"
            setTextColor(ink)
            textSize = 16f
            isChecked = bold
            setPadding(0, 0, 0, dp(16))
            setOnCheckedChangeListener { _, on -> bold = on; draw() }
        }, -1, -2)
        fun fontName() = "Font: " + (fonts.find { it.first == font } ?: fonts[0]).second + "  ›"
        body.addView(text(fontName(), 16f).apply {
            setPadding(0, 0, 0, dp(16))
            setOnClickListener { font = fonts[(fonts.indexOfFirst { it.first == font } + 1) % fonts.size].first; text = fontName(); draw() }
        }, -1, -2)
        fun slider(name: String, from: Int, to: Int, now: Int, set: (Int) -> Unit) {
            val label = text("$name $now%", 14f)
            body.addView(label, -1, -2)
            body.addView(SeekBar(this).apply {
                max = to - from
                progress = now - from
                contentDescription = name
                setPadding(dp(16), dp(8), dp(16), dp(16))
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, value: Int, user: Boolean) { label.text = "$name ${from + value}%"; set(from + value); draw() }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) {}
                })
            }, -1, -2)
        }
        slider("Letter size", 70, 130, size) { size = it }
        if (id == Themes.PHOTO) {
            slider("Brightness", 0, 100, light) { light = it }
            slider("Blur", 0, 100, blur) { blur = it }
        }
        body.addView(row(button("Cancel", false) { dialog.dismiss() }, button("Apply", true) {
            dialog.dismiss()
            store.put("kbFont", font); store.put("kbBold", bold); store.put("kbSize", size.toString())
            if (id == Themes.PHOTO) store.put("kbBlur", blur.toString())
            apply(id, picture, light, borders)
        }))
        draw()
        dialog.setContentView(ScrollView(this).apply { addView(body) })
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setGravity(Gravity.BOTTOM)
            setWindowAnimations(android.R.style.Animation_InputMethod)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }

    private fun apply(id: String, picture: File, bright: Int, borders: Boolean) {
        if (id == Themes.PHOTO && picture != Themes.photo(this)) picture.copyTo(Themes.photo(this), true)
        store.put("kbTheme", id)
        if (id == "auto") store.put("kbDark", systemDark)
        Themes.all(this).find { it.id == id }?.let { store.put("kbDark", it.dark) }
        if (id == Themes.PHOTO) { store.put("kbDark", true); store.put("kbBright", bright.toString()) }
        store.put("kbBorders", borders)
        finish() // back to what was being typed; the keyboard reads the theme as it opens
    }

    /* ---------- photo: pick, crop, brightness ---------- */

    private fun pick() {
        runCatching { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 1) }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        runCatching { crop(load(uri)) }.onFailure { Toast.makeText(this, "Could not use that photo.", Toast.LENGTH_LONG).show() }
    }

    /** At most about 2000 px, turned the right way up (ImageDecoder reads the camera's rotation). */
    private fun load(uri: Uri): Bitmap {
        if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.setTargetSampleSize(max(1, max(info.size.width, info.size.height) / 1600))
        }
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, size) }
        val opts = BitmapFactory.Options().apply { inSampleSize = max(1, max(size.outWidth, size.outHeight) / 1600) }
        return contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, opts) }!!
    }

    private fun crop(bmp: Bitmap) {
        // the frame has the keyboard's shape: the toolbar plus the rows of keys
        val aspect = resources.displayMetrics.widthPixels / dp(((if (store.bool("kbNumRow")) 5 else 4) * rowDp + 56).toInt()).toFloat()
        val view = CropView(this, bmp, aspect)
        val body = column()
        body.addView(text("Pinch to scale, drag to move", 16f).apply { gravity = Gravity.CENTER }, -1, -2)
        body.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        body.addView(row(button("Cancel", false) { list() }, button("Next", true) {
            draft.outputStream().use { view.cut().compress(Bitmap.CompressFormat.JPEG, 90, it) }
            brightness()
        }))
        show(body) { list() }
    }

    private fun brightness() {
        var bright = store.str("kbBright").toIntOrNull() ?: 60
        val body = column().apply { gravity = Gravity.CENTER_HORIZONTAL }
        val holder = FrameLayout(this)
        val label = text("", 14f)
        val keys = preview(Themes.PHOTO, draft, bright, store.bool("kbBorders"))
        holder.addView(keys, -1, -2)
        fun draw() {
            label.text = "$bright%"
            keys.background = Themes.background(this, Themes.PHOTO, page, bright, draft)
        }
        body.addView(text("Adjust Brightness", 16f).apply { gravity = Gravity.CENTER; setPadding(0, dp(48), 0, 0) }, -1, -2)
        val slider = SeekBar(this).apply {
            max = 100
            progress = bright
            contentDescription = "Brightness"
            setPadding(dp(16), dp(20), dp(16), dp(24))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, value: Int, user: Boolean) { bright = value; draw() }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        body.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(slider, LinearLayout.LayoutParams(0, -2, 1f))
            addView(label, dp(48), -2)
        }, -1, -2)
        body.addView(holder, -1, -2)
        body.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f))
        body.addView(button("Done", true) { sheet(Themes.PHOTO, draft, bright) })
        draw()
        show(body) { list() }
    }
}

/** A photo behind a fixed frame: drag to move, pinch to scale; [cut] returns what the frame holds. */
@SuppressLint("ViewConstructor")
private class CropView(ctx: Context, private val bmp: Bitmap, private val aspect: Float) : View(ctx) {
    private val matrix2 = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var left0 = 0f
    private var top0 = 0f
    private var w = 0f
    private var h = 0f
    private var lastX = 0f
    private var lastY = 0f
    private val pinch = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            matrix2.postScale(d.scaleFactor, d.scaleFactor, d.focusX, d.focusY)
            settle()
            return true
        }
    })

    override fun onSizeChanged(width: Int, height: Int, oldw: Int, oldh: Int) {
        w = minOf(width.toFloat(), height * aspect)
        h = w / aspect
        left0 = (width - w) / 2
        top0 = (height - h) / 2
        val s = max(w / bmp.width, h / bmp.height)
        matrix2.setScale(s, s)
        matrix2.postTranslate(left0 + (w - bmp.width * s) / 2, top0 + (h - bmp.height * s) / 2)
    }

    /** The photo always covers the frame. */
    private fun settle() {
        val v = FloatArray(9).also { matrix2.getValues(it) }
        val min = max(w / bmp.width, h / bmp.height)
        if (v[Matrix.MSCALE_X] < min) matrix2.postScale(min / v[Matrix.MSCALE_X], min / v[Matrix.MSCALE_X], left0 + w / 2, top0 + h / 2)
        matrix2.getValues(v)
        val x = v[Matrix.MTRANS_X].coerceIn(minOf(left0, left0 + w - bmp.width * v[Matrix.MSCALE_X]), left0)
        val y = v[Matrix.MTRANS_Y].coerceIn(minOf(top0, top0 + h - bmp.height * v[Matrix.MSCALE_X]), top0)
        matrix2.postTranslate(x - v[Matrix.MTRANS_X], y - v[Matrix.MTRANS_Y])
        invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        pinch.onTouchEvent(e)
        // follow the middle of the fingers, so lifting one does not jump
        val up = if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) e.actionIndex else -1
        val down = (0 until e.pointerCount).filter { it != up }
        val x = down.map { e.getX(it) }.average().toFloat()
        val y = down.map { e.getY(it) }.average().toFloat()
        if (e.actionMasked == MotionEvent.ACTION_MOVE) { matrix2.postTranslate(x - lastX, y - lastY); settle() }
        lastX = x
        lastY = y
        return true
    }

    override fun onDraw(c: Canvas) {
        c.drawBitmap(bmp, matrix2, paint)
        paint.color = 0xB3000000.toInt()
        c.drawRect(0f, 0f, width.toFloat(), top0, paint)
        c.drawRect(0f, top0 + h, width.toFloat(), height.toFloat(), paint)
        c.drawRect(0f, top0, left0, top0 + h, paint)
        c.drawRect(left0 + w, top0, width.toFloat(), top0 + h, paint)
        paint.color = Color.BLACK
    }

    fun cut(): Bitmap {
        val scale = minOf(1080f, w) / w
        val out = Bitmap.createBitmap((w * scale).toInt(), (h * scale).toInt(), Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            scale(scale, scale)
            translate(-left0, -top0)
            drawBitmap(bmp, matrix2, paint)
        }
        return out
    }
}
