package pe.blesscker.lector.core.pdf

import android.graphics.Bitmap
import android.net.Uri

/**
 * Interfaz propia sobre el motor de PDF para no atar la app a androidx.pdf (que sigue en beta y
 * tiene APIs @ExperimentalPdfApi). Toda referencia a androidx.pdf vive en `core.pdf.androidx`.
 */
interface PdfEngine {
    /**
     * Abre el documento. Lanza [PdfPasswordRequiredException] si está protegido y la contraseña
     * falta o no es correcta, y [PdfOpenException] si el archivo está dañado o no se puede leer.
     */
    suspend fun open(uri: Uri, password: String? = null): PdfDoc
}

interface PdfDoc : AutoCloseable {
    val uri: Uri
    val pageCount: Int

    /** Tamaño de la página en puntos PDF (1/72 de pulgada). */
    suspend fun pageSize(page: Int): PageSize

    /** Renderiza la página completa a [widthPx] de ancho, manteniendo la proporción. */
    suspend fun renderThumbnail(page: Int, widthPx: Int): Bitmap

    /** Busca [query] en todo el documento (vacío si el PDF es un escaneo sin texto). */
    suspend fun search(query: String): List<SearchHit>

    /** Índice del documento (outline). Vacío si el PDF no tiene o el motor no lo expone. */
    suspend fun outline(): List<OutlineItem>
}

data class PageSize(val widthPt: Int, val heightPt: Int)

data class SearchHit(val page: Int, val matchesOnPage: Int)

data class OutlineItem(val title: String, val page: Int, val level: Int)

class PdfPasswordRequiredException(val wasWrongPassword: Boolean) : Exception()

class PdfOpenException(message: String, cause: Throwable? = null) : Exception(message, cause)
