package pe.blesscker.lector.core.files

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Datos básicos de un archivo abierto con el selector del sistema o con "Abrir con". */
data class FileInfo(
    val uri: Uri,
    val displayName: String,
    val mimeType: String?,
    val sizeBytes: Long?,
) {
    val kind: DocumentKind get() = DocumentKinds.detect(mimeType, displayName)
}

/**
 * Acceso a archivos solo por Storage Access Framework (regla 3): nunca pide permisos de
 * almacenamiento.
 */
class FileAccess(private val context: Context) {
    private val resolver: ContentResolver get() = context.contentResolver

    /**
     * Guarda el permiso del URI para poder reabrirlo después de reiniciar el teléfono.
     * Los URIs que llegan por "Abrir con" suelen traer solo permiso temporal; en ese caso
     * devuelve false y el archivo se lee mientras dure la sesión.
     */
    fun persistReadPermission(uri: Uri): Boolean = try {
        // Si el selector también dio escritura, se guarda: así "Guardar" en Anotar funciona
        // después de reabrir la app. Si no la dio, basta con la lectura.
        try {
            resolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (_: SecurityException) {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        true
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }

    suspend fun describe(uri: Uri): FileInfo = withContext(Dispatchers.IO) {
        var name: String? = null
        var size: Long? = null
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val s = c.getColumnIndex(OpenableColumns.SIZE)
                        if (n >= 0 && !c.isNull(n)) name = c.getString(n)
                        if (s >= 0 && !c.isNull(s)) size = c.getLong(s)
                    }
                }
        } catch (_: Exception) {
            // Algunos proveedores no responden a query(); se usa el último segmento del URI.
        }
        val mime = try { resolver.getType(uri) } catch (_: Exception) { null }
        FileInfo(
            uri = uri,
            displayName = name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Documento",
            mimeType = mime,
            sizeBytes = size,
        )
    }
}
