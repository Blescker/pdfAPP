package pe.blesscker.lector.core.office

import org.xmlpull.v1.XmlPullParser

/**
 * OpenDocument (.odt y .ods de LibreOffice): lee content.xml y los estilos automáticos
 * (negrita, cursiva, subrayado, alineación, listas numeradas o con viñetas).
 */
class OdfParser(private val entries: Map<String, ByteArray>) {
    private class Style(val run: TextRun, val align: Align?, val parent: String?, val heading: Int)

    private val styles = HashMap<String, Style>()
    private val listNumbered = HashMap<String, HashMap<Int, Boolean>>() // list-style -> nivel -> numerada
    private val images = LinkedHashMap<String, ByteArray>()
    private var truncated = false
    private var blockCount = 0

    fun parseText(): OfficeDocument {
        val content = entries["content.xml"] ?: throw OfficeException("Al documento le falta su contenido.")
        entries["styles.xml"]?.let { readStyles(XmlTree.parse(it)) }
        val root = XmlTree.parse(content)
        readStyles(root)
        val body = root.descendants().firstOrNull { it.name == "text" && it.ns == OFFICE } ?: return OfficeDocument(OfficeFormat.ODT)
        val out = ArrayList<Block>()
        container(body, out, null, 0)
        return OfficeDocument(OfficeFormat.ODT, out, images = images, truncated = truncated)
    }

    // --- Texto ---

    private fun container(node: XNode, out: MutableList<Block>, list: ListCtx?, depth: Int) {
        for (c in node.children) {
            if (blockCount >= DocxParser.MAX_BLOCKS) { truncated = true; return }
            when (c.name) {
                "p", "h" -> if (c.ns == TEXT) paragraph(c, out, list?.takeMarker(), list?.level ?: 0)
                "list" -> if (c.ns == TEXT) {
                    val styleName = c.attr("style-name") ?: list?.style
                    val ctx = ListCtx(styleName, if (list == null) 0 else list.level + 1)
                    for (item in c.children.filter { it.name == "list-item" || it.name == "list-header" }) {
                        ctx.next(item.name == "list-item", numbered(styleName, ctx.level))
                        container(item, out, ctx, depth + 1)
                    }
                }
                "table" -> if (c.ns == TABLE) textTable(c)?.let { out += it; blockCount++ }
                "section", "index-body" -> container(c, out, list, depth)
                "table-of-content", "alphabetical-index", "illustration-index", "bibliography" ->
                    c.child("index-body")?.let { container(it, out, list, depth) }
                "frame" -> frame(c)?.let { out += it; blockCount++ }
            }
        }
    }

    private class ListCtx(val style: String?, val level: Int) {
        private var n = 0
        private var marker: String? = null
        fun next(isItem: Boolean, numbered: Boolean) {
            if (!isItem) { marker = null; return }
            n++
            marker = if (numbered) "$n." else listOf("•", "◦", "▪")[level % 3]
        }
        /** El marcador va solo en el primer párrafo del elemento. */
        fun takeMarker(): String? = marker.also { marker = null }
    }

    private fun numbered(style: String?, level: Int): Boolean = style?.let { listNumbered[it]?.get(level + 1) } ?: false

    private fun paragraph(p: XNode, out: MutableList<Block>, marker: String?, level: Int) {
        val style = resolve(p.attr("style-name"))
        val heading = if (p.name == "h") (p.attr("outline-level")?.toIntOrNull() ?: 1).coerceIn(1, 6) else style?.heading ?: 0
        val runs = ArrayList<TextRun>()
        val pictures = ArrayList<Picture>()
        inline(p, style?.run ?: TextRun(""), runs, pictures)
        val cleaned = DocxParser.merge(collapse(runs))
        if (cleaned.isNotEmpty()) {
            out += Para(cleaned, heading, if (heading > 0) null else marker, level, style?.align ?: Align.START); blockCount++
        } else if (pictures.isEmpty()) {
            val last = out.lastOrNull()
            if (last != null && !(last is Para && last.runs.isEmpty())) { out += Para(emptyList()); blockCount++ }
        }
        out += pictures; blockCount += pictures.size
    }

