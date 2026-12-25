package com.deepugupta.wispr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View.MeasureSpec
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws the real voice keyboard, dark and light, on a narrow phone. The pictures land in build/wave. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class KeyboardViewTest {
    @Test
    fun drawsDarkAndLight() {
        val ime = Robolectric.buildService(WisprImeService::class.java).create().get()
        for (dark in listOf(true, false)) {
            // Robolectric has no AndroidKeyStore: the save throws, the value in memory is still set.
            runCatching { Store.get(ime).put("kbDark", dark) }
            val v = ime.onCreateInputView()
            v.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(b))
            File("build/wave").mkdirs()
            File("build/wave/keyboard-${if (dark) "dark" else "light"}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
