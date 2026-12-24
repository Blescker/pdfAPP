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
import pe.blesscker.lector.core.pdf.SearchHit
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
        return AndroidxPdfDoc(doc)
    }
}

/** Envoltura del documento; [document] solo lo usa el visor de este mismo paquete. */
class AndroidxPdfDoc internal constructor(internal val document: PdfDocument) : PdfDoc {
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

    override suspend fun search(query: String): List<SearchHit> {
        if (query.isBlank() || pageCount == 0) return emptyList()
        val results = document.searchDocument(query, 0 until pageCount)
        return (0 until results.size()).map { i ->
            SearchHit(page = results.keyAt(i), matchesOnPage = results.valueAt(i).size)
        }.sortedBy { it.page }
    }

    // androidx.pdf no expone el outline. En la Fase 3 se lee con PdfBox detrás de esta interfaz.
    override suspend fun outline(): List<OutlineItem> = emptyList()

    override fun close() = document.close()
}
