package io.lldab.ossuary.ui.collection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionTest {
    private val order = listOf("a", "b", "c", "d", "e")

    @Test fun toggleAddsAndRemoves() {
        val s = Selection().toggle("b")
        assertEquals(setOf("b"), s.keys)
        assertTrue(s.active)
        val off = s.toggle("b")
        assertEquals(emptySet<String>(), off.keys)
        assertFalse(off.active)
    }

    @Test fun dragStartSelectsTheRowUnderTheFinger() {
        assertEquals(setOf("c"), Selection().dragStart(order, 2).keys)
    }

    @Test fun dragDownSelectsTheRange() {
        assertEquals(setOf("b", "c", "d"), Selection().dragStart(order, 1).dragTo(order, 3).keys)
    }

    @Test fun dragUpSelectsTheRange() {
        assertEquals(setOf("b", "c", "d"), Selection().dragStart(order, 3).dragTo(order, 1).keys)
    }

    @Test fun draggingBackShrinksTheRange() {
        val s = Selection().dragStart(order, 1).dragTo(order, 4).dragTo(order, 2)
        assertEquals(setOf("b", "c"), s.keys)
        assertEquals(setOf("b"), s.dragTo(order, 1).keys)
    }

    @Test fun earlierSelectionStaysThroughTheDrag() {
        val s = Selection().toggle("e").dragStart(order, 0).dragTo(order, 2).dragTo(order, 1)
        assertEquals(setOf("a", "b", "e"), s.keys)
    }

    @Test fun aRowInsideTheRangeSelectedBeforeStaysWhenTheRangeShrinks() {
        val s = Selection().toggle("c").dragStart(order, 0).dragTo(order, 3).dragTo(order, 0)
        assertEquals(setOf("a", "c"), s.keys)
    }

    @Test fun dragToWithoutDragStartChangesNothing() {
        val s = Selection().toggle("a")
        assertEquals(s, s.dragTo(order, 3))
    }

    @Test fun afterDragEndTheNextDragKeepsTheLastRange() {
        val s = Selection().dragStart(order, 0).dragTo(order, 1).dragEnd().dragStart(order, 3).dragTo(order, 4)
        assertEquals(setOf("a", "b", "d", "e"), s.keys)
    }

    @Test fun indexOutsideTheListIsClamped() {
        assertEquals(order.toSet(), Selection().dragStart(order, 0).dragTo(order, 99).keys)
    }

    @Test fun retainDropsKeysNoLongerShown() {
        assertEquals(setOf("a"), Selection().toggle("a").toggle("z").retain(order).keys)
    }

    @Test fun clearEmptiesEverything() {
        val s = Selection().dragStart(order, 0).dragTo(order, 2).clear()
        assertEquals(Selection(), s)
        assertFalse(s.active)
    }
}
