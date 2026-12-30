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

/** Polish must never cut or change a word. */
class KeepsEveryWordTest {
    private fun kept(raw: String, out: String) = TranscriptCore.applyPostProcessGuards(raw, out, "sys").rejectedReason == null

    @Test
    fun punctuationAndScriptOnly() {
        assertTrue(kept("um kal 5 baje nahi nahi 6 baje aana", "Kal 5 baje, nahi nahi 6 baje aana."))
        assertTrue(kept("कल मीटिंग है", "Kal meeting hai."))
        assertTrue(kept("hello comma how are you", "Hello, how are you?"))
    }

    @Test
    fun cutOrChangedWordsAreRefused() {
        assertFalse(kept("kal 5 baje nahi nahi 6 baje aana", "Kal 6 baje aana."))
        assertFalse(kept("matlab mujhe wo wali file bhej do", "Mujhe wo file bhej do."))
        assertFalse(kept("mujhe page dikhao", "Mujhe lock dikhao."))
        assertFalse(kept("कल घर आना", "कल ऑफिस आना।"))
    }
}
