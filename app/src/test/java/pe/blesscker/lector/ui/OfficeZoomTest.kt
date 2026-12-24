package pe.blesscker.lector.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import pe.blesscker.lector.ui.office.OfficeZoom

class OfficeZoomTest {
    @Test fun zoomStaysInRange() {
        assertEquals(1.5f, OfficeZoom.next(1f, 1.5f), 0.001f)
        assertEquals(OfficeZoom.MAX, OfficeZoom.next(2.5f, 2f), 0.001f)
        assertEquals(OfficeZoom.MIN, OfficeZoom.next(0.7f, 0.5f), 0.001f)
    }
}
