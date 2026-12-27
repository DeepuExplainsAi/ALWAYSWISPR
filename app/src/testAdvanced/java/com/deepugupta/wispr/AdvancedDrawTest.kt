package com.deepugupta.wispr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.security.Provider
import java.security.Security

/** Draws the Advanced keyboard at the two phone widths that matter. Pictures land in build/wave. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class AdvancedDrawTest {
    @Before
    fun fakeKeyStore() {
        Security.addProvider(object : Provider("AndroidKeyStore", 1.0, "test") {
            init {
                put("KeyStore.AndroidKeyStore", FakeKeyStore::class.java.name)
                put("KeyGenerator.AES", FakeKeyGen::class.java.name)
            }
        })
    }

    @Test
    fun draws() {
        for (width in listOf(320, 411)) {
            RuntimeEnvironment.setQualifiers("w${width}dp-h780dp-xxhdpi")
            val ime = Robolectric.buildService(WisprImeService::class.java).create().get()
            for (dark in listOf(true, false)) {
                Store.get(ime).put("kbDark", dark)
                val v = ime.onCreateInputView()
                val name = "adv-$width-${if (dark) "dark" else "light"}"
                shot(v, width, name)
                find(v)!!.apply { setMode(BubbleView.Mode.REC); listOf(.004f, .15f, .2f, .1f, .18f).forEach(::pushLevel) }
                shot(v, width, "$name-rec")
            }
        }
    }

    private fun find(v: View): BubbleView? = v as? BubbleView
        ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }

    private fun shot(v: View, width: Int, name: String) {
        v.measure(MeasureSpec.makeMeasureSpec(width * 3, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("build/wave").mkdirs()
        File("build/wave/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
