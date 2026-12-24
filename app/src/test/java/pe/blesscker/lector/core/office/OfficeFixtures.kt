package pe.blesscker.lector.core.office

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Documentos de oficina mínimos pero reales, armados en memoria para las pruebas. */
object OfficeFixtures {
    fun zip(vararg files: Pair<String, Any>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, data) in files) {
                z.putNextEntry(ZipEntry(name))
                z.write(if (data is ByteArray) data else data.toString().toByteArray())
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    /** PNG de 1×1 válido. */
    val PNG: ByteArray = java.util.Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8DwHwAFBQIAX8jx0gAAAABJRU5ErkJggg==",
    )

    private const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private const val R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

    fun docx(): ByteArray = zip(
        "[Content_Types].xml" to "<Types/>",
        "word/document.xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="$W" xmlns:r="$R"
  xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"
  xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"><w:body>
<w:p><w:pPr><w:pStyle w:val="Ttulo1"/></w:pPr><w:r><w:t>Informe mensual</w:t></w:r></w:p>
<w:p><w:pPr><w:jc w:val="both"/></w:pPr><w:r><w:t xml:space="preserve">Texto </w:t></w:r><w:r><w:rPr><w:b/></w:rPr><w:t>en negrita</w:t></w:r><w:r><w:rPr><w:b w:val="0"/><w:i/></w:rPr><w:t xml:space="preserve"> y cursiva</w:t></w:r><w:r><w:tab/><w:t>fin.</w:t></w:r></w:p>
<w:p/><w:p/>
<w:p><w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr></w:pPr><w:r><w:t>Primero</w:t></w:r></w:p>
<w:p><w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr></w:pPr><w:r><w:t>Segundo</w:t></w:r></w:p>
<w:p><w:pPr><w:numPr><w:ilvl w:val="1"/><w:numId w:val="1"/></w:numPr></w:pPr><w:r><w:t>Detalle</w:t></w:r></w:p>
<w:p><w:pPr><w:pStyle w:val="ListaVi"/></w:pPr><w:r><w:t>Viñeta</w:t></w:r></w:p>
<w:tbl><w:tr><w:tc><w:tcPr><w:gridSpan w:val="2"/></w:tcPr><w:p><w:r><w:t>Zona</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>Total</w:t></w:r></w:p></w:tc></w:tr>
<w:tr><w:tc><w:p><w:r><w:t>Norte</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>A</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>1.200</w:t></w:r></w:p></w:tc></w:tr></w:tbl>
<w:p><w:r><w:t>Antes</w:t></w:r><w:r><w:drawing><wp:inline><wp:extent cx="1270000" cy="635000"/><a:graphic><a:graphicData><a:blip r:embed="rId5"/></a:graphicData></a:graphic></wp:inline></w:drawing></w:r><w:r><w:t>Después</w:t></w:r></w:p>
<w:p><w:del><w:r><w:delText>borrado</w:delText></w:r></w:del><w:ins><w:r><w:t>insertado</w:t></w:r></w:ins><w:hyperlink><w:r><w:rPr><w:u w:val="single"/></w:rPr><w:t xml:space="preserve"> enlace</w:t></w:r></w:hyperlink></w:p>
<w:sectPr/></w:body></w:document>""",
        "word/styles.xml" to """<w:styles xmlns:w="$W"><w:style w:type="paragraph" w:styleId="ListaBase"><w:name w:val="List"/><w:pPr><w:numPr><w:numId w:val="2"/></w:numPr></w:pPr></w:style><w:style w:type="paragraph" w:styleId="ListaVi"><w:name w:val="List Bullet"/><w:basedOn w:val="ListaBase"/></w:style><w:style w:type="paragraph" w:styleId="Ttulo1"><w:name w:val="heading 1"/><w:rPr><w:b/></w:rPr></w:style></w:styles>""",
        "word/numbering.xml" to """<w:numbering xmlns:w="$W">
<w:abstractNum w:abstractNumId="0"><w:lvl w:ilvl="0"><w:numFmt w:val="decimal"/><w:lvlText w:val="%1."/></w:lvl><w:lvl w:ilvl="1"><w:numFmt w:val="lowerLetter"/><w:lvlText w:val="%2)"/></w:lvl></w:abstractNum>
<w:abstractNum w:abstractNumId="1"><w:lvl w:ilvl="0"><w:numFmt w:val="bullet"/><w:lvlText w:val="&#xF0B7;"/></w:lvl></w:abstractNum>
<w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num><w:num w:numId="2"><w:abstractNumId w:val="1"/></w:num></w:numbering>""",
        "word/_rels/document.xml.rels" to """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId5" Type="image" Target="media/image1.png"/><Relationship Id="rId9" Type="hyperlink" Target="https://x.y" TargetMode="External"/></Relationships>""",
        "word/media/image1.png" to PNG,
    )

    private const val S = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"

    fun xlsx(): ByteArray = zip(
        "xl/workbook.xml" to """<workbook xmlns="$S" xmlns:r="$R"><sheets>
<sheet name="Ventas" sheetId="1" r:id="rId1"/><sheet name="Oculta" sheetId="2" state="hidden" r:id="rId2"/><sheet name="Notas" sheetId="3" r:id="rId3"/></sheets></workbook>""",
        "xl/_rels/workbook.xml.rels" to """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Target="worksheets/sheet2.xml"/><Relationship Id="rId3" Target="/xl/worksheets/sheet3.xml"/></Relationships>""",
        "xl/sharedStrings.xml" to """<sst xmlns="$S"><si><t>Producto</t></si><si><t>Fecha</t></si><si><r><t>Café </t></r><r><rPr><b/></rPr><t>molido</t></r></si><si><t>Avance</t></si></sst>""",
        "xl/styles.xml" to """<styleSheet xmlns="$S"><numFmts><numFmt numFmtId="164" formatCode="dd/mm/yyyy"/><numFmt numFmtId="165" formatCode="&quot;S/&quot; #,##0.00"/></numFmts>
<cellXfs><xf numFmtId="0"/><xf numFmtId="164"/><xf numFmtId="9"/><xf numFmtId="165"/></cellXfs></styleSheet>""",
        "xl/worksheets/sheet1.xml" to """<worksheet xmlns="$S"><sheetData>
<row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c><c r="C1" t="s"><v>3</v></c></row>
<row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2" s="1"><v>46015</v></c><c r="C2" s="2"><v>0.25</v></c><c r="E2" s="3"><v>1234.5</v></c></row>
<row r="4"><c r="A4" t="inlineStr"><is><t>Total</t></is></c><c r="B4" t="b"><v>1</v></c><c r="C4"><f>SUM(C2)</f><v>0.25</v></c><c r="F4" s="0"/></row>
</sheetData></worksheet>""",
        "xl/worksheets/sheet2.xml" to """<worksheet xmlns="$S"><sheetData><row r="1"><c r="A1" t="str"><v>secreto</v></c></row></sheetData></worksheet>""",
        "xl/worksheets/sheet3.xml" to """<worksheet xmlns="$S"><sheetData/></worksheet>""",
    )

    private const val NS = """xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
 xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0" xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0"
 xmlns:style="urn:oasis:names:tc:opendocument:xmlns:style:1.0" xmlns:fo="urn:oasis:names:tc:opendocument:xmlns:xsl-fo-compatible:1.0"
 xmlns:draw="urn:oasis:names:tc:opendocument:xmlns:drawing:1.0" xmlns:xlink="http://www.w3.org/1999/xlink"
 xmlns:svg="urn:oasis:names:tc:opendocument:xmlns:svg-compatible:1.0""""

    fun odt(): ByteArray = zip(
        "mimetype" to "application/vnd.oasis.opendocument.text",
        "content.xml" to """<office:document-content $NS><office:automatic-styles>
<style:style style:name="T1" style:family="text"><style:text-properties fo:font-weight="bold"/></style:style>
<style:style style:name="P1" style:family="paragraph" style:parent-style-name="Centrado"><style:text-properties fo:font-style="italic"/></style:style>
<text:list-style style:name="L1"><text:list-level-style-number text:level="1" style:num-format="1"/><text:list-level-style-bullet text:level="2" text:bullet-char="•"/></text:list-style>
</office:automatic-styles><office:body><office:text>
<text:tracked-changes><text:changed-region><text:deletion><text:p>no va</text:p></text:deletion></text:changed-region></text:tracked-changes>
<text:h text:outline-level="2">Resumen del año</text:h>
<text:p>Hola <text:span text:style-name="T1">mundo</text:span>,<text:s text:c="2"/>dos   espacios<text:line-break/>nueva línea.<text:note><text:note-body><text:p>nota</text:p></text:note-body></text:note></text:p>
<text:p text:style-name="P1">Centrado y cursiva</text:p>
<text:list text:style-name="L1"><text:list-item><text:p>Uno</text:p></text:list-item><text:list-item><text:p>Dos</text:p>
<text:list><text:list-item><text:p>Dos punto uno</text:p></text:list-item></text:list></text:list-item></text:list>
<table:table table:name="T"><table:table-header-rows><table:table-row><table:table-cell table:number-columns-spanned="2"><text:p>Encabezado</text:p></table:table-cell><table:covered-table-cell/></table:table-row></table:table-header-rows>
<table:table-row><table:table-cell><text:p>a</text:p></table:table-cell><table:table-cell><text:p>b</text:p></table:table-cell></table:table-row></table:table>
<text:p><draw:frame svg:width="2.54cm" svg:height="1in"><draw:image xlink:href="Pictures/foto.png"/></draw:frame></text:p>
</office:text></office:body></office:document-content>""",
        "styles.xml" to """<office:document-styles $NS><office:styles>
<style:style style:name="Centrado" style:family="paragraph"><style:paragraph-properties fo:text-align="center"/></style:style></office:styles></office:document-styles>""",
        "Pictures/foto.png" to PNG,
    )

    fun ods(): ByteArray = zip(
        "mimetype" to "application/vnd.oasis.opendocument.spreadsheet",
        "content.xml" to """<office:document-content $NS><office:body><office:spreadsheet>
<table:table table:name="Inventario">
<table:table-row><table:table-cell office:value-type="string"><text:p>Ítem</text:p></table:table-cell><table:table-cell table:number-columns-repeated="2"><text:p>x</text:p></table:table-cell><table:table-cell table:number-columns-repeated="16380"/></table:table-row>
<table:table-row table:number-rows-repeated="2"><table:table-cell table:number-columns-repeated="1024"/></table:table-row>
<table:table-row><table:table-cell office:value-type="float" office:value="3.5"><text:p>3,50</text:p><office:annotation><text:p>comentario</text:p></office:annotation></table:table-cell><table:table-cell><text:p>línea 1</text:p><text:p>línea 2</text:p></table:table-cell></table:table-row>
<table:table-row table:number-rows-repeated="1048570"><table:table-cell table:number-columns-repeated="1024"/></table:table-row>
</table:table>
<table:table table:name="Vacía"><table:table-row><table:table-cell/></table:table-row></table:table>
</office:spreadsheet></office:body></office:document-content>""",
    )
}
