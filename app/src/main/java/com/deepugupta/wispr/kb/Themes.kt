package com.deepugupta.wispr.kb

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import com.deepugupta.wispr.Store
import java.io.File

/** Keyboard themes: colours, gradients and the person's own photo. "" is plain light or dark. */
object Themes {
    const val PHOTO = "photo"
    const val SHADE = 0x40000000
    fun photo(ctx: Context) = File(ctx.filesDir, "kbphoto.jpg")

    class Theme(val id: String, val group: String, val dark: Boolean, val top: Int, val bottom: Int, val accent: Int, val key: Int? = null, val special: Int? = null)

    private fun t(id: String, group: String, dark: Boolean, top: String, bottom: String, accent: String) =
        Theme(id, group, dark, Color.parseColor(top), Color.parseColor(bottom), Color.parseColor(accent))

    fun all(ctx: Context): List<Theme> = buildList {
        add(t("light", "Default", false, "#ECEFF1", "#ECEFF1", "#5F6368"))
        add(t("dark", "Default", true, "#1E1F20", "#1E1F20", "#BDBDBD"))
        if (Build.VERSION.SDK_INT >= 31) add(
            Theme("dynamic", "Default", true, ctx.getColor(android.R.color.system_neutral1_900),
                ctx.getColor(android.R.color.system_neutral1_900), ctx.getColor(android.R.color.system_accent1_200))
        )
        // the owner's Gboard: navy, with lilac function keys
        fun c(hex: String) = Color.parseColor(hex)
        add(Theme("navy", "Colors", true, c("#1C1E29"), c("#1C1E29"), c("#E2E1F9"), c("#363844"), c("#434462")))
        listOf("slate" to "#263238", "graphite" to "#37393F", "red" to "#B53530", "green" to "#4E8C46", "teal" to "#27665A", "blue" to "#2D5FB5")
            .forEach { (id, c) -> add(t(id, "Colors", true, c, c, "#E8EAED")) }
        add(t("sky", "Colors", false, "#99DCE8", "#99DCE8", "#2E7D8C"))
        listOf("peach" to ("#F6B8B4" to "#C8D8F8"), "pink" to ("#F2C9D6" to "#E795B0"), "ice" to ("#FCE4D6" to "#C2E8FA"),
            "sun" to ("#FCE8A8" to "#DCD8F4"), "mint" to ("#B4DCA4" to "#E4C8D0"), "sand" to ("#F5C6A0" to "#FCE6B8"))
            .forEach { (id, c) -> add(t(id, "Light gradient", false, c.first, c.second, "#3C4043")) }
        listOf("violet" to ("#151060" to "#A2529A"), "night" to ("#62646A" to "#08080A"), "cocoa" to ("#5E4C46" to "#382624"),
            "forest" to ("#347A6C" to "#1F4C4C"), "ocean" to ("#3672D8" to "#22479C"), "dusk" to ("#40608C" to "#111A26"))
            .forEach { (id, c) -> add(t(id, "Dark gradient", true, c.first, c.second, "#E8EAED")) }
    }

