package pe.blesscker.lector.ui.reader

import android.graphics.Bitmap
import android.util.LruCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import pe.blesscker.lector.core.pdf.PdfDoc

/** Miniaturas de páginas en memoria, con pocas a la vez para no frenar al visor. */
class ThumbnailCache(private val doc: PdfDoc, private val widthPx: Int) {
    private val maxKb = (Runtime.getRuntime().maxMemory() / 1024 / 10).toInt()
    private val cache = object : LruCache<Int, Bitmap>(maxKb) {
        override fun sizeOf(key: Int, value: Bitmap) = value.allocationByteCount / 1024
    }
    private val permits = Semaphore(2)

    fun peek(page: Int): Bitmap? = cache.get(page)

    suspend fun get(page: Int): Bitmap? {
        cache.get(page)?.let { return it }
        return permits.withPermit {
            cache.get(page) ?: try {
                doc.renderThumbnail(page, widthPx).also { cache.put(page, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
    }

    fun clear() = cache.evictAll()
}
