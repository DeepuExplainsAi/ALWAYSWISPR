package com.deepugupta.wispr

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test

/** The on-phone engine hears a real Hindi clip (FLEURS, CC BY 4.0). */
class AsrTest {
    @Test fun hearsHindi() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val audio = InstrumentationRegistry.getInstrumentation().context.assets.open("hindi.m4a").use { it.readBytes() }
        val text = Asr.transcribe(app, audio)
        assertTrue("heard: $text", text.orEmpty().contains("मार्ग"))
    }
}
