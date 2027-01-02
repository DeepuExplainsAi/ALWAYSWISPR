package com.deepugupta.wispr

import android.graphics.Bitmap
import android.graphics.Color
import com.deepugupta.wispr.kb.Themes
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class BlurTest {
    /** Black and white stripes 40 px wide: how far apart the middle of a black and of a white one stay. */
    private fun contrast(amount: Int): Int {
        val src = Bitmap.createBitmap(IntArray(1080 * 64) { if (it % 1080 / 40 % 2 == 0) Color.BLACK else Color.WHITE }, 1080, 64, Bitmap.Config.ARGB_8888)
        val out = Themes.blurred(src, amount)
        fun at(x: Int) = Color.red(out.getPixel(x * out.width / 1080, out.height / 2))
        return abs(at(540 + 20) - at(500 + 20))
    }

    @Test
    fun blurGrowsFromBarelyVisibleToStrong() {
        assertTrue(contrast(1) > 250)
        assertTrue(contrast(10) > 220)
        assertTrue(contrast(100) < 40)
    }
}
