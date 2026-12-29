package com.deepugupta.wispr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class LouderTest {
    private fun tone(level: Int) = ShortArray(32000) { (if (it / 40 % 2 == 0) level else -level).toShort() }

    @Test
    fun quietIsTurnedUpAndHalvedTo16k() {
        val wav = ByteBuffer.wrap(Louder.amplify(tone(3000), 32000)!!).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(16000, wav.getInt(24))
        assertEquals(44 + 16000 * 2, wav.capacity())
        assertEquals(22937.0, abs(wav.getShort(44).toInt()).toDouble(), 5.0)
    }

    @Test
    fun loudAndSilentAreLeftAlone() {
        assertNull(Louder.amplify(tone(20000), 32000))
        assertNull(Louder.amplify(ShortArray(100), 32000))
    }

    @Test
    fun silenceAndSteadyNoiseAreNotVoice() {
        assertFalse(Louder.hasVoice(ShortArray(32000), 32000))
        assertFalse(Louder.hasVoice(tone(600), 32000))
    }

    @Test
    fun risingAndFallingSoundIsVoice() {
        val high = tone(900)
        val low = tone(60)
        val talk = ShortArray(32000) { if (it / 8000 % 2 == 0) high[it] else low[it] }
        assertTrue(Louder.hasVoice(talk, 32000))
        assertTrue(Louder.hasVoice(tone(20000), 32000))
    }
}
