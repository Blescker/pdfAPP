package pe.blesscker.lector.data.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class LibraryFormatTest {
    private val zone = ZoneId.of("America/Lima")
    private fun ts(y: Int, m: Int, d: Int, h: Int = 12) = LocalDateTime.of(y, m, d, h, 0).atZone(zone).toInstant().toEpochMilli()
    private val now = ts(2026, 12, 24, 10) // jueves

    @Test fun relativeDays() {
        assertEquals("hoy", LibraryFormat.relativeDay(ts(2026, 12, 24, 1), now, zone))
        assertEquals("ayer", LibraryFormat.relativeDay(ts(2026, 12, 23, 23), now, zone))
        assertEquals("lunes", LibraryFormat.relativeDay(ts(2026, 12, 21), now, zone))
        assertEquals("12 mar", LibraryFormat.relativeDay(ts(2026, 3, 12), now, zone))
        assertEquals("12 mar 2024", LibraryFormat.relativeDay(ts(2024, 3, 12), now, zone))
    }

    @Test fun sizes() {
        assertEquals("512 B", LibraryFormat.size(512))
        assertEquals("20 KB", LibraryFormat.size(20 * 1024))
        assertEquals("2,1 MB", LibraryFormat.size((2.1 * 1024 * 1024).toLong()))
        assertEquals("3 MB", LibraryFormat.size(3L * 1024 * 1024))
        assertEquals("1,5 GB", LibraryFormat.size(1536L * 1024 * 1024))
    }

    @Test fun metaLine() {
        assertEquals("18 págs · 2,1 MB · hoy", LibraryFormat.meta(18, (2.1 * 1024 * 1024).toLong(), now, now, zone))
        assertEquals("1 pág · hoy", LibraryFormat.meta(1, null, now, now, zone))
        assertEquals("ayer", LibraryFormat.meta(0, 0, ts(2026, 12, 23), now, zone))
    }

    @Test fun progress() {
        assertEquals(34f / 120, LibraryFormat.progress(33, 120), 1e-6f)
        assertEquals(0f, LibraryFormat.progress(0, 1), 0f)
        assertEquals(1f, LibraryFormat.progress(500, 120), 0f)
    }

    private fun doc(uri: String, kind: String = LibraryRepository.KIND_PDF, pages: Int = 10, last: Int = 3) =
        DocumentEntity(uri = uri, name = uri, kind = kind, mimeType = null, sizeBytes = null, pageCount = pages, lastPage = last, lastOpened = 0)

    @Test fun continueReadingPicksFirstHalfRead() {
        val list = listOf(
            doc("img", kind = LibraryRepository.KIND_IMAGE),
            doc("nuevo", last = 0),
            doc("terminado", last = 9),
            doc("una", pages = 1, last = 0),
            doc("medio", last = 4),
            doc("otro", last = 5),
        )
        assertEquals("medio", LibraryFormat.continueReading(list)?.uri)
        assertNull(LibraryFormat.continueReading(list.take(4)))
    }

    @Test fun searchIgnoresAccentsAndCase() {
        assertTrue(LibraryFormat.matches("Resolución 2024.pdf", "resolucion"))
        assertTrue(LibraryFormat.matches("MANUAL", "manu"))
        assertTrue(LibraryFormat.matches("lo que sea", "  "))
        assertFalse(LibraryFormat.matches("Factura", "recibo"))
    }
}
