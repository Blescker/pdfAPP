package pe.blesscker.lector.core.files

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Decodifica un TXT: UTF-8 (con o sin BOM), UTF-16 con BOM, y si no es UTF-8 válido, Windows-1252. */
object TextDecoding {
    /** Bytes al final que empiezan un carácter UTF-8 que no se completa. */
    private fun incompleteTail(bytes: ByteArray, start: Int): Int {
        for (k in 1..minOf(3, bytes.size - start)) {
            val b = bytes[bytes.size - k].toInt() and 0xFF
            if (b and 0xC0 == 0x80) continue // byte de continuación: seguir buscando el inicio
            val need = when {
                b and 0xE0 == 0xC0 -> 2
                b and 0xF0 == 0xE0 -> 3
                b and 0xF8 == 0xF0 -> 4
                else -> 1
            }
            return if (need > k) k else 0
        }
        return 0
    }

    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0xFF && b1 == 0xFE) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            if (b0 == 0xFE && b1 == 0xFF) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val start = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) 3 else 0
        // Si el archivo se cortó a mitad de un carácter (al truncar), se ignoran esos bytes sueltos.
        val end = bytes.size - incompleteTail(bytes, start)
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes, start, end - start)).toString()
        } catch (e: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1252"))
        }
    }
}
