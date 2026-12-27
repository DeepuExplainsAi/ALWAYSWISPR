package com.deepugupta.wispr

import com.deepugupta.wispr.kb.Dict
import com.deepugupta.wispr.kb.Layouts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class DictTest {
    private val d = Dict().apply {
        load(File("src/advanced/assets/dict/en.txt").readLines().asSequence() + File("src/advanced/assets/dict/hinglish.txt").readLines())
    }

    @Test fun correctsSlips() {
        assertEquals("the", d.correct("teh"))
        assertEquals("The", d.correct("Teh"))
        assertEquals("don't", d.correct("dont"))
        assertEquals("I", d.correct("i"))
        assertEquals("because", d.correct("becuase"))
    }

    @Test fun leavesHinglishAlone() {
        for (w in "mujhe kal nahi hai kya karna accha theek yaar bhai matlab".split(' ')) assertNull("$w was changed", d.correct(w))
    }

    @Test fun spaceNeverRewritesHinglish() {
        for (w in "kshe rha kro nhi bta skta krna chiz jishshe krke rhe gya pta rkh gyi had".split(' ')) assertNull("$w was changed", d.autocorrect(w))
        assertEquals("the", d.autocorrect("teh"))
        assertEquals("don't", d.autocorrect("dont"))
        assertEquals("because", d.autocorrect("becuase"))
    }

    @Test fun everyKeyTypesOneLetter() {
        for (lang in Layouts.languages) for (shift in listOf(false, true))
            for (key in Layouts.letters(lang, shift, false, false).flatten()) if (!key.action) assert(key.id.length <= 2) { "${lang.code}: ${key.id}" }
    }

    @Test fun completesAndLearns() {
        assert("keyboard" in d.complete("keyboa"))
        d.learn("Deepu")
        assertEquals("Deepu", d.complete("deepu").first())
        assertNull(d.correct("deepu"))
    }

    @Test fun glides() {
        val keys = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").flatMapIndexed { y, r ->
            r.mapIndexed { x, c -> c to ((x + 0.5f + listOf(0f, 0.5f, 1.5f)[y]) * 100 to y * 150f + 75) }
        }.toMap()
        for (word in listOf("hello", "keyboard", "today", "please", "meeting")) {
            val corners = word.map { keys.getValue(it) }
            // the finger passes through many points between the letters
            val trace = corners.zipWithNext().flatMap { (a, b) -> (0..9).map { a.first + (b.first - a.first) * it / 10f to a.second + (b.second - a.second) * it / 10f } } + corners.last()
            val got = d.glide(trace, keys, 100f)
            assert(word in got) { "$word -> $got" }
        }
    }
}
