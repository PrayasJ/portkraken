package io.github.prayasj.portkraken.data

import org.junit.Test
import org.junit.Assert.assertEquals

class FeedbackBasesTest {
    @Test
    fun feedbackGoesToOurServerOnly() {
        assertEquals(listOf("https://ours.example/ports"), feedbackBases("https://ours.example/"))
        assertEquals(emptyList<String>(), feedbackBases(""))
    }
}
