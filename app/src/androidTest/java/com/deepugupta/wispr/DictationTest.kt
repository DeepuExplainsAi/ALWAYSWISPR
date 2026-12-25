package com.deepugupta.wispr

import android.Manifest
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** The whole dictation on a real Android: keystore, audio decoding, Android's regex and HTTP. Only the AI is a stand-in. */
@RunWith(AndroidJUnit4::class)
class DictationTest {
    @get:Rule val mic: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO)

    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets
    @Volatile private var heard = ""

    private fun InputStream.line(): String {
        val s = StringBuilder()
        while (true) { val c = read(); if (c < 0 || c == '\n'.code) return s.toString().trim(); s.append(c.toChar()) }
    }

    private fun server() = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")).also { ss ->
        thread(isDaemon = true) {
            while (true) ss.accept().use { sock ->
                val i = sock.getInputStream().buffered()
                val path = i.line()
                var len = 0
                while (true) { val h = i.line(); if (h.isEmpty()) break; if (h.startsWith("Content-Length", true)) len = h.substringAfter(':').trim().toInt() }
                repeat(len) { i.read() }
                val reply = if ("transcriptions" in path) JSONObject().put("text", heard).put("language", "hindi").put(
                    "segments", JSONArray().put(JSONObject().put("text", heard).put("no_speech_prob", 0.01).put("avg_logprob", -0.2))
                ) else JSONObject().put("choices", JSONArray().put(JSONObject().put("message", JSONObject().put("content", heard))))
                val body = reply.toString().toByteArray()
                sock.getOutputStream().apply {
                    write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    write(body)
                    flush()
                }
            }
        }
    }

    private fun dictate(audio: File, typed: String): String {
        val done = CountDownLatch(1)
        var result = "timed out"
        Engine.submit(app, audio, typed, {}) { ok, text, _ -> result = if (ok) "ok" else text; done.countDown() }
        done.await(200, TimeUnit.SECONDS)
        return result
    }

    private fun asset(name: String) = File(app.cacheDir, "t_$name").also { f -> assets.open(name).use { i -> f.outputStream().use { i.copyTo(it) } } }

    private fun setUp() {
        val st = Store.get(app)
        st.apiKey = "gsk_test"
        st.put("baseUrl", "http://127.0.0.1:${server().localPort}/")
    }

    @Test
    fun everyModeAndLanguage() {
        setUp()
        val st = Store.get(app)
        val failed = mutableListOf<String>()
        for (mode in listOf("write", "polish", "translate"))
            for (said in listOf("Kal meeting hai", "कल meeting है", "Um, send it to me tomorrow please."))
                for (audio in listOf("loud.m4a", "quiet.m4a"))
                    for (typed in listOf("", "Hello यार {a} \$1")) {
                        st.put("mode", mode)
                        heard = said
                        val r = dictate(asset(audio), typed)
                        if (r != "ok") failed += "$mode/$said/$audio/$typed -> $r"
                    }
        assertEquals("", failed.joinToString("\n"))
    }

    @Test
    fun aRealRecording() {
        setUp()
        heard = "Kal meeting hai"
        val rec = Recorder(app)
        check(rec.start())
        repeat(30) { Thread.sleep(100); rec.level() }
        assertEquals("ok", dictate(rec.stop()!!, ""))
    }

    @Test
    fun wrongCustomUrlSaysSo() {
        setUp()
        Store.get(app).put("baseUrl", "api.groq.com/openai/v1")
        val r = dictate(asset("loud.m4a"), "")
        assertEquals(r, true, "Custom API URL" in r)
    }

    @Test
    fun oldCustomUrlIsDropped() {
        val st = Store.get(app)
        st.put("baseUrl", "qwe")
        Store::class.java.getDeclaredMethod("migrate").apply { isAccessible = true }.invoke(st)
        assertEquals("", st.str("baseUrl"))
    }

    /** Real Groq, when CI has a key: every mode, loud and quiet, with and without text already in the box. */
    @Test
    fun realGroq() {
        val key = InstrumentationRegistry.getArguments().getString("groqKey").orEmpty()
        assumeTrue(key.isNotBlank())
        val st = Store.get(app)
        st.apiKey = key
        st.put("baseUrl", "")
        val failed = mutableListOf<String>()
        for (mode in listOf("write", "polish", "translate"))
            for (audio in listOf("loud.m4a", "quiet.m4a"))
                for (typed in listOf("", "Kal ki meeting ke baare mein")) {
                    st.put("mode", mode)
                    val r = dictate(asset(audio), typed)
                    if (r != "ok") failed += "$mode/$audio/$typed -> $r"
                    Thread.sleep(8000) // free plan limits
                }
        assertEquals("", failed.joinToString("\n"))
    }

    /** The real provider with a made-up key must answer "401", which proves the request leaves the phone intact. */
    @Test
    fun realProviderIsReached() {
        val st = Store.get(app)
        st.apiKey = "gsk_test"
        st.put("baseUrl", "")
        val r = dictate(asset("loud.m4a"), "")
        assertEquals(r, true, "401" in r)
    }
}
