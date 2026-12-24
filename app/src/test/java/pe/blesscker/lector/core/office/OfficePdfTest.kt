package pe.blesscker.lector.core.office

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaginationTest {
    @Test fun linesAreCutWhereThePageEnds() {
        val tops = intArrayOf(0, 14, 28, 42, 56) // 4 líneas de 14
        assertEquals(1, Pagination.lastLineThatFits(tops, 0, 30f))
        assertEquals(3, Pagination.lastLineThatFits(tops, 0, 100f))
        assertEquals(3, Pagination.lastLineThatFits(tops, 2, 28f))
        assertEquals(1, Pagination.lastLineThatFits(tops, 2, 10f)) // ni una: first - 1
    }

    @Test fun columnsFillTheWidthAndNarrowOnesKeepTheirMinimum() {
        val wide = Pagination.columnWidths(floatArrayOf(10f, 30f), 200f, 36f)
        assertEquals(200f, wide.sum(), 0.01f)
        assertTrue(wide[1] > wide[0])
        val tight = Pagination.columnWidths(floatArrayOf(5f, 900f, 900f), 300f, 36f)
        assertEquals(300f, tight.sum(), 0.01f)
        assertEquals(36f, tight[0], 0.01f)
        assertEquals(tight[1], tight[2], 0.01f)
        val many = Pagination.columnWidths(FloatArray(20) { 100f }, 200f, 36f)
        assertEquals(10f, many[0], 0.01f) // 20 columnas en 200: se reparten parejo
    }

    @Test fun sheetColumnsAreGroupedPerPage() {
        val g = Pagination.groupColumns(floatArrayOf(100f, 100f, 100f, 250f, 50f), 260f)
        assertEquals(listOf(0..1, 2..2, 3..3, 4..4), g)
        assertEquals(listOf(0..0), Pagination.groupColumns(floatArrayOf(900f), 260f))
        assertArrayEquals(intArrayOf(), Pagination.groupColumns(floatArrayOf(), 10f).single().toList().toIntArray())
    }
}
