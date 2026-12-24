package pe.blesscker.lector.core.office

import org.xmlpull.v1.XmlPullParser
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

/**
 * Excel (.xlsx): hojas, textos compartidos y formato de números (fechas, porcentajes).
 * Las hojas se leen en streaming, sin armar el árbol, porque pueden ser enormes.
 */
class XlsxParser(private val entries: Map<String, ByteArray>, private val values: CellValues = CellValues()) {
    private val shared = ArrayList<String>()
    /** Índice de estilo de celda (s="n") -> tipo de número. */
    private val styleKinds = ArrayList<NumberKind>()
    private var date1904 = false

    fun parse(): OfficeDocument {
        val workbook = entries["xl/workbook.xml"] ?: throw OfficeException("Al libro de Excel le falta su contenido.")
        readShared()
        readStyles()
        val rels = HashMap<String, String>()
        entries["xl/_rels/workbook.xml.rels"]?.let { bytes ->
            for (r in XmlTree.parse(bytes).descendants().filter { it.name == "Relationship" }) {
                val id = r.attr("Id") ?: continue
                rels[id] = OfficeZip.resolve("xl", r.attr("Target") ?: continue)
            }
        }
        val root = XmlTree.parse(workbook)
        date1904 = root.descendants().firstOrNull { it.name == "workbookPr" }?.attr("date1904").let { it == "1" || it == "true" }
        val sheets = ArrayList<Sheet>()
        var truncated = false
        for (s in root.descendants().filter { it.name == "sheet" }) {
            if (s.attr("state") == "hidden" || s.attr("state") == "veryHidden") continue
            val path = rels[s.attr("id") ?: continue] ?: continue
            val bytes = entries[path] ?: continue
            val sheet = readSheet(s.attr("name") ?: "Hoja ${sheets.size + 1}", bytes)
            truncated = truncated || sheet.truncated
            sheets += sheet
        }
        return OfficeDocument(OfficeFormat.XLSX, sheets = sheets, truncated = truncated)
    }

    private fun readShared() {
        val bytes = entries["xl/sharedStrings.xml"] ?: return
        val p = XmlTree.newParser(bytes)
        val sb = StringBuilder()
        var inSi = false; var inT = false; var phonetic = 0
        while (true) {
            when (p.next()) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "si" -> { inSi = true; sb.setLength(0) }
                    "t" -> inT = inSi
                    "rPh" -> phonetic++
                }
                XmlPullParser.TEXT -> if (inT && phonetic == 0) sb.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "si" -> { shared += sb.toString(); inSi = false }
                    "t" -> inT = false
                    "rPh" -> phonetic--
                }
                XmlPullParser.END_DOCUMENT -> return
            }
        }
    }

    private fun readStyles() {
        val bytes = entries["xl/styles.xml"] ?: return
        val root = XmlTree.parse(bytes)
        val custom = HashMap<Int, String>()
        root.descendants().firstOrNull { it.name == "numFmts" }?.all("numFmt")?.forEach { f ->
            val id = f.attr("numFmtId")?.toIntOrNull() ?: return@forEach
            custom[id] = f.attr("formatCode").orEmpty()
        }
        val xfs = root.descendants().firstOrNull { it.name == "cellXfs" } ?: return
        for (xf in xfs.all("xf")) {
            val id = xf.attr("numFmtId")?.toIntOrNull() ?: 0
            styleKinds += CellValues.kindOf(id, custom[id])
        }
    }

    private fun readSheet(name: String, bytes: ByteArray): Sheet {
        val p = XmlTree.newParser(bytes)
        val rows = ArrayList<MutableList<String>>()
        var truncated = false
        var rowIndex = -1
        var col = 0
        var type: String? = null
        var style = 0
        var ref: String? = null
        val value = StringBuilder()
        var inValue = false
        var inInline = false
        var cellText: String? = null

        while (true) {
            when (p.next()) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "row" -> {
                        val r = p.getAttributeValue(null, "r")?.toIntOrNull()?.minus(1)
                        rowIndex = r ?: (rowIndex + 1)
                        col = 0
                    }
                    "c" -> {
                        ref = p.getAttributeValue(null, "r")
                        type = p.getAttributeValue(null, "t")
                        style = p.getAttributeValue(null, "s")?.toIntOrNull() ?: 0
                        value.setLength(0); cellText = null
                    }
                    "v" -> inValue = true
                    "is" -> inInline = true
                    "t" -> if (inInline) inValue = true
                    "rPh" -> if (inInline) inValue = false
                }
                XmlPullParser.TEXT -> if (inValue) value.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "v", "t" -> inValue = false
                    "is" -> inInline = false
                    "c" -> {
                        val c = ref?.let { CellValues.columnOf(it) } ?: col
                        col = c + 1
                        if (rowIndex >= MAX_ROWS || c >= MAX_COLS) { truncated = true; continue }
                        val raw = value.toString()
                        cellText = when (type) {
                            "s" -> raw.trim().toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
                            "inlineStr", "str" -> raw
                            "b" -> if (raw.trim() == "1") "VERDADERO" else "FALSO"
                            "e" -> raw
                            "d" -> raw.replace('T', ' ')
                            else -> raw.trim().toDoubleOrNull()?.let {
                                values.format(it, styleKinds.getOrNull(style) ?: NumberKind.GENERAL, date1904)
                            } ?: raw
                        }
                        if (cellText!!.isNotEmpty()) {
                            while (rows.size <= rowIndex) rows.add(ArrayList())
                            val row = rows[rowIndex]
                            while (row.size <= c) row.add("")
                            row[c] = cellText!!
                        }
                    }
                }
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return Sheet(name, Sheets.trim(rows), truncated)
    }

    companion object {
        const val MAX_ROWS = 5_000
        const val MAX_COLS = 200
    }
}

