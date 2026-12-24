package pe.blesscker.lector.core.office

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/**
 * Lee las entradas de un zip a memoria, con topes para no caer con archivos gigantes o "bombas zip"
 * (pocos KB que se descomprimen a GB).
 */
object OfficeZip {
    const val MAX_ENTRY = 40L * 1024 * 1024
    const val MAX_TOTAL = 160L * 1024 * 1024

    private val OLE_MAGIC = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte())

    /** Lee las entradas que [wanted] acepta. Las que pasan el tope individual se saltan y quedan en [Result.skipped]. */
    fun read(input: InputStream, wanted: (String) -> Boolean = { true }): Result {
        val buffered = BufferedInputStream(input)
        buffered.mark(8)
        val head = ByteArray(4)
        val n = buffered.read(head)
        buffered.reset()
        if (n == 4 && head.contentEquals(OLE_MAGIC)) {
            throw OfficeException(
                "Este archivo tiene contraseña o es del formato antiguo (.doc / .xls). " +
                    "Lector solo abre .docx, .xlsx, .odt y .ods sin contraseña.",
            )
        }
        val entries = HashMap<String, ByteArray>()
        val skipped = mutableListOf<String>()
        var total = 0L
        try {
            ZipInputStream(buffered).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    val name = e.name.trimStart('/')
                    if (e.isDirectory || !wanted(name)) continue
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(64 * 1024)
                    var size = 0L
                    var tooBig = false
                    while (true) {
                        val r = zip.read(buf)
                        if (r < 0) break
                        size += r
                        if (size > MAX_ENTRY || total + size > MAX_TOTAL) { tooBig = true; break }
                        out.write(buf, 0, r)
                    }
                    if (tooBig) { skipped += name; continue }
                    total += size
                    entries[name] = out.toByteArray()
                }
            }
        } catch (e: ZipException) {
            if (entries.isEmpty()) throw OfficeException("El archivo está dañado o no es un documento de Office.")
        }
        if (entries.isEmpty() && skipped.isEmpty()) throw OfficeException("El archivo está dañado o no es un documento de Office.")
        return Result(entries, skipped)
    }

    class Result(val entries: Map<String, ByteArray>, val skipped: List<String>)

    /** Qué formato es mirando lo que hay dentro (el nombre o el MIME pueden mentir). */
    fun detect(entries: Map<String, ByteArray>): OfficeFormat? {
        val mimetype = entries["mimetype"]?.toString(Charsets.US_ASCII)?.trim()
        return when {
            "word/document.xml" in entries || entries.keys.any { it.startsWith("word/") } -> OfficeFormat.DOCX
            "xl/workbook.xml" in entries -> OfficeFormat.XLSX
            mimetype == "application/vnd.oasis.opendocument.text" -> OfficeFormat.ODT
            mimetype == "application/vnd.oasis.opendocument.spreadsheet" -> OfficeFormat.ODS
            mimetype?.startsWith("application/vnd.oasis.opendocument.text") == true -> OfficeFormat.ODT
            else -> null
        }
    }

    /** Resuelve "media/a.png" relativo a "word/" y normaliza "../". */
    fun resolve(base: String, target: String): String {
        if (target.startsWith("/")) return target.trimStart('/')
        val parts = (if (base.isEmpty()) emptyList() else base.trimEnd('/').split('/')).toMutableList()
        for (p in target.split('/')) {
            when (p) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts += p
            }
        }
        return parts.joinToString("/")
    }
}
