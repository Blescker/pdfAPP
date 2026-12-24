package pe.blesscker.lector.core.files

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Un elemento dentro de una carpeta elegida con ACTION_OPEN_DOCUMENT_TREE. */
data class FolderItem(
    val uri: Uri,
    val documentId: String,
    val name: String,
    val mimeType: String?,
    val sizeBytes: Long?,
    val modified: Long?,
    val isDirectory: Boolean,
) {
    val kind: DocumentKind get() = DocumentKinds.detect(mimeType, name)
}

/** Lista carpetas con DocumentsContract: solo lo que el usuario eligió, sin permisos de almacenamiento. */
class FolderBrowser(private val context: Context) {

    fun rootDocumentId(treeUri: Uri): String = DocumentsContract.getTreeDocumentId(treeUri)

    suspend fun displayName(treeUri: Uri): String = withContext(Dispatchers.IO) {
        val doc = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocumentId(treeUri))
        runCatching {
            context.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: treeUri.lastPathSegment?.substringAfterLast(':')?.ifBlank { null } ?: "Carpeta"
    }

    /** Subcarpetas, PDF, imágenes y TXT de [documentId]. Lanza SecurityException si se perdió el permiso. */
    suspend fun list(treeUri: Uri, documentId: String): List<FolderItem> = withContext(Dispatchers.IO) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val out = ArrayList<FolderItem>()
        context.contentResolver.query(children, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                if (name.startsWith(".")) continue
                val mime = c.getString(2)
                out += FolderItem(
                    uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id),
                    documentId = id,
                    name = name,
                    mimeType = mime,
                    sizeBytes = if (c.isNull(3)) null else c.getLong(3),
                    modified = if (c.isNull(4)) null else c.getLong(4),
                    isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                )
            }
        }
        FolderSorting.visibleSorted(out)
    }
}

object FolderSorting {
    /** Carpetas primero, luego PDF, imágenes y TXT; cada grupo por nombre. Lo demás se oculta. */
    fun visibleSorted(items: List<FolderItem>): List<FolderItem> = items
        .filter { it.isDirectory || it.kind != DocumentKind.UNKNOWN }
        .sortedWith(compareBy<FolderItem>({ !it.isDirectory }, { it.name.lowercase() }))
}