    private fun mix(a: Int, b: Int, f: Float) = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * f).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * f).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f).toInt()
    )

    /** Key colours. All opaque: the keys set their own alpha when pressed. */
    fun colors(ctx: Context, id: String, dark: Boolean): KeysView.Colors {
        fun c(hex: String) = Color.parseColor(hex)
        // Gboard on a photo: see-through keys, white letters, a blue Enter
        if (id == PHOTO) return KeysView.Colors(0x40FFFFFF, 0x40FFFFFF, Color.WHITE, c("#E8EAED"), c("#6E98F0"), Color.WHITE, c("#5A5A5A"))
        val theme = all(ctx).find { it.id == id && id != "light" && id != "dark" }
            ?: return if (dark) KeysView.Colors(c("#37393B"), c("#454746"), c("#E3E3E3"), c("#A8A8A8"), c("#BDBDBD"), c("#1F1F1F"), c("#5A5A5A"), c("#AEC6F6"), c("#132D6B"))
            else KeysView.Colors(c("#FFFFFF"), c("#D7DBE0"), c("#1F1F1F"), c("#5F6368"), c("#5F6368"), Color.WHITE, c("#FFFFFF"))
        val base = mix(theme.top, theme.bottom, .5f)
        return if (theme.dark) KeysView.Colors(theme.key ?: mix(base, Color.WHITE, .14f), theme.special ?: mix(base, Color.WHITE, .25f), c("#F1F3F4"), c("#D0D3D7"), theme.accent, c("#1F1F1F"), mix(base, Color.WHITE, .32f))
        else KeysView.Colors(mix(base, Color.WHITE, .8f), mix(base, Color.BLACK, .08f), c("#1F1F1F"), c("#4A4D52"), theme.accent, Color.WHITE, Color.WHITE)
    }

    /** [amount] 0 (sharp) to 100: three box blurs, which look Gaussian. 1 is barely visible. */
    fun blurred(src: Bitmap, amount: Int): Bitmap {
        if (amount <= 0) return src
        val sigma = src.width * amount.coerceAtMost(100) / 3000f
        val shrink = maxOf(1f, sigma / 4, src.width / 1080f) // blur a smaller copy: strong or huge pictures
        val w = maxOf(1, (src.width / shrink).toInt())
        val h = maxOf(1, (src.height / shrink).toInt())
        var small = src
        while (small.width > 2 * w) small = Bitmap.createScaledBitmap(small, small.width / 2, maxOf(1, small.height / 2), true)
        // a box of x pixels each side; the outermost pixel counts only by the fraction [f], so every step shows
        val x = (kotlin.math.sqrt(1 + 4 * (sigma / shrink) * (sigma / shrink)) - 1) / 2
        val r = x.toInt()
        val f = x - r
        var from = IntArray(w * h).also { Bitmap.createScaledBitmap(small, w, h, true).getPixels(it, 0, w, 0, 0, w, h) }
        var to = IntArray(w * h)
        repeat(6) { pass ->
            val across = pass % 2 == 0
            val length = if (across) w else h
            val step = if (across) 1 else w
            for (line in 0 until if (across) h else w) {
                val start = if (across) line * w else line
                fun at(i: Int) = from[start + i.coerceIn(0, length - 1) * step]
                var red = 0; var green = 0; var blue = 0
                for (i in -r..r) at(i).let { red += Color.red(it); green += Color.green(it); blue += Color.blue(it) }
                val size = 2 * x + 1
                for (i in 0 until length) {
                    val before = at(i - r - 1); val after = at(i + r + 1)
                    fun mean(sum: Int, channel: (Int) -> Int) = ((sum + f * (channel(before) + channel(after))) / size + .5f).toInt()
                    to[start + i * step] = Color.rgb(mean(red, Color::red), mean(green, Color::green), mean(blue, Color::blue))
                    val old = at(i - r)
                    red += Color.red(after) - Color.red(old); green += Color.green(after) - Color.green(old); blue += Color.blue(after) - Color.blue(old)
                }
            }
            from = to.also { to = from }
        }
        return Bitmap.createBitmap(from, w, h, Bitmap.Config.ARGB_8888)
    }

    fun background(ctx: Context, id: String, plain: Int, bright: Int = 60, picture: File = photo(ctx),
        blur: Int = Store.get(ctx).str("kbBlur").toIntOrNull() ?: 0): Drawable {
        if (id == PHOTO) BitmapFactory.decodeFile(picture.path)?.let { full ->
            val bmp = blurred(full, blur)
            return object : Drawable() {
                val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
                override fun draw(canvas: Canvas) {
                    val b = bounds
                    // centre crop, then a shade so the keys stay readable
                    val scale = maxOf(b.width() / bmp.width.toFloat(), b.height() / bmp.height.toFloat())
                    val w = (b.width() / scale).toInt()
                    val h = (b.height() / scale).toInt()
                    val x = (bmp.width - w) / 2
                    val y = (bmp.height - h) / 2
                    canvas.drawBitmap(bmp, Rect(x, y, x + w, y + h), b, smooth)
                    canvas.drawColor(Color.argb((100 - bright.coerceIn(0, 100)) * 255 / 100, 0, 0, 0))
                }
                override fun setAlpha(alpha: Int) {}
                override fun setColorFilter(colorFilter: ColorFilter?) {}
                @Deprecated("Deprecated in Java")
                override fun getOpacity() = PixelFormat.OPAQUE
            }
        }
        val theme = all(ctx).find { it.id == id } ?: return ColorDrawable(plain)
        return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(theme.top, theme.bottom))
    }
}
