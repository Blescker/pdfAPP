package pe.blesscker.lector.core.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingPositionTest {
    @Test fun roundTrip() {
        val p = ReadingPosition(33, 120.5f, 410.25f, 1.75f)
        val back = ReadingPosition.decode(p.encode())!!
        assertEquals(33, back.page)
        assertEquals(120.5f, back.x, 0.01f)
        assertEquals(410.25f, back.y, 0.01f)
        assertEquals(1.75f, back.zoomRelative, 0.001f)
        assertTrue(back.hasPoint)
    }
    @Test fun pageOnly() {
        val back = ReadingPosition.decode(ReadingPosition(4).encode())!!
        assertEquals(4, back.page)
        assertFalse(back.hasPoint)
    }
    @Test fun garbageIsIgnored() {
        assertNull(ReadingPosition.decode(null))
        assertNull(ReadingPosition.decode(""))
        assertNull(ReadingPosition.decode("v2;1;2;3;4"))
        assertNull(ReadingPosition.decode("v1;-3;0;0;1"))
    }
    @Test fun zoomIsClamped() {
        assertEquals(ReadingPosition.MAX_RELATIVE_ZOOM, ReadingPosition.decode("v1;0;0;0;999")!!.zoomRelative)
        assertEquals(1f, ReadingPosition.decode("v1;0;0;0;-1")!!.zoomRelative)
    }
}
