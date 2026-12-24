package pe.blesscker.lector.core.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import pe.blesscker.lector.core.pdf.pdfbox.PdfBoxInit
import java.io.IOException
import kotlin.math.roundToInt

/** Lee las imágenes del lienzo: tamaño real y una versión liviana para la pantalla. */
class CanvasImages(private val context: Context) {

    data class Loaded(val width: Int, val height: Int, val preview: Bitmap)

    /** Decodifica con el giro EXIF ya aplicado y el lado largo a lo más [maxSide] px. */
    suspend fun load(uri: Uri, maxSide: Int = PREVIEW_SIDE): Loaded = withContext(Dispatchers.IO) {
        var w = 0; var h = 0
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
            w = info.size.width; h = info.size.height
            val k = minOf(1f, maxSide.toFloat() / maxOf(w, h))
            if (k < 1f) d.setTargetSize((w * k).roundToInt().coerceAtLeast(1), (h * k).roundToInt().coerceAtLeast(1))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        Loaded(w, h, bmp)
    }

    companion object { const val PREVIEW_SIDE = 1600 }
}

/** Escribe las páginas del lienzo en un PDF nuevo con PdfBox, respetando posiciones en mm. */
class CanvasPdfWriter(private val context: Context) {

    suspend fun write(sheet: Sheet, pages: List<CanvasPage>, quality: CanvasQuality, dest: Uri, progress: (Float) -> Unit) =
        withContext(Dispatchers.IO) {
            PdfBoxInit.ensure(context)
            val total = pages.sumOf { it.items.size }.coerceAtLeast(1)
            var done = 0
            PDDocument().use { doc ->
                for (page in pages) {
                    val size = CanvasLayout.pageSize(sheet, page)
                    val pdPage = PDPage(PDRectangle(size.width / CanvasLayout.MM_PER_PT, size.height / CanvasLayout.MM_PER_PT))
                    doc.addPage(pdPage)
                    PDPageContentStream(doc, pdPage).use { cs ->
                        for (item in page.items) {
                            currentCoroutineContext().ensureActive()
                            val bmp = decode(item, quality)
                            val image = JPEGFactory.createFromImage(doc, bmp, quality.jpeg / 100f)
                            bmp.recycle()
                            val m = CanvasLayout.pdfMatrix(item, size.height)
                            cs.drawImage(image, Matrix(m[0], m[1], m[2], m[3], m[4], m[5]))
                            done++
                            progress(done.toFloat() / total)
                        }
                    }
                }
                val out = context.contentResolver.openOutputStream(dest, "wt")
                    ?: throw IOException("No se pudo escribir el archivo")
                out.buffered().use { doc.save(it) }
            }
        }

    /** La parte recortada, a los píxeles justos para la calidad, sobre blanco (JPEG no tiene alfa). */
    private fun decode(item: CanvasItem, quality: CanvasQuality): Bitmap {
        val k = CanvasExport.decodeScale(item, quality)
        val tw = (item.pixelWidth * k).roundToInt().coerceAtLeast(1)
        val th = (item.pixelHeight * k).roundToInt().coerceAtLeast(1)
        val src = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, Uri.parse(item.source))) { d, _, _ ->
            if (k < 1f) d.setTargetSize(tw, th)
            val c = item.crop
            if (c != Crop.FULL) {
                d.crop = Rect(
                    (c.left * tw).roundToInt(), (c.top * th).roundToInt(),
                    (c.right * tw).roundToInt().coerceAtMost(tw), (c.bottom * th).roundToInt().coerceAtMost(th),
                )
            }
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        if (!src.hasAlpha()) return src
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply { drawColor(Color.WHITE); drawBitmap(src, 0f, 0f, null) }
        src.recycle()
        return out
    }
}