enum class NumberKind { GENERAL, DATE, TIME, DATETIME, PERCENT }

/** Convierte números de celda a texto como lo vería la persona. */
class CellValues(locale: Locale = Locale.getDefault()) {
    private val symbols = DecimalFormatSymbols.getInstance(locale)

    fun format(v: Double, kind: NumberKind, date1904: Boolean = false): String = when (kind) {
        NumberKind.DATE -> date(v, date1904)?.let { String.format(Locale.ROOT, "%02d/%02d/%04d", it.dayOfMonth, it.monthValue, it.year) } ?: number(v)
        NumberKind.DATETIME -> dateTime(v, date1904)?.let {
            String.format(Locale.ROOT, "%02d/%02d/%04d %02d:%02d", it.dayOfMonth, it.monthValue, it.year, it.hour, it.minute)
        } ?: number(v)
        NumberKind.TIME -> {
            val secs = Math.round((v - Math.floor(v)) * 86_400).toInt()
            String.format(Locale.ROOT, "%02d:%02d", secs / 3600 % 24, secs / 60 % 60)
        }
        NumberKind.PERCENT -> number(v * 100) + " %"
        NumberKind.GENERAL -> number(v)
    }

    fun number(v: Double): String {
        if (v.isNaN() || v.isInfinite()) return v.toString()
        val f = DecimalFormat(if (Math.abs(v) >= 1e15 || (v != 0.0 && Math.abs(v) < 1e-9)) "0.#####E0" else "0.##########", symbols)
        f.isGroupingUsed = false
        return f.format(v)
    }

    private fun date(v: Double, date1904: Boolean): LocalDate? = dateTime(v, date1904)?.toLocalDate()

    private fun dateTime(v: Double, date1904: Boolean): LocalDateTime? {
        if (v < 0 || v > 2_958_465) return null
        val base = if (date1904) LocalDateTime.of(1904, 1, 1, 0, 0) else LocalDateTime.of(1899, 12, 30, 0, 0)
        // Excel cuenta el 29/02/1900 que no existió: antes del 01/03/1900 hay un día de diferencia.
        val days = Math.floor(v).toLong().let { if (!date1904 && it < 61) it + 1 else it }
        val secs = Math.round((v - Math.floor(v)) * 86_400)
        return base.plusDays(days).plusSeconds(secs)
    }

    companion object {
        /** Tipo de número por el código de formato (los ids 14–22 y 45–47 son fechas/horas de serie). */
        fun kindOf(id: Int, code: String?): NumberKind {
            when (id) {
                14, 15, 16, 17 -> return NumberKind.DATE
                18, 19, 20, 21, 45, 46, 47 -> return NumberKind.TIME
                22 -> return NumberKind.DATETIME
                9, 10 -> return NumberKind.PERCENT
            }
            if (code.isNullOrBlank()) return NumberKind.GENERAL
            // Se quitan textos entre comillas, escapes y colores [Red] para mirar solo los códigos.
            val c = code.replace(Regex("\"[^\"]*\""), "").replace(Regex("\\\\."), "")
                .replace(Regex("\\[[^\\]]*\\]"), "").substringBefore(';').lowercase()
            if ('%' in c) return NumberKind.PERCENT
            val hasDate = c.any { it == 'd' || it == 'y' } || ('m' in c && 'h' !in c && 's' !in c)
            val hasTime = c.contains('h') || c.contains('s')
            return when {
                hasDate && hasTime -> NumberKind.DATETIME
                hasDate -> NumberKind.DATE
                hasTime -> NumberKind.TIME
                else -> NumberKind.GENERAL
            }
        }

        /** "B12" -> 1 (columna B). */
        fun columnOf(ref: String): Int {
            var n = 0
            for (ch in ref) {
                if (ch !in 'A'..'Z' && ch !in 'a'..'z') break
                n = n * 26 + (ch.uppercaseChar() - 'A' + 1)
            }
            return (n - 1).coerceAtLeast(0)
        }

        /** 0 -> "A", 27 -> "AB". */
        fun columnName(index: Int): String {
            var x = index + 1; val sb = StringBuilder()
            while (x > 0) { x--; sb.insert(0, 'A' + x % 26); x /= 26 }
            return sb.toString()
        }
    }
}

object Sheets {
    /** Quita filas y columnas vacías del final (las hojas suelen traer celdas con formato y sin texto). */
    fun trim(rows: List<List<String>>): List<List<String>> {
        val last = rows.indexOfLast { r -> r.any { it.isNotBlank() } }
        if (last < 0) return emptyList()
        val kept = rows.subList(0, last + 1)
        val cols = kept.maxOf { r -> r.indexOfLast { it.isNotBlank() } + 1 }
        return kept.map { r -> List(cols) { i -> r.getOrNull(i).orEmpty() } }
    }
}
