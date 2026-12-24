package pe.blesscker.lector.core.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import pe.blesscker.lector.core.pdf.PdfEngine
import pe.blesscker.lector.core.pdf.pdfbox.TreeFiles
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class ImageFormat(val label: String, val mime: String, val ext: String) {
    PNG("PNG", "image/png", "png"),
    JPG("JPG", "image/jpeg", "jpg"),
}

/** Exporta páginas a PNG o JPG con el motor del lector, en una carpeta elegida con el selector. */
class PageExport(context: Context, private val engine: PdfEngine) {
    private val app = context.applicationContext

    suspend fun export(
        uri: Uri,
        password: String?,
        pages: List<Int>,
        format: ImageFormat,
        dpi: Int,
        folder: Uri,
        baseName: String,
        progress: (Float) -> Unit,
    ): Int = withContext(Dispatchers.IO) {
        val created = ArrayList<Uri>()
        try {
            engine.open(uri, password).use { doc ->
                val digits = doc.pageCount.toString().length.coerceAtLeast(2)
                pages.forEachIndexed { i, page ->
                    coroutineContext.ensureActive()
                    val size = doc.pageSize(page)
                    val (w, _) = ExportMath.pixelSize(size.widthPt, size.heightPt, dpi)
                    val raw = doc.renderThumbnail(page, w)
                    val bmp = onWhite(raw)
                    try {
                        val name = "$baseName - página ${(page + 1).toString().padStart(digits, '0')}.${format.ext}"
                        val out = TreeFiles.create(app, folder, format.mime, name)
                        created += out
                        (app.contentResolver.openOutputStream(out, "wt") ?: error("No se pudo escribir «$name».")).use { o ->
                            val ok = when (format) {
                                ImageFormat.PNG -> bmp.compress(Bitmap.CompressFormat.PNG, 100, o)
                                ImageFormat.JPG -> bmp.compress(Bitmap.CompressFormat.JPEG, 90, o)
                            }
                            check(ok) { "No se pudo guardar la imagen." }
                        }
                    } finally {
                        if (bmp !== raw) bmp.recycle()
                        raw.recycle()
                    }
                    progress((i + 1f) / pages.size)
                }
            }
            created.size
        } catch (e: Throwable) {
            created.forEach { TreeFiles.delete(app, it) }
            throw e
        }
    }

    /** Las zonas sin pintar del PDF salen transparentes: se ponen sobre blanco, como en papel. */
    private fun onWhite(src: Bitmap): Bitmap {
        if (!src.hasAlpha()) return src
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply { drawColor(Color.WHITE); drawBitmap(src, 0f, 0f, null) }
        return out
    }
}

object ExportMath {
    /** Límite de píxeles por imagen (~40 MP, unos 160 MB en memoria) para no agotar la memoria. */
    const val MAX_PIXELS = 40_000_000L

    /** Tamaño en píxeles de una página de [wPt]×[hPt] puntos a [dpi], recortado a [MAX_PIXELS]. */
    fun pixelSize(wPt: Int, hPt: Int, dpi: Int): Pair<Int, Int> {
        var w = (wPt.coerceAtLeast(1) * dpi / 72f)
        var h = (hPt.coerceAtLeast(1) * dpi / 72f)
        val px = w * h
        if (px > MAX_PIXELS) {
            val s = sqrt(MAX_PIXELS / px)
            w *= s; h *= s
        }
        return w.roundToInt().coerceAtLeast(1) to h.roundToInt().coerceAtLeast(1)
    }
}
