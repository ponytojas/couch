package dev.ponytojas.couch.core

import org.junit.Assert.assertEquals
import org.junit.Test

class DockOrderTest {
    @Test
    fun mergeKeepsSavedOrderPrunesRemovedAppendsNew() {
        val merged = DockOrder.merge(listOf("c", "gone", "a"), listOf("a", "b", "c", "d"))
        assertEquals(listOf("c", "a", "b", "d"), merged)
    }

    @Test
    fun mergeWithNothingSavedUsesSystemOrder() {
        assertEquals(listOf("x", "y"), DockOrder.merge(emptyList(), listOf("x", "y")))
    }

    @Test
    fun mergeDropsDuplicates() {
        assertEquals(listOf("a", "b"), DockOrder.merge(listOf("a", "a"), listOf("a", "b")))
    }

    @Test
    fun moveByClampsAtEnds() {
        val l = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c") to 0, DockOrder.moveBy(l, 1, -1))
        assertEquals(l to 0, DockOrder.moveBy(l, 0, -1))
        assertEquals(listOf("b", "c", "a") to 2, DockOrder.moveBy(l, 0, 5))
    }

    @Test
    fun moveByRespectsLimit() {
        val l = listOf("a", "b", "c", "settings")
        assertEquals(listOf("b", "c", "a", "settings") to 2, DockOrder.moveBy(l, 0, 5, limit = 3))
    }

    @Test
    fun hiddenStayAtTheEnd() {
        val out = DockOrder.withHidden(listOf("b", "a"), listOf("a", "h", "b"), setOf("h"))
        assertEquals(listOf("b", "a", "h"), out)
    }
}
