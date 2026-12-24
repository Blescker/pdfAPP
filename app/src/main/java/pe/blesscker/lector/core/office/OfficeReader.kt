package pe.blesscker.lector.core.office

import java.io.InputStream

/** Abre un .docx, .xlsx, .odt u .ods y lo deja listo para mostrar. */
object OfficeReader {
    fun read(input: InputStream): OfficeDocument {
        val zip = OfficeZip.read(input) { name -> wanted(name) }
        val format = OfficeZip.detect(zip.entries)
            ?: throw OfficeException("No se reconoce el formato. Lector abre Word (.docx), Excel (.xlsx) y OpenDocument (.odt, .ods).")
        val doc = try {
            when (format) {
                OfficeFormat.DOCX -> DocxParser(zip.entries).parse()
                OfficeFormat.XLSX -> XlsxParser(zip.entries).parse()
                OfficeFormat.ODT -> OdfParser(zip.entries).parseText()
                OfficeFormat.ODS -> OdfParser(zip.entries).parseSheets()
            }
        } catch (e: OfficeException) {
            throw e
        } catch (e: org.xmlpull.v1.XmlPullParserException) {
            throw OfficeException("El archivo está dañado: no se pudo leer su contenido.")
        }
        return if (zip.skipped.isNotEmpty()) doc.copy(truncated = true) else doc
    }

    /** Solo lo que se usa: el XML del contenido y las imágenes. Lo demás ni se descomprime. */
    private fun wanted(name: String): Boolean {
        if (name == "mimetype" || name == "content.xml" || name == "styles.xml") return true
        if (name.startsWith("word/") || name.startsWith("xl/")) {
            if (name.endsWith(".xml") || name.endsWith(".rels")) {
                return !name.startsWith("xl/worksheets/_rels") && !name.contains("/theme/") && !name.startsWith("xl/pivot") &&
                    !name.startsWith("xl/charts/") && !name.startsWith("word/glossary/")
            }
            return name.startsWith("word/media/") && DocxParser.isRaster(name)
        }
        return name.startsWith("Pictures/") && DocxParser.isRaster(name)
    }
}
