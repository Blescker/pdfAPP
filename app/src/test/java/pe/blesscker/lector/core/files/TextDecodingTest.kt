package pe.blesscker.lector.core.files

import org.junit.Assert.assertEquals
import org.junit.Test

class TextDecodingTest {
    @Test fun utf8WithAndWithoutBom() {
        assertEquals("Año", TextDecoding.decode("Año".toByteArray()))
        assertEquals("Año", TextDecoding.decode(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Año".toByteArray()))
    }
    @Test fun utf16Bom() {
        assertEquals("Hola ñ", TextDecoding.decode(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Hola ñ".toByteArray(Charsets.UTF_16LE)))
    }
    @Test fun latinFallback() {
        assertEquals("canción", TextDecoding.decode("canción".toByteArray(charset("windows-1252"))))
    }
    @Test fun truncatedMultibyteAtEnd() {
        val b = "abc ñ".toByteArray()
        assertEquals("abc ", TextDecoding.decode(b.copyOf(b.size - 1)))
    }
}
