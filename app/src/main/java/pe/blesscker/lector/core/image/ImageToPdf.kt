package pe.blesscker.lector.core.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pe.blesscker.lector.core.pdf.ImagePdfWriter
import pe.blesscker.lector.core.pdf.PdfPageLayouts
import pe.blesscker.lector.core.pdf.SheetSize
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Convierte una imagen en un PDF de una página. Todo en el teléfono. */
class ImageToPdf(private val context: Context) {

    /**
     * @param rotation grados (múltiplo de 90) que el usuario giró la imagen en el visor.
     * @param dest URI de ACTION_CREATE_DOCUMENT.
     */
    suspend fun convert(source: Uri, dest: Uri, rotation: Int, sheet: SheetSize) = withContext(Dispatchers.IO) {
        val decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, source)) { decoder, info, _ ->
            val (w, h) = ImageMath.targetSize(info.size.width, info.size.height, maxLongSide = PDF_LONG_SIDE)
            if (w != info.size.width || h != info.size.height) decoder.setTargetSize(w, h)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val rotated = rotateOnWhite(decoded, ((rotation % 360) + 360) % 360)
        if (rotated !== decoded) decoded.recycle()
        val jpeg = ByteArrayOutputStream().use { bytes ->
            rotated.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, bytes)
            bytes.toByteArray()
        }
        val page = ImagePdfWriter.Page(
            jpeg, rotated.width, rotated.height,
            PdfPageLayouts.forImage(rotated.width, rotated.height, sheet),
        )
        rotated.recycle()
        val out = context.contentResolver.openOutputStream(dest, "wt") ?: throw IOException("No se pudo escribir el archivo")
        out.buffered().use { ImagePdfWriter.write(listOf(page), it) }
    }

    /** Gira y aplana la transparencia sobre blanco (JPEG no tiene canal alfa). */
    private fun rotateOnWhite(src: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0 && !src.hasAlpha()) return src
        val swap = degrees == 90 || degrees == 270
        val w = if (swap) src.height else src.width
        val h = if (swap) src.width else src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(Color.WHITE)
            val m = Matrix().apply {
                postTranslate(-src.width / 2f, -src.height / 2f)
                postRotate(degrees.toFloat())
                postTranslate(w / 2f, h / 2f)
            }
            drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return out
    }

    companion object {
        /** ~300 ppp en un A4. */
        const val PDF_LONG_SIDE = 3508
        const val JPEG_QUALITY = 88
    }
}
