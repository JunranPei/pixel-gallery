package com.pixel.gallery.ui.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoDragSelectionTest {
    @Test fun growingShrinkingAndReversingPreservesSelection() {
        val rows: List<Any> = List(10_000) { if (it % 17 == 0) "header" else it.toLong() }
        for (selecting in listOf(true, false)) {
            val anchor = 5000
            val initial = setOf(2L, 19L, 9999L, 12000L).let {
                if (selecting) it else it + anchor.toLong()
            }
            val drag = PhotoDragRangeSelection(rows, anchor, initial, anchor.toLong()) { it as? Long }
            var actual = initial
            for (end in listOf(anchor, 9999, 7000, anchor, 1, 4000)) {
                val range = (minOf(anchor, end)..maxOf(anchor, end)).mapNotNull { rows[it] as? Long }.toSet()
                actual = drag.update(end) ?: actual
                assertEquals(if (selecting) initial + range else initial - range, actual)
            }
            assertNull(drag.update(rows.size))
            assertNull(drag.update(-1))
        }
    }

    @Test fun adjacentRangeUpdateVisitsOnlyTheChangedItem() {
        val rows: List<Any> = List(10_000) { it.toLong() }
        var visited = 0
        val drag = PhotoDragRangeSelection(rows, 0, emptySet(), 0L) { visited++; it as Long }
        drag.update(8000)
        assertEquals(8001, visited)
        assertEquals(8002, drag.update(8001)?.size)
        assertEquals(8002, visited)
        assertEquals(8001, drag.update(8000)?.size)
        assertEquals(8003, visited)
    }

    @Test fun scrollDistanceRemainsTheSameAcrossRefreshRates() {
        val at60Hz = 60 * photoDragScrollDistance(300f, 16_666_667L)
        val at120Hz = 120 * photoDragScrollDistance(300f, 8_333_333L)
        assertEquals(300f, at60Hz, 0.001f)
        assertEquals(at60Hz, at120Hz, 0.001f)
        assertEquals(9.6f, photoDragScrollDistance(300f, 1_000_000_000L), 0.001f)
    }
}
