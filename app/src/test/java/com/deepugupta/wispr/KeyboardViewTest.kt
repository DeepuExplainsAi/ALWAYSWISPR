package com.deepugupta.wispr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws the voice keyboard on Android graphics: nothing may be clipped or overlap, on small and normal phones. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class KeyboardViewTest {
    private fun check(name: String, v: View) {
        if (v !is ViewGroup || v.visibility != View.VISIBLE) return
        val kids = (0 until v.childCount).map { v.getChildAt(it) }.filter { it.visibility == View.VISIBLE }
        for (k in kids) {
            assertTrue("$name: clipped ${k.contentDescription ?: k}", k.width > 0 && k.left >= 0 && k.right <= v.width && k.bottom <= v.height)
            check(name, k)
        }
        if (v is android.widget.LinearLayout) kids.zipWithNext().forEach { (a, b) ->
            assertTrue("$name: overlap", if (v.orientation == 0) a.right <= b.left else a.bottom <= b.top)
        }
    }

    private fun draw(name: String, widthDp: Int, dark: Boolean) {
        val service = Robolectric.buildService(WisprImeService::class.java).create().get()
        Store.get(service).put("kbDark", dark)
        val v = service.onCreateInputView()
        val px = (widthDp * service.resources.displayMetrics.density).toInt()
        v.measure(MeasureSpec.makeMeasureSpec(px, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        check(name, v)
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("build/wave").mkdirs()
        File("build/wave/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(qualifiers = "xxhdpi") fun dark() = draw("kb-dark", 411, true)
    @Test @Config(qualifiers = "xxhdpi") fun light() = draw("kb-light", 411, false)
    @Test @Config(qualifiers = "xhdpi") fun small() = draw("kb-small", 320, true)
}
