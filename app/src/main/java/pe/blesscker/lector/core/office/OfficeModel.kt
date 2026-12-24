package pe.blesscker.lector.core.office

/** Formatos de oficina que Lector muestra en vista simple. */
enum class OfficeFormat(val label: String, val isSheet: Boolean) {
    DOCX("Word", false),
    XLSX("Excel", true),
    ODT("Documento OpenDocument", false),
    ODS("Hoja OpenDocument", true),
}

enum class Align { START, CENTER, END, JUSTIFY }

/** Un trozo de texto con el mismo formato. */
data class TextRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
)

sealed interface Block

/**
 * Párrafo. [heading] 1..6 = título de ese nivel (0 = texto normal). [marker] = viñeta o número
 * de lista ("•", "3.", "b)"), con [level] de sangría.
 */
data class Para(
    val runs: List<TextRun>,
    val heading: Int = 0,
    val marker: String? = null,
    val level: Int = 0,
    val align: Align = Align.START,
) : Block {
    val text: String get() = runs.joinToString("") { it.text }
}

/** Celda de tabla: sus párrafos y cuántas columnas ocupa. */
data class TableCell(val paras: List<Para>, val span: Int = 1) {
    val text: String get() = paras.joinToString("\n") { it.text }
}

data class Table(val rows: List<List<TableCell>>) : Block {
    /** Columnas reales contando las celdas unidas. */
    val columns: Int get() = rows.maxOfOrNull { r -> r.sumOf { it.span } } ?: 0
}

/** Imagen dentro del zip ([path]) con su tamaño en puntos si el archivo lo dice. */
data class Picture(val path: String, val widthPt: Float? = null, val heightPt: Float? = null) : Block

/** Hoja de cálculo: filas de celdas ya convertidas a texto (como se verían). */
data class Sheet(val name: String, val rows: List<List<String>>, val truncated: Boolean = false) {
    val columns: Int get() = rows.maxOfOrNull { it.size } ?: 0
}

/**
 * Documento ya leído. Los de texto llenan [blocks]; las hojas de cálculo, [sheets].
 * [images] guarda los bytes de cada imagen usada, por su ruta en el zip.
 */
data class OfficeDocument(
    val format: OfficeFormat,
    val blocks: List<Block> = emptyList(),
    val sheets: List<Sheet> = emptyList(),
    val images: Map<String, ByteArray> = emptyMap(),
    /** Se dejó de leer algo por ser demasiado grande (se avisa en pantalla). */
    val truncated: Boolean = false,
) {
    val isEmpty: Boolean
        get() = if (format.isSheet) sheets.all { it.rows.isEmpty() } else blocks.isEmpty()
}

/** Errores que se explican al usuario tal cual. */
class OfficeException(message: String) : Exception(message)
