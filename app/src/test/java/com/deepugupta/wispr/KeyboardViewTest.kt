package com.deepugupta.wispr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import org.junit.Before
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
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
    /** Robolectric has no AndroidKeyStore, which Store needs: stand in a plain in-memory AES key. */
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
    fun drawsDarkAndLight() {
        val ime = Robolectric.buildService(WisprImeService::class.java).create().get()
        for (dark in listOf(true, false)) {
            Store.get(ime).put("kbDark", dark)
            val v = ime.onCreateInputView()
            v.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
            shot(v, if (dark) "dark" else "light")
            find(v)!!.apply { setMode(BubbleView.Mode.REC); listOf(0f, .004f, .004f, .15f, .2f, .1f, .18f).forEach(::pushLevel) }
            v.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
            shot(v, if (dark) "dark-rec" else "light-rec")
        }
    }

    private fun find(v: View): BubbleView? = v as? BubbleView
        ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }

    private fun shot(v: View, name: String) {
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(b))
            File("build/wave").mkdirs()
            File("build/wave/keyboard-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

private val testKey: SecretKey = SecretKeySpec(ByteArray(32) { 7 }, "AES")

class FakeKeyGen : KeyGeneratorSpi() {
    override fun engineInit(random: SecureRandom?) {}
    override fun engineInit(params: AlgorithmParameterSpec?, random: SecureRandom?) {}
    override fun engineInit(keysize: Int, random: SecureRandom?) {}
    override fun engineGenerateKey() = testKey
}

class FakeKeyStore : KeyStoreSpi() {
    override fun engineGetKey(alias: String?, password: CharArray?): Key = testKey
    override fun engineGetEntry(alias: String?, p: java.security.KeyStore.ProtectionParameter?) = java.security.KeyStore.SecretKeyEntry(testKey)
    override fun engineLoad(stream: InputStream?, password: CharArray?) {}
    override fun engineLoad(param: java.security.KeyStore.LoadStoreParameter?) {}
    override fun engineStore(stream: OutputStream?, password: CharArray?) {}
    override fun engineContainsAlias(alias: String?) = true
    override fun engineIsKeyEntry(alias: String?) = true
    override fun engineIsCertificateEntry(alias: String?) = false
    override fun engineAliases() = Collections.emptyEnumeration<String>()
    override fun engineSize() = 1
    override fun engineGetCertificate(alias: String?): Certificate? = null
    override fun engineGetCertificateChain(alias: String?): Array<Certificate>? = null
    override fun engineGetCertificateAlias(cert: Certificate?): String? = null
    override fun engineGetCreationDate(alias: String?) = Date()
    override fun engineSetKeyEntry(alias: String?, key: Key?, password: CharArray?, chain: Array<out Certificate>?) {}
    override fun engineSetKeyEntry(alias: String?, key: ByteArray?, chain: Array<out Certificate>?) {}
    override fun engineSetCertificateEntry(alias: String?, cert: Certificate?) {}
    override fun engineDeleteEntry(alias: String?) {}
}