    private fun inline(n: XNode, fmt: TextRun, runs: MutableList<TextRun>, pictures: MutableList<Picture>) {
        for (c in n.content) {
            if (c is String) { runs += fmt.copy(text = c); continue }
            c as XNode
            when (c.name) {
                "span" -> inline(c, merge(fmt, resolve(c.attr("style-name"))?.run), runs, pictures)
                "a", "meta", "ruby", "ruby-base", "date", "time", "page-number", "page-count", "chapter",
                "title", "subject", "author-name", "sequence", "reference-ref", "bookmark-ref", "text-input" -> inline(c, fmt, runs, pictures)
                "s" -> runs += fmt.copy(text = KEEP_SPACE.toString().repeat((c.attr("c")?.toIntOrNull() ?: 1).coerceIn(1, 200)))
                "tab" -> runs += fmt.copy(text = KEEP_TAB.toString())
                "line-break" -> runs += fmt.copy(text = KEEP_BREAK.toString())
                "frame" -> frame(c)?.let { pictures += it }
                "note", "annotation", "deletion", "bookmark", "bookmark-start", "bookmark-end", "soft-page-break",
                "change", "change-start", "change-end", "ruby-text" -> Unit
                else -> if (c.ns == TEXT) inline(c, fmt, runs, pictures)
            }
        }
    }

    private fun frame(f: XNode): Picture? {
        val href = f.descendants().firstOrNull { it.name == "image" && it.ns == DRAW }?.attr("href") ?: return null
        val path = href.removePrefix("./")
        if (!DocxParser.isRaster(path)) return null
        val bytes = entries[path] ?: return null
        images[path] = bytes
        return Picture(path, length(f.attr("width")), length(f.attr("height")))
    }

    private fun textTable(t: XNode): Table? {
        val rows = ArrayList<List<TableCell>>()
        for (tr in rowsOf(t)) {
            if (rows.size >= DocxParser.MAX_TABLE_ROWS) { truncated = true; break }
            val cells = ArrayList<TableCell>()
            for (tc in tr.children) {
                when (tc.name) {
                    "table-cell" -> {
                        val blocks = ArrayList<Block>()
                        container(tc, blocks, null, 1)
                        val paras = blocks.filterIsInstance<Para>().dropLastWhile { it.runs.isEmpty() }
                        cells += TableCell(paras, tc.attr("number-columns-spanned")?.toIntOrNull()?.coerceIn(1, 63) ?: 1)
                    }
                    // La celda cubierta por una unida ya se contó con "span".
                    "covered-table-cell" -> Unit
                }
            }
            if (cells.isNotEmpty()) rows += cells
        }
        return if (rows.isEmpty()) null else Table(rows)
    }

    /** Filas de la tabla, también dentro de grupos de encabezado, sin entrar a tablas anidadas. */
    private fun rowsOf(t: XNode): Sequence<XNode> = t.children.flatMap { c ->
        when (c.name) {
            "table-row" -> sequenceOf(c)
            "table-header-rows", "table-rows", "table-row-group" -> rowsOf(c)
            else -> emptySequence()
        }
    }

    // --- Hojas de cálculo (streaming) ---

