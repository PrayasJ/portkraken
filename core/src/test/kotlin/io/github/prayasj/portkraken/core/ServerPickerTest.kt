package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.download.ServerPicker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerPickerTest {
    @Test fun `every server gets a turn, and the fast one the most`() {
        val picker = ServerPicker(listOf("a", "b", "c"))
        assertEquals(setOf("a", "b", "c"), (1..3).map { picker.take()!! }.toSet())
        picker.done("a", 1000, 100); picker.done("b", 1000, 10); picker.done("c", 1000, 100)
        val now = (1..12).map { picker.take()!! }.groupingBy { it }.eachCount()
        assertEquals(10, now["b"])
    }

    @Test fun `one that fails is left alone, and not asked twice for a piece`() {
        val picker = ServerPicker(listOf("a", "b"))
        val first = picker.take()!!
        picker.failed(first)
        val other = picker.take(setOf(first))!!
        assertTrue(other != first)
        picker.done(other, 1000, 10)
        repeat(5) { assertEquals(other, picker.take()!!.also { picker.done(it, 1000, 10) }) }
        assertNull(picker.take(setOf("a", "b")))
    }
}
