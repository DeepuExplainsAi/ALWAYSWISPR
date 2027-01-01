package com.deepugupta.wispr

import org.junit.Assert.assertEquals
import org.junit.Test

class DeleteKeyTest {
    @Test fun swipeSelectsCharacterByCharacter() {
        assertEquals(0, charsBack("hello", 0))
        assertEquals(2, charsBack("hello", 2))
        assertEquals(5, charsBack("hello", 50))
        assertEquals(2, charsBack("a😀", 1))
    }
}
