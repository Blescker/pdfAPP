package pe.blesscker.lector.core.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/** Guarda, endereza y filtra las fotos del escáner. Todo en la caché de la app. */
class ScanProcessor(private val context: Context) {
    private val dir: File get() = File(context.cacheDir, "scan").apply { mkdirs() }

    /** Borra lo que quedó de escaneos de hace más de un día. */
    suspend fun cleanOld() = withContext(Dispatchers.IO) {
        val limit = System.currentTimeMillis() - 24L * 3600 * 1000
        dir.listFiles()?.filter { it.lastModified() < limit }?.forEach { it.delete() }
    }

    /** Guarda la foto (ya derecha) con el lado largo a lo más [ORIGINAL_SIDE]. */
    suspend fun saveOriginal(photo: Bitmap, id: Long): File = withContext(Dispatchers.IO) {
        val k = minOf(1f, ORIGINAL_SIDE.toFloat() / max(photo.width, photo.height))
        val scaled = if (k < 1f) Bitmap.createScaledBitmap(photo, (photo.width * k).roundToInt(), (photo.height * k).roundToInt(), true) else photo
        val f = File(dir, "orig_${System.currentTimeMillis()}_$id.jpg")
        f.outputStream().buffered().use { scaled.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        if (scaled !== photo) scaled.recycle()
        f
    }

    /** Busca el documento en la foto guardada (más precisa que el cuadro de la vista previa). */
    suspend fun detect(original: File): Quad? = withContext(Dispatchers.Default) {
        val bmp = decode(original, 640) ?: return@withContext null
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val g = Gray.fromArgb(bmp.width, bmp.height, px)
        bmp.recycle()
        EdgeDetector.detect(g)
    }

    /** Endereza la hoja con [quad] (normalizado), aplica [filter] y guarda el JPEG resultante. */
    suspend fun render(original: File, quad: Quad, filter: ScanFilter, id: Long, version: Int): File = withContext(Dispatchers.Default) {
        val src = decode(original, ORIGINAL_SIDE) ?: error("No se pudo leer la foto")
        val q = quad.scale(src.width.toFloat(), src.height.toFloat())
        val (w, h) = ScanGeometry.outputSize(q, OUTPUT_SIDE)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val m = Matrix()
        val from = floatArrayOf(q.tl.x, q.tl.y, q.tr.x, q.tr.y, q.br.x, q.br.y, q.bl.x, q.bl.y)
        val to = floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat())
        m.setPolyToPoly(from, 0, to, 0, 4)
        Canvas(out).apply {
            drawColor(android.graphics.Color.WHITE)
            drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        }
        src.recycle()
        if (filter != ScanFilter.ORIGINAL) {
            val px = IntArray(w * h)
            out.getPixels(px, 0, w, 0, 0, w, h)
            ScanFilters.apply(filter, w, h, px)
            out.setPixels(px, 0, w, 0, 0, w, h)
        }
        val f = File(dir, "page_${id}_v$version.jpg")
        withContext(Dispatchers.IO) { f.outputStream().buffered().use { out.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        out.recycle()
        f
    }

    /** Lee un archivo con el lado largo a lo más [maxSide] (submuestreo de potencia de 2 y luego escala). */
    fun decode(file: File, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val k = maxSide.toFloat() / max(bmp.width, bmp.height)
        if (k >= 1f) return bmp
        return Bitmap.createScaledBitmap(bmp, (bmp.width * k).roundToInt(), (bmp.height * k).roundToInt(), true).also { if (it !== bmp) bmp.recycle() }
    }

    companion object {
        const val ORIGINAL_SIDE = 3000
        /** ~250 ppp en una hoja A4; mantiene la imagen integral del filtro dentro de Int. */
        const val OUTPUT_SIDE = 2400
    }
}
