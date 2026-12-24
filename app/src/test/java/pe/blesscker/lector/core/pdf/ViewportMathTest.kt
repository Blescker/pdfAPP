package pe.blesscker.lector.core.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ViewportMathTest {
    @Test fun fitZooms() {
        assertEquals(2f, ViewportMath.fitWidthZoom(1224f, 612f), 0.001f)
        // A4 en un teléfono 1080x2000: limita el ancho.
        assertEquals(1080f / 595f, ViewportMath.fitPageZoom(1080f, 2000f, 595f, 842f), 0.001f)
        // En horizontal limita el alto.
        assertEquals(1000f / 842f, ViewportMath.fitPageZoom(2000f, 1000f, 595f, 842f), 0.001f)
    }

    @Test fun currentPageIsMostVisible() {
        val slots = listOf(PageSlot(3, -900f, 300f), PageSlot(4, 320f, 1500f))
        assertEquals(4, ViewportMath.currentPage(slots, 0f, 2000f))
        assertEquals(3, ViewportMath.currentPage(listOf(PageSlot(3, -100f, 1700f), PageSlot(4, 1720f, 3000f)), 0f, 2000f))
        assertNull(ViewportMath.currentPage(emptyList(), 0f, 2000f))
    }

    @Test fun barsAreNotCountedAsVisible() {
        // La página 0 asoma bajo la barra superior (0..200); la 1 llena el resto.
        val slots = listOf(PageSlot(0, -1500f, 600f), PageSlot(1, 620f, 2700f))
        assertEquals(0, ViewportMath.currentPage(slots, 0f, 1000f))
        assertEquals(1, ViewportMath.currentPage(slots, 400f, 2400f))
    }

    @Test fun snapGoesForwardAfterSmallSwipe() {
        assertEquals(6, ViewportMath.snapTarget(5, 5, 400f, 2000f, 10))
        assertEquals(4, ViewportMath.snapTarget(5, 5, -400f, 2000f, 10))
    }

    @Test fun snapStaysOnTinyMovement() {
        assertEquals(5, ViewportMath.snapTarget(5, 5, 100f, 2000f, 10))
    }

    @Test fun snapUsesMostVisibleWhenAlreadyMoved() {
        assertEquals(7, ViewportMath.snapTarget(5, 7, 4000f, 2000f, 10))
    }

    @Test fun snapStaysInBounds() {
        assertEquals(9, ViewportMath.snapTarget(9, 9, 900f, 2000f, 10))
        assertEquals(0, ViewportMath.snapTarget(0, 0, -900f, 2000f, 10))
    }

    @Test fun slider() {
        assertEquals(0, ViewportMath.sliderToPage(1f, 120))
        assertEquals(33, ViewportMath.sliderToPage(34.6f, 120))
        assertEquals(119, ViewportMath.sliderToPage(500f, 120))
        assertEquals(0, ViewportMath.sliderToPage(3f, 0))
    }
}
