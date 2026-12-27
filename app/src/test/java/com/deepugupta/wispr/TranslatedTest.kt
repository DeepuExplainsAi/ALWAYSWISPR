package com.deepugupta.wispr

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
