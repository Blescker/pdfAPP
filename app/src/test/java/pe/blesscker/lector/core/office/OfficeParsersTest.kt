package pe.blesscker.lector.core.office

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OfficeParsersTest {
    private fun read(bytes: ByteArray) = OfficeReader.read(bytes.inputStream())

    @Test fun docxKeepsHeadingsFormattingListsTablesAndImages() {
        val doc = read(OfficeFixtures.docx())
        assertEquals(OfficeFormat.DOCX, doc.format)
        val b = doc.blocks
        val title = b[0] as Para
        assertEquals("Informe mensual", title.text)
        assertEquals(1, title.heading)

        val p = b[1] as Para
        assertEquals("Texto en negrita y cursiva\tfin.", p.text)
        assertEquals(Align.JUSTIFY, p.align)
        assertTrue(p.runs.first { it.text == "en negrita" }.bold)
        val cursiva = p.runs.first { it.text.contains("cursiva") }
        assertTrue(cursiva.italic); assertFalse(cursiva.bold)

        // Dos párrafos vacíos seguidos dejan una sola separación.
        assertEquals(Para(emptyList()), b[2])
        val items = b.filterIsInstance<Para>().filter { it.marker != null }
        assertEquals(listOf("1." to "Primero", "2." to "Segundo", "a)" to "Detalle", "•" to "Viñeta"), items.map { it.marker to it.text })
        assertEquals(1, items[2].level)

        val table = b.filterIsInstance<Table>().single()
        assertEquals(3, table.columns)
        assertEquals(2, table.rows[0][0].span)
        assertEquals(listOf("Norte", "A", "1.200"), table.rows[1].map { it.text })

        val i = b.indexOfFirst { it is Picture }
        assertEquals("Antes", (b[i - 1] as Para).text)
        val pic = b[i] as Picture
        assertEquals("word/media/image1.png", pic.path)
        assertEquals(100f, pic.widthPt!!, 0.01f)
        assertEquals(50f, pic.heightPt!!, 0.01f)
        assertEquals("Después", (b[i + 1] as Para).text)
        assertTrue(doc.images.containsKey(pic.path))

        val last = b.last() as Para
        assertEquals("insertado enlace", last.text)
        assertTrue(last.runs.last().underline)
    }

    @Test fun xlsxReadsSharedStringsDatesPercentsAndSkipsHiddenSheets() {
        val doc = XlsxParser(OfficeZip.read(OfficeFixtures.xlsx().inputStream()).entries, CellValues(Locale.forLanguageTag("es-PE"))).parse()
        assertEquals(listOf("Ventas", "Notas"), doc.sheets.map { it.name })
        val rows = doc.sheets[0].rows
        assertEquals(listOf("Producto", "Fecha", "Avance", "", ""), rows[0])
        assertEquals("Café molido", rows[1][0])
        assertEquals("24/12/2025", rows[1][1])
        assertEquals("25 %", rows[1][2])
        assertEquals("1234.5", rows[1][4].replace(',', '.'))
        assertEquals(emptyList<String>(), rows[2].filter { it.isNotEmpty() })
        assertEquals(listOf("Total", "VERDADERO", "0.25"), rows[3].take(3).map { it.replace(',', '.') })
        assertEquals(5, doc.sheets[0].columns)
        assertTrue(doc.sheets[1].rows.isEmpty())
    }

    @Test fun odtReadsStylesListsTablesAndFrames() {
        val doc = read(OfficeFixtures.odt())
        assertEquals(OfficeFormat.ODT, doc.format)
        val paras = doc.blocks.filterIsInstance<Para>()
        assertEquals("Resumen del año", paras[0].text)
        assertEquals(2, paras[0].heading)
        assertEquals("Hola mundo,  dos espacios\nnueva línea.", paras[1].text)
        assertTrue(paras[1].runs.first { it.text == "mundo" }.bold)
        val centered = paras.first { it.text == "Centrado y cursiva" }
        assertEquals(Align.CENTER, centered.align)
        assertTrue(centered.runs.single().italic)
        assertEquals(listOf("1." to "Uno", "2." to "Dos", "◦" to "Dos punto uno"), paras.filter { it.marker != null }.map { it.marker to it.text })
        assertTrue(paras.none { it.text.contains("no va") || it.text.contains("nota") })

        val t = doc.blocks.filterIsInstance<Table>().single()
        assertEquals(2, t.rows.size)
        assertEquals(2, t.rows[0][0].span)
        assertEquals(1, t.rows[0].size)
        val pic = doc.blocks.filterIsInstance<Picture>().single()
        assertEquals("Pictures/foto.png", pic.path)
        assertEquals(72f, pic.widthPt!!, 0.01f)
        assertEquals(72f, pic.heightPt!!, 0.01f)
    }

    @Test fun odsExpandsRepeatsWithoutBlowingUp() {
        val doc = read(OfficeFixtures.ods())
        assertEquals(OfficeFormat.ODS, doc.format)
        val s = doc.sheets[0]
        assertEquals("Inventario", s.name)
        assertEquals(4, s.rows.size)
        assertEquals(3, s.columns)
        assertEquals(listOf("Ítem", "x", "x"), s.rows[0])
        assertEquals(listOf("3,50", "línea 1\nlínea 2", ""), s.rows[3])
        assertTrue(doc.sheets[1].rows.isEmpty())
        assertFalse(doc.truncated)
    }

    @Test fun refusesOldAndBrokenFiles() {
        fun message(bytes: ByteArray): String = try { read(bytes); fail(); "" } catch (e: OfficeException) { e.message.orEmpty() }
        assertTrue(message(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0, 0, 0, 0)).contains("contraseña"))
        assertTrue(message("no es un zip".toByteArray()).contains("dañado"))
        val broken = message(OfficeFixtures.zip("word/document.xml" to "<w:document><w:body><w:p>"))
        assertTrue(broken, broken.contains("dañado"))
        assertTrue(message(OfficeFixtures.zip("word/document.xml" to "<w:document><w:body><w:p>")).contains("dañado"))
    }
}

