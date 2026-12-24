package pe.blesscker.lector.core.files

/** Qué visor abre cada archivo. */
enum class DocumentKind { PDF, IMAGE, TEXT, UNKNOWN }

object DocumentKinds {
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif")

    /**
     * Decide el tipo por MIME y, si el MIME es genérico o falta (pasa con WhatsApp, Telegram o
     * gestores de archivos), por la extensión del nombre.
     */
    fun detect(mimeType: String?, displayName: String?): DocumentKind {
        val mime = mimeType?.lowercase()?.substringBefore(';')?.trim()
        when {
            mime == "application/pdf" || mime == "application/x-pdf" -> return DocumentKind.PDF
            mime != null && mime.startsWith("image/") -> return DocumentKind.IMAGE
            mime == "text/plain" -> return DocumentKind.TEXT
        }
        val ext = displayName?.substringAfterLast('.', "")?.lowercase().orEmpty()
        return when {
            ext == "pdf" -> DocumentKind.PDF
            ext in imageExtensions -> DocumentKind.IMAGE
            ext == "txt" -> DocumentKind.TEXT
            else -> DocumentKind.UNKNOWN
        }
    }

    /** "Manual.pdf" -> "Manual". Deja el nombre como está si no tiene extensión conocida. */
    fun titleOf(displayName: String): String {
        val dot = displayName.lastIndexOf('.')
        if (dot <= 0) return displayName
        val ext = displayName.substring(dot + 1).lowercase()
        return if (ext == "pdf" || ext in imageExtensions) displayName.substring(0, dot) else displayName
    }
}
