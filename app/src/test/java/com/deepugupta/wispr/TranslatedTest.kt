package com.deepugupta.wispr

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class TranslatedTest {
    private val raw = "I think people recognize it quickly. लेकिन मुझे कल बैंक जाना है और वहाँ से दूध लाना है।"
    private fun why(out: String) = TranscriptCore.applyPostProcessGuards(raw, out, "sys").rejectedReason

    @Test fun englishTranslationIsRejected() =
        assertEquals("translated", why("I think people recognize it quickly. But I have to go to the bank tomorrow and bring milk from there."))

    @Test fun hinglishIsKept() =
        assertEquals(null, why("I think people recognize it quickly. Lekin mujhe kal bank jaana hai aur wahan se doodh lana hai."))
}

/** Polish may clean up, never write its own text. */
class CleanupGuardTest {
    private fun kept(raw: String, out: String) = TranscriptCore.applyPostProcessGuards(raw, out, "sys").rejectedReason == null

    @Test
    fun cleanupIsKept() {
        assertTrue(kept("um kal 5 baje nahi nahi 6 baje aana", "Kal 6 baje aana."))
        assertTrue(kept("कल मीटिंग है", "Kal meeting hai."))
        assertTrue(kept("is keybord ki speling sahi karo", "Is keyboard ki spelling sahi karo."))
    }

    @Test
    fun rewritingIsRefused() {
        assertFalse(kept("kal ghar aana", "Please visit our office tomorrow morning."))
        assertFalse(kept("mujhe wo wali file bhej do jo kal shaam ko banayi thi", "File bhejo."))
    }
}
