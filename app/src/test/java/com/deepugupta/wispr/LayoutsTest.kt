package com.deepugupta.wispr

import com.deepugupta.wispr.kb.Layouts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutsTest {
    @Test
    fun numberPadIsFourColumns() {
        for (abc in listOf(true, false)) assertTrue(Layouts.numbers(abc).all { it.size == 4 })
    }

    @Test
    fun repeatedPairsAreSuggested() {
        val d = com.deepugupta.wispr.kb.Dict()
        d.follow("kya", "kar")
        assertTrue(d.after("kya").isEmpty())
        d.follow("Kya", "kar")
        assertEquals(listOf("kar"), d.after("kya"))
    }

    @Test
    fun everyLanguageHasKeys() {
        assertEquals(Layouts.languages.size, Layouts.languages.map { it.code }.distinct().size)
        for (lang in Layouts.languages.filter { it.code != "hi" }) for (shift in listOf(false, true))
            assertTrue(lang.code, Layouts.letters(lang, shift, false, true).all { row -> row.isNotEmpty() && row.all { it.id.isNotEmpty() } })
    }
}
