package com.deepugupta.wispr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AiStreamTest {
    private val delta = """data: {"type":"response.output_text.delta","delta":"Hello"}"""

    @Test fun finishedStreamGivesTheText() =
        assertEquals("Hello", Ai.read("$delta\n\ndata: {\"type\":\"response.completed\"}\n"))

    @Test fun cutStreamIsAFailure() {
        assertThrows(GroqError::class.java) { Ai.read(delta) }
    }
}
