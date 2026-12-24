package pe.blesscker.lector.core.files

/** Qué visor abre cada archivo. */
enum class DocumentKind { PDF, IMAGE, TEXT, OFFICE, UNKNOWN }

object DocumentKinds {
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif")
    private val officeExtensions = setOf("docx", "docm", "xlsx", "xlsm", "odt", "ods")

    /** MIME de Word, Excel y OpenDocument que Lector abre en vista simple. */
    val OFFICE_MIMES = arrayOf(
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.oasis.opendocument.text",
        "application/vnd.oasis.opendocument.spreadsheet",
    )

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
            mime in OFFICE_MIMES || mime == "application/vnd.ms-word.document.macroenabled.12" ||
                mime == "application/vnd.ms-excel.sheet.macroenabled.12" -> return DocumentKind.OFFICE
        }
        val ext = displayName?.substringAfterLast('.', "")?.lowercase().orEmpty()
        return when {
            ext == "pdf" -> DocumentKind.PDF
            ext in imageExtensions -> DocumentKind.IMAGE
            ext == "txt" -> DocumentKind.TEXT
            ext in officeExtensions -> DocumentKind.OFFICE
            else -> DocumentKind.UNKNOWN
        }
    }

    /** Hoja de cálculo (Excel u OpenDocument) por su nombre; sirve para el ícono. */
    fun isSheet(displayName: String?): Boolean =
        displayName?.substringAfterLast('.', "")?.lowercase() in setOf("xlsx", "xlsm", "ods")

    /** "Manual.pdf" -> "Manual". Deja el nombre como está si no tiene extensión conocida. */
    fun titleOf(displayName: String): String {
        val dot = displayName.lastIndexOf('.')
        if (dot <= 0) return displayName
        val ext = displayName.substring(dot + 1).lowercase()
        return if (ext == "pdf" || ext in imageExtensions || ext in officeExtensions) displayName.substring(0, dot) else displayName
    }
}
