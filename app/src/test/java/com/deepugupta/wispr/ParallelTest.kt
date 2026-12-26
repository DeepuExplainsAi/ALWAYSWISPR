package com.deepugupta.wispr

import org.junit.Assert.assertEquals
import org.junit.Test

class ParallelTest {
    @Test
    fun repeatedSentencesGetTheirOwnLines() = assertEquals(
        "- Mujhe nahi pata hai ki tum kya soch rahe ho.\n- Mujhe yeh bhi nahi pata hai ki tum kya nahi soch rahe ho.",
        Parallel.layout("Mujhe nahi pata hai ki tum kya soch rahe ho, mujhe yeh bhi nahi pata hai ki tum kya nahi soch rahe ho.")
    )

    @Test
    fun ordinaryTextIsLeftAlone() {
        val s = "Kal main office jaunga, aur shaam ko tumse milunga. Theek hai?"
        assertEquals(s, Parallel.layout(s))
    }
}
