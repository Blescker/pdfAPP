package pe.blesscker.lector.data.library

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import pe.blesscker.lector.core.files.DocumentKind
import pe.blesscker.lector.core.files.FileInfo
import java.io.File
import java.security.MessageDigest

/** Biblioteca local: recientes, favoritos, carpetas y miniaturas. Nada sale del teléfono. */
class LibraryRepository(private val context: Context, private val dao: LibraryDao) {

    val recents: Flow<List<DocumentEntity>> = dao.recents()
    val favorites: Flow<List<DocumentEntity>> = dao.favorites()
    val folders: Flow<List<FolderEntity>> = dao.folders()

    suspend fun recordOpened(info: FileInfo, now: Long = System.currentTimeMillis()) {
        val kind = when (info.kind) {
            DocumentKind.PDF -> KIND_PDF
            DocumentKind.IMAGE -> KIND_IMAGE
            DocumentKind.TEXT -> KIND_TEXT
            DocumentKind.OFFICE -> KIND_OFFICE
            else -> return
        }
        val key = info.uri.toString()
        val old = dao.get(key)
        dao.upsert(
            DocumentEntity(
                uri = key,
                name = info.displayName,
                kind = kind,
                mimeType = info.mimeType ?: old?.mimeType,
                sizeBytes = info.sizeBytes ?: old?.sizeBytes,
                pageCount = old?.pageCount ?: 0,
                lastPage = old?.lastPage ?: 0,
                lastOpened = now,
                favorite = old?.favorite ?: false,
                inRecents = true,
            ),
        )
    }

    suspend fun updateProgress(uri: Uri, page: Int, pageCount: Int) = dao.updateProgress(uri.toString(), page, pageCount)

    suspend fun setFavorite(uri: String, favorite: Boolean) {
        dao.setFavorite(uri, favorite)
        if (!favorite) cleanupIfUnused(uri)
    }

    suspend fun removeFromRecents(uri: String) {
        dao.hideFromRecents(uri)
        cleanupIfUnused(uri)
    }

    /** Borra la lista de recientes (los favoritos se quedan). */
    suspend fun clearRecents() {
        dao.clearRecents()
        dao.purgeHidden()
        withContext(Dispatchers.IO) { thumbDir().listFiles()?.forEach { it.delete() } }
    }

    /** Si ya no está en recientes ni en favoritos, se olvida por completo y se suelta el permiso. */
    private suspend fun cleanupIfUnused(uri: String) {
        val doc = dao.get(uri) ?: return
        if (doc.inRecents || doc.favorite) return
        dao.delete(uri)
        withContext(Dispatchers.IO) {
            thumbFile(uri).delete()
            runCatching {
                context.contentResolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    // --- Marcadores ---

    fun bookmarks(uri: Uri): Flow<List<BookmarkEntity>> = dao.bookmarks(uri.toString())
    suspend fun addBookmark(uri: Uri, page: Int, name: String) =
        dao.insertBookmark(BookmarkEntity(uri = uri.toString(), page = page, name = name, created = System.currentTimeMillis()))
    suspend fun renameBookmark(id: Long, name: String) = dao.renameBookmark(id, name)
    suspend fun deleteBookmark(id: Long) = dao.deleteBookmark(id)

    /** Miniatura chica de una imagen para la lista. */
    suspend fun ensureImageThumb(uri: Uri) = withContext(Dispatchers.IO) {
        if (thumbFile(uri.toString()).exists()) return@withContext
        runCatching {
            val src = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
            val bmp = android.graphics.ImageDecoder.decodeBitmap(src) { d, info, _ ->
                val w = info.size.width.coerceAtLeast(1)
                val scale = THUMB_WIDTH.toFloat() / w
                if (scale < 1f) d.setTargetSize(THUMB_WIDTH, (info.size.height * scale).toInt().coerceAtLeast(1))
                d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            }
            saveThumb(uri, bmp)
            bmp.recycle()
        }
    }

    // --- Carpetas (ACTION_OPEN_DOCUMENT_TREE, sin permisos de almacenamiento) ---

    suspend fun addFolder(treeUri: Uri, name: String) {
        runCatching { context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        dao.upsertFolder(FolderEntity(treeUri.toString(), name, System.currentTimeMillis()))
    }

    suspend fun removeFolder(treeUri: String) {
        dao.deleteFolder(treeUri)
        runCatching {
            context.contentResolver.releasePersistableUriPermission(Uri.parse(treeUri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    // --- Miniaturas en el almacenamiento interno de la app ---

    private fun thumbDir() = File(context.cacheDir, "miniaturas").apply { mkdirs() }
    fun thumbFile(uri: String) = File(thumbDir(), hash(uri) + ".webp")

    suspend fun hasThumb(uri: Uri): Boolean = withContext(Dispatchers.IO) { thumbFile(uri.toString()).exists() }

    suspend fun saveThumb(uri: Uri, bitmap: Bitmap) = withContext(Dispatchers.IO) {
        runCatching {
            val f = thumbFile(uri.toString())
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.outputStream().use { bitmap.compress(webpFormat(), 80, it) }
            tmp.renameTo(f)
        }
    }

    suspend fun loadThumb(uri: String): Bitmap? = withContext(Dispatchers.IO) {
        val f = thumbFile(uri)
        if (f.exists()) runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull() else null
    }

    companion object {
        const val KIND_PDF = "pdf"
        const val KIND_IMAGE = "image"
        const val KIND_TEXT = "text"
        const val KIND_OFFICE = "office"
        const val THUMB_WIDTH = 180

        fun hash(s: String): String = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }
    }
}

/** WEBP_LOSSY existe desde Android 11; antes, WEBP (que es con pérdida a calidad < 100). */
@Suppress("DEPRECATION")
private fun webpFormat(): Bitmap.CompressFormat =
    if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
