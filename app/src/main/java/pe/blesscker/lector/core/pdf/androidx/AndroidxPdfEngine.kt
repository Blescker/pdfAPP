package pe.blesscker.lector.core.pdf.androidx

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import androidx.pdf.PdfDocument
import androidx.pdf.PdfPasswordException
import androidx.pdf.SandboxedPdfLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import pe.blesscker.lector.core.pdf.OutlineItem
import pe.blesscker.lector.core.pdf.PageSize
import pe.blesscker.lector.core.pdf.PdfDoc
import pe.blesscker.lector.core.pdf.PdfEngine
import pe.blesscker.lector.core.pdf.PdfOpenException
import pe.blesscker.lector.core.pdf.PdfPasswordRequiredException
import pe.blesscker.lector.core.pdf.MatchRect
import pe.blesscker.lector.core.pdf.SearchMatch
import pe.blesscker.lector.core.pdf.SearchSnippets
import pe.blesscker.lector.core.pdf.pdfbox.PdfBoxOutline
import java.io.FileNotFoundException
import kotlin.math.roundToInt

/**
 * Motor basado en Jetpack PDF. El PDF se procesa en un servicio aislado (`isolatedProcess`), así
 * un archivo malicioso no puede tocar los datos de la app. En Android 15+ usa el PdfRenderer del
 * sistema; en Android 11–14 con extensión 13 usa PdfRendererPreV; en equipos más viejos, el
 * PdfRenderer clásico (sin contraseña ni búsqueda).
 */
class AndroidxPdfEngine(context: Context) : PdfEngine {
    private val loader = SandboxedPdfLoader(context.applicationContext, Dispatchers.IO)
    private val outlineReader = PdfBoxOutline(context)

    override suspend fun open(uri: Uri, password: String?): PdfDoc {
        val doc = try {
            loader.openDocument(uri, password)
        } catch (e: CancellationException) {
            throw e
        } catch (e: PdfPasswordException) {
            throw PdfPasswordRequiredException(wasWrongPassword = !password.isNullOrEmpty())
        } catch (e: FileNotFoundException) {
            throw PdfOpenException("No se encontró el archivo o ya no hay permiso para leerlo.", e)
        } catch (e: SecurityException) {
            throw PdfOpenException("Ya no hay permiso para leer este archivo. Ábrelo de nuevo.", e)
        } catch (e: Exception) {
            throw PdfOpenException("El archivo está dañado o no es un PDF válido.", e)
        }
        return AndroidxPdfDoc(doc) { outlineReader.read(uri, password) }
    }
}

/** Envoltura del documento; [document] solo lo usa el visor de este mismo paquete. */
class AndroidxPdfDoc internal constructor(
    internal val document: PdfDocument,
    private val readOutline: suspend () -> List<OutlineItem>,
) : PdfDoc {
    override val uri: Uri get() = document.uri
    override val pageCount: Int get() = document.pageCount

    override suspend fun pageSize(page: Int): PageSize {
        val info = document.getPageInfo(page)
        return PageSize(info.width, info.height)
    }

    override suspend fun renderThumbnail(page: Int, widthPx: Int): Bitmap {
        val size = pageSize(page)
        val height = (widthPx.toFloat() * size.heightPt / size.widthPt.coerceAtLeast(1)).roundToInt()
        return document.getPageBitmapSource(page).use { source ->
            source.getBitmap(Size(widthPx, height.coerceAtLeast(1)))
        }
    }

    override suspend fun search(query: String): List<SearchMatch> {
        val q = query.trim()
        if (q.isEmpty() || pageCount == 0) return emptyList()
        val results = document.searchDocument(q, 0 until pageCount)
        val out = ArrayList<SearchMatch>()
        val pages = (0 until results.size()).map { results.keyAt(it) to results.valueAt(it) }.sortedBy { it.first }
        for ((page, matches) in pages) {
            val text = runCatching { pageText(page) }.getOrDefault("")
            matches.forEachIndexed { i, m ->
                out += SearchMatch(
                    page = page,
                    rects = m.bounds.map { MatchRect(it.left, it.top, it.right, it.bottom) },
                    snippet = SearchSnippets.snippet(text, q, m.textStartIndex, i),
                )
            }
        }
        return out
    }

    private suspend fun pageText(page: Int): String =
        document.getPageContent(page)?.textContents?.joinToString("") { it.text }.orEmpty()

    override suspend fun hasText(): Boolean {
        val pages = 0 until minOf(pageCount, 5)
        return pages.any { p -> runCatching { pageText(p).any { it.isLetterOrDigit() } }.getOrDefault(true) }
    }

    override suspend fun outline(): List<OutlineItem> = try {
        readOutline()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        emptyList()
    }

    override fun close() = document.close()
}