class OfficeHelpersTest {
    @Test fun numberFormatsAndColumns() {
        assertEquals(NumberKind.DATE, CellValues.kindOf(164, "dd/mm/yyyy"))
        assertEquals(NumberKind.DATE, CellValues.kindOf(170, "mmm-yy"))
        assertEquals(NumberKind.TIME, CellValues.kindOf(170, "[h]:mm:ss"))
        assertEquals(NumberKind.DATETIME, CellValues.kindOf(170, "d/m/yyyy h:mm"))
        assertEquals(NumberKind.GENERAL, CellValues.kindOf(170, "\"S/\" #,##0.00"))
        assertEquals(NumberKind.GENERAL, CellValues.kindOf(170, "[Red]0.00"))
        assertEquals(NumberKind.PERCENT, CellValues.kindOf(170, "0.0%"))
        assertEquals(0, CellValues.columnOf("A1"))
        assertEquals(27, CellValues.columnOf("AB12"))
        assertEquals("AB", CellValues.columnName(27))
        val es = CellValues(Locale.forLanguageTag("es-ES"))
        assertEquals("3,5", es.number(3.5))
        assertEquals("1200", es.number(1200.0))
        assertEquals("0,1", es.number(0.1 + 0.0000000000001))
        assertEquals("01/03/1900", es.format(61.0, NumberKind.DATE))
        assertEquals("28/02/1900", es.format(59.0, NumberKind.DATE))
        assertEquals("13:30", es.format(0.5625, NumberKind.TIME))
    }

    @Test fun listNumbersAndPaths() {
        assertEquals("iv", DocxParser.formatNumber(4, "lowerRoman"))
        assertEquals("AA", DocxParser.formatNumber(27, "upperLetter"))
        assertEquals("word/media/a.png", OfficeZip.resolve("word", "media/a.png"))
        assertEquals("xl/media/a.png", OfficeZip.resolve("xl/worksheets", "../media/a.png"))
        assertEquals("xl/worksheets/s.xml", OfficeZip.resolve("xl", "/xl/worksheets/s.xml"))
        assertEquals(28.35f, OdfParser.length("1cm")!!, 0.01f)
        assertNull(OdfParser.length("auto"))
        assertEquals(listOf(listOf("a", ""), listOf("", "b")), Sheets.trim(listOf(listOf("a", "", ""), listOf("", "b", " "), listOf("", ""))))
    }
}