    fun parseSheets(): OfficeDocument {
        val content = entries["content.xml"] ?: throw OfficeException("A la hoja de cálculo le falta su contenido.")
        val p = XmlTree.newParser(content)
        val sheets = ArrayList<Sheet>()
        var truncatedAny = false
        var rows = ArrayList<MutableList<String>>()
        var name = ""
        var sheetTruncated = false
        var row = ArrayList<String>()
        var rowRepeat = 1
        var colRepeat = 1
        var cell: StringBuilder? = null
        var paragraphs = 0
        var noteDepth = 0
        var tableDepth = 0

        fun addCell(text: String) {
            if (text.isEmpty()) {
                repeat(colRepeat.coerceAtMost(XlsxParser.MAX_COLS)) { if (row.size < XlsxParser.MAX_COLS) row += "" }
            } else {
                repeat(colRepeat) {
                    if (row.size < XlsxParser.MAX_COLS) row += text else sheetTruncated = true
                }
            }
        }

        while (true) {
            when (p.next()) {
                XmlPullParser.START_TAG -> {
                    val ns = p.namespace
                    when {
                        ns == TABLE && p.name == "table" -> {
                            tableDepth++
                            if (tableDepth == 1) {
                                name = p.getAttributeValue(TABLE, "name") ?: "Hoja ${sheets.size + 1}"
                                rows = ArrayList(); sheetTruncated = false
                            }
                        }
                        tableDepth != 1 -> Unit
                        ns == TABLE && p.name == "table-row" -> {
                            row = ArrayList()
                            rowRepeat = p.getAttributeValue(TABLE, "number-rows-repeated")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                        }
                        ns == TABLE && (p.name == "table-cell" || p.name == "covered-table-cell") -> {
                            colRepeat = p.getAttributeValue(TABLE, "number-columns-repeated")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                            cell = StringBuilder(); paragraphs = 0
                        }
                        ns == OFFICE && p.name == "annotation" -> noteDepth++
                        noteDepth > 0 -> Unit
                        ns == TEXT && p.name == "p" -> { if (paragraphs++ > 0) cell?.append('\n') }
                        ns == TEXT && p.name == "s" -> cell?.append(" ".repeat((p.getAttributeValue(TEXT, "c")?.toIntOrNull() ?: 1).coerceIn(1, 200)))
                        ns == TEXT && p.name == "tab" -> cell?.append('\t')
                        ns == TEXT && p.name == "line-break" -> cell?.append('\n')
                    }
                }
                XmlPullParser.TEXT -> if (tableDepth == 1 && noteDepth == 0) cell?.append(p.text)
                XmlPullParser.END_TAG -> {
                    val ns = p.namespace
                    when {
                        ns == TABLE && p.name == "table" -> {
                            if (tableDepth == 1) {
                                sheets += Sheet(name, Sheets.trim(rows), sheetTruncated)
                                truncatedAny = truncatedAny || sheetTruncated
                            }
                            tableDepth--
                        }
                        tableDepth != 1 -> Unit
                        ns == OFFICE && p.name == "annotation" -> noteDepth--
                        ns == TABLE && (p.name == "table-cell" || p.name == "covered-table-cell") -> {
                            addCell(cell?.toString()?.trimEnd('\n').orEmpty()); cell = null
                        }
                        ns == TABLE && p.name == "table-row" -> {
                            val empty = row.all { it.isEmpty() }
                            val times = if (empty) rowRepeat.coerceAtMost(XlsxParser.MAX_ROWS) else rowRepeat
                            repeat(times) {
                                if (rows.size < XlsxParser.MAX_ROWS) rows += if (empty) ArrayList() else ArrayList(row)
                                else if (!empty) sheetTruncated = true
                            }
                        }
                    }
                }
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return OfficeDocument(OfficeFormat.ODS, sheets = sheets, truncated = truncatedAny)
    }

    // --- Estilos ---

    private fun readStyles(root: XNode) {
        for (s in root.descendants()) {
            when {
                s.name == "style" && s.ns == STYLE -> {
                    val name = s.attr("name") ?: continue
                    val tp = s.child("text-properties")
                    val pp = s.child("paragraph-properties")
                    val run = TextRun(
                        "",
                        bold = tp?.attr("font-weight")?.let { it == "bold" || (it.toIntOrNull() ?: 400) >= 600 } ?: false,
                        italic = tp?.attr("font-style")?.let { it == "italic" || it == "oblique" } ?: false,
                        underline = tp?.attr("text-underline-style")?.let { it != "none" } ?: false,
                        strike = tp?.attr("text-line-through-style")?.let { it != "none" } ?: false,
                    )
                    val align = when (pp?.attr("text-align")) {
                        "center" -> Align.CENTER
                        "end", "right" -> Align.END
                        "justify" -> Align.JUSTIFY
                        "start", "left" -> Align.START
                        else -> null
                    }
                    val display = (s.attr("display-name") ?: name).replace("_20_", " ").lowercase()
                    val heading = Regex("""^(heading|título|titulo|encabezado)\s*(\d)$""").find(display)?.groupValues?.get(2)?.toIntOrNull()
                        ?: s.attr("default-outline-level")?.toIntOrNull() ?: 0
                    styles[name] = Style(run, align, s.attr("parent-style-name"), heading.coerceIn(0, 6))
                }
                s.name == "list-style" && s.ns == TEXT -> {
                    val name = s.attr("name") ?: continue
                    val levels = HashMap<Int, Boolean>()
                    for (l in s.children) {
                        val lv = l.attr("level")?.toIntOrNull() ?: continue
                        levels[lv] = l.name == "list-level-style-number" && !l.attr("num-format").isNullOrEmpty()
                    }
                    listNumbered[name] = levels
                }
            }
        }
    }

    /** Estilo con lo heredado de su padre (negrita, alineación y nivel de título). */
    private fun resolve(name: String?): Style? {
        val s = styles[name ?: return null] ?: return null
        var parent = s.parent
        var guard = 0
        var run = s.run
        var align = s.align
        var heading = s.heading
        while (parent != null && guard++ < 10) {
            val p = styles[parent] ?: break
            run = merge(p.run, run)
            if (align == null) align = p.align
            if (heading == 0) heading = p.heading
            parent = p.parent
        }
        return Style(run, align, null, heading)
    }

    private fun merge(base: TextRun, over: TextRun?): TextRun = if (over == null) base else base.copy(
        bold = base.bold || over.bold, italic = base.italic || over.italic,
        underline = base.underline || over.underline, strike = base.strike || over.strike,
    )

    companion object {
        const val OFFICE = "urn:oasis:names:tc:opendocument:xmlns:office:1.0"
        const val TEXT = "urn:oasis:names:tc:opendocument:xmlns:text:1.0"
        const val TABLE = "urn:oasis:names:tc:opendocument:xmlns:table:1.0"
        const val STYLE = "urn:oasis:names:tc:opendocument:xmlns:style:1.0"
        const val DRAW = "urn:oasis:names:tc:opendocument:xmlns:drawing:1.0"
        private const val KEEP_SPACE = '\u0001'
        private const val KEEP_BREAK = '\u0002'
        private const val KEEP_TAB = '\u0003'

        /** ODF junta los espacios seguidos (los que importan vienen como <text:s/>). */
        fun collapse(runs: List<TextRun>): List<TextRun> {
            val out = ArrayList<TextRun>()
            var prevSpace = true
            for (r in runs) {
                val sb = StringBuilder()
                for (ch in r.text) {
                    when (ch) {
                        KEEP_SPACE -> { sb.append(' '); prevSpace = false }
                        KEEP_BREAK -> { sb.append('\n'); prevSpace = true }
                        KEEP_TAB -> { sb.append('\t'); prevSpace = true }
                        ' ', '\n', '\r', '\t' -> { if (!prevSpace) sb.append(' '); prevSpace = true }
                        else -> { sb.append(ch); prevSpace = false }
                    }
                }
                out += r.copy(text = sb.toString())
            }
            return out
        }

        /** "2.5cm", "30mm", "1in", "72pt" -> puntos. */
        fun length(v: String?): Float? {
            val m = Regex("""^([0-9.]+)\s*(cm|mm|in|pt|pc|px)$""").find(v?.trim() ?: return null) ?: return null
            val n = m.groupValues[1].toFloatOrNull() ?: return null
            return when (m.groupValues[2]) {
                "cm" -> n * 72f / 2.54f
                "mm" -> n * 72f / 25.4f
                "in" -> n * 72f
                "pc" -> n * 12f
                "px" -> n * 0.75f
                else -> n
            }
        }
    }
}
