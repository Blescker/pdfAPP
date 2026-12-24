package pe.blesscker.lector.core.office

/**
 * Word (.docx): lee word/document.xml con sus estilos, listas, tablas e imágenes.
 * No intenta reproducir la maquetación: solo el contenido con formato básico.
 */
class DocxParser(private val entries: Map<String, ByteArray>) {
    private val rels = HashMap<String, String>()        // r:id -> ruta en el zip
    private val headingOf = HashMap<String, Int>()      // styleId -> nivel de título
    private val basedOn = HashMap<String, String>()
    private val styleNum = HashMap<String, Pair<String?, Int?>>()
    private val styleRun = HashMap<String, TextRun>()   // styleId -> formato de letra del estilo
    private val numFormats = HashMap<String, HashMap<Int, Pair<String, String>>>() // numId -> nivel -> (numFmt, lvlText)
    private val counters = HashMap<String, IntArray>()
    private val images = LinkedHashMap<String, ByteArray>()
    private var truncated = false
    private var blockCount = 0

    fun parse(): OfficeDocument {
        val doc = entries["word/document.xml"] ?: throw OfficeException("Al documento de Word le falta su contenido.")
        readRels()
        readStyles()
        readNumbering()
        val root = XmlTree.parse(doc)
        val body = root.descendants().firstOrNull { it.name == "body" } ?: return OfficeDocument(OfficeFormat.DOCX)
        val out = ArrayList<Block>()
        container(body, out)
        return OfficeDocument(OfficeFormat.DOCX, out, images = images, truncated = truncated)
    }

    private fun container(node: XNode, out: MutableList<Block>) {
        for (c in node.children) {
            if (blockCount >= MAX_BLOCKS) { truncated = true; return }
            when (c.name) {
                "p" -> paragraph(c, out)
                "tbl" -> table(c)?.let { out += it; blockCount++ }
                "sdt" -> c.child("sdtContent")?.let { container(it, out) }
                "customXml", "ins", "smartTag" -> container(c, out)
            }
        }
    }

    // --- Párrafos ---

    private fun paragraph(p: XNode, out: MutableList<Block>) {
        val ppr = p.child("pPr")
        val styleId = ppr?.child("pStyle")?.attr("val")
        val base = styleId?.let { styleRun[it] } ?: TextRun("")
        var heading = styleId?.let { headingOf[it] } ?: 0
        ppr?.child("outlineLvl")?.attr("val")?.toIntOrNull()?.let { if (it in 0..5) heading = it + 1 }
        val align = when (ppr?.child("jc")?.attr("val")) {
            "center" -> Align.CENTER
            "right", "end" -> Align.END
            "both", "distribute" -> Align.JUSTIFY
            else -> Align.START
        }
        var marker: String? = null
        var level = 0
        // La lista puede venir en el párrafo o en su estilo ("List Bullet", "Viñeta", ...).
        val np = ppr?.child("numPr")
        val fromStyle = styleId?.let { styleNumbering(it) }
        val numId = np?.child("numId")?.attr("val") ?: fromStyle?.first
        level = (np?.child("ilvl")?.attr("val")?.toIntOrNull() ?: fromStyle?.second ?: 0).coerceIn(0, 8)
        if (numId != null && numId != "0") marker = marker(numId, level)
        if (heading > 0) marker = null

        val runs = ArrayList<TextRun>()
        val pending = ArrayList<Picture>()
        fun flush(force: Boolean) {
            val cleaned = merge(runs)
            if (cleaned.isNotEmpty() || force) {
                out += Para(cleaned, heading, marker, level, align); blockCount++
                marker = null
            }
            runs.clear()
        }
        fun walk(n: XNode) {
            for (c in n.children) {
                when (c.name) {
                    "r" -> run(c, base, runs, pending)
                    "hyperlink", "ins", "smartTag", "fldSimple", "customXml", "sdt", "sdtContent" -> walk(c)
                }
                if (pending.isNotEmpty()) {
                    // La imagen corta el párrafo: lo de antes, la imagen, y lo de después sigue.
                    if (runs.any { it.text.isNotBlank() }) flush(false) else runs.clear()
                    out += pending; blockCount += pending.size
                    pending.clear()
                }
            }
        }
        walk(p)
        val hadContent = runs.any { it.text.isNotBlank() }
        if (hadContent) flush(false)
        else if (out.lastOrNull() !is Picture && p.children.none { it.name == "r" && it.child("drawing") != null }) {
            // Párrafo vacío: se guarda como separación, pero sin repetir varios seguidos.
            val last = out.lastOrNull()
            if (last != null && !(last is Para && last.runs.isEmpty())) { out += Para(emptyList()); blockCount++ }
        }
    }

    private fun run(r: XNode, base: TextRun, runs: MutableList<TextRun>, pictures: MutableList<Picture>) {
        val rpr = r.child("rPr")
        val styled = rpr?.child("rStyle")?.attr("val")?.let { styleRun[it] }
        val fmt = format(rpr, styled?.let { s -> base.copy(bold = base.bold || s.bold, italic = base.italic || s.italic, underline = base.underline || s.underline) } ?: base)
        val sb = StringBuilder()
        for (c in r.children) when (c.name) {
            "t" -> sb.append(c.text())
            "tab", "ptab" -> sb.append('\t')
            "br", "cr" -> if (c.attr("type") != "page") sb.append('\n')
            "noBreakHyphen" -> sb.append('-')
            "softHyphen" -> Unit
            "sym" -> c.attr("char")?.toIntOrNull(16)?.let { code -> if (code in 0x20..0xEFFF) sb.append(code.toChar()) }
            "drawing", "pict", "object" -> picture(c)?.let { pictures += it }
            "AlternateContent" -> (c.child("Fallback") ?: c.child("Choice"))?.let { alt ->
                alt.descendants().firstOrNull { it.name == "drawing" || it.name == "pict" }?.let { d -> picture(d)?.let { pictures += it } }
            }
        }
        if (sb.isNotEmpty()) runs += fmt.copy(text = sb.toString())
    }

    private fun format(rpr: XNode?, base: TextRun): TextRun {
        if (rpr == null) return base
        fun on(name: String, default: Boolean): Boolean {
            val n = rpr.child(name) ?: return default
            return when (n.attr("val")) { null, "true", "1", "on" -> true; else -> false }
        }
        val u = rpr.child("u")
        return base.copy(
            bold = on("b", base.bold),
            italic = on("i", base.italic),
            underline = if (u != null) u.attr("val") != "none" else base.underline,
            strike = on("strike", base.strike) || on("dstrike", false),
        )
    }

    private fun picture(n: XNode): Picture? {
        val all = n.descendants()
        val blip = all.firstOrNull { it.name == "blip" }?.attr("embed")
            ?: all.firstOrNull { it.name == "imagedata" }?.attr("id")
            ?: return null
        val path = rels[blip] ?: return null
        val bytes = entries[path] ?: return null
        if (!isRaster(path)) return null
        images[path] = bytes
        val extent = all.firstOrNull { it.name == "extent" }
        val w = extent?.attr("cx")?.toLongOrNull()?.let { it / 12700f }
        val h = extent?.attr("cy")?.toLongOrNull()?.let { it / 12700f }
        return Picture(path, w, h)
    }

    // --- Tablas ---

    private fun table(t: XNode): Table? {
        val rows = ArrayList<List<TableCell>>()
        for (tr in t.all("tr")) {
            if (rows.size >= MAX_TABLE_ROWS) { truncated = true; break }
            val cells = ArrayList<TableCell>()
            for (tc in tr.children.filter { it.name == "tc" || it.name == "sdt" }) {
                val cell = if (tc.name == "sdt") tc.child("sdtContent")?.child("tc") ?: continue else tc
                val pr = cell.child("tcPr")
                val span = pr?.child("gridSpan")?.attr("val")?.toIntOrNull()?.coerceIn(1, 63) ?: 1
                val merged = pr?.child("vMerge")?.let { it.attr("val") != "restart" } ?: false
                val blocks = ArrayList<Block>()
                if (!merged) container(cell, blocks)
                // Una tabla dentro de otra se aplana a texto.
                val paras = blocks.flatMap { b ->
                    when (b) {
                        is Para -> listOf(b)
                        is Table -> b.rows.map { r -> Para(listOf(TextRun(r.joinToString(" · ") { it.text.replace('\n', ' ') }))) }
                        is Picture -> emptyList()
                    }
                }.dropLastWhile { it.runs.isEmpty() }
                cells += TableCell(paras, span)
            }
            if (cells.isNotEmpty()) rows += cells
        }
        return if (rows.isEmpty()) null else Table(rows)
    }

    // --- Listas ---

    private fun marker(numId: String, level: Int): String {
        val (fmt, lvlText) = numFormats[numId]?.get(level) ?: ("bullet" to "•")
        val counts = counters.getOrPut(numId) { IntArray(9) }
        counts[level]++
        for (i in level + 1 until 9) counts[i] = 0
        if (fmt == "bullet" || fmt == "none") return if (fmt == "none") "" else bulletFor(lvlText, level)
        // "%1.%2." -> "3.1."
        var text = lvlText.ifEmpty { "%${level + 1}." }
        for (i in 0..level) text = text.replace("%${i + 1}", formatNumber(counts[i].coerceAtLeast(1), if (i == level) fmt else "decimal"))
        return text
    }

    private fun bulletFor(lvlText: String, level: Int): String {
        val c = lvlText.firstOrNull()
        // Las fuentes Symbol/Wingdings usan códigos privados: se cambian por viñetas comunes.
        return if (c == null || c.code in 0xF000..0xF0FF || c.isLetterOrDigit().not() && c.code < 0x20) {
            listOf("•", "◦", "▪")[level % 3]
        } else when (c) {
            'o' -> "◦"
            '§' -> "▪"
            else -> c.toString()
        }
    }

    // --- Archivos auxiliares ---

    private fun readRels() {
        val bytes = entries["word/_rels/document.xml.rels"] ?: return
        for (r in XmlTree.parse(bytes).descendants().filter { it.name == "Relationship" }) {
            if (r.attr("TargetMode") == "External") continue
            val id = r.attr("Id") ?: continue
            val target = r.attr("Target") ?: continue
            rels[id] = OfficeZip.resolve("word", target)
        }
    }

    private fun readStyles() {
        val bytes = entries["word/styles.xml"] ?: return
        for (s in XmlTree.parse(bytes).descendants().filter { it.name == "style" }) {
            val id = s.attr("styleId") ?: continue
            val name = s.child("name")?.attr("val")?.lowercase().orEmpty()
            val level = Regex("""^(heading|título|titulo|encabezado|überschrift|titre)\s*(\d)$""").find(name)?.groupValues?.get(2)?.toIntOrNull()
                ?: s.child("pPr")?.child("outlineLvl")?.attr("val")?.toIntOrNull()?.let { it + 1 }?.takeIf { it in 1..6 }
                ?: if (name == "title" || name == "título" || name == "titulo") 1 else null
            if (level != null && s.attr("type") != "character") headingOf[id] = level.coerceIn(1, 6)
            s.child("basedOn")?.attr("val")?.let { basedOn[id] = it }
            s.child("pPr")?.child("numPr")?.let { np ->
                styleNum[id] = np.child("numId")?.attr("val") to np.child("ilvl")?.attr("val")?.toIntOrNull()
            }
            format(s.child("rPr"), TextRun("")).let { if (it.bold || it.italic || it.underline) styleRun[id] = it }
        }
    }

    /** Lista definida en el estilo o en el estilo del que hereda. */
    private fun styleNumbering(id: String): Pair<String?, Int?>? {
        var cur: String? = id
        repeat(10) {
            val c = cur ?: return null
            styleNum[c]?.let { (n, l) -> if (n != null) return n to l }
            cur = basedOn[c]
        }
        return null
    }

    private fun readNumbering() {
        val bytes = entries["word/numbering.xml"] ?: return
        val root = XmlTree.parse(bytes)
        val abstract = HashMap<String, HashMap<Int, Pair<String, String>>>()
        for (a in root.descendants().filter { it.name == "abstractNum" }) {
            val id = a.attr("abstractNumId") ?: continue
            val levels = HashMap<Int, Pair<String, String>>()
            for (l in a.all("lvl")) {
                val ilvl = l.attr("ilvl")?.toIntOrNull() ?: continue
                levels[ilvl] = (l.child("numFmt")?.attr("val") ?: "decimal") to (l.child("lvlText")?.attr("val") ?: "")
            }
            abstract[id] = levels
        }
        for (n in root.descendants().filter { it.name == "num" }) {
            val id = n.attr("numId") ?: continue
            val a = n.child("abstractNumId")?.attr("val") ?: continue
            abstract[a]?.let { numFormats[id] = it }
        }
    }

    companion object {
        const val MAX_BLOCKS = 20_000
        const val MAX_TABLE_ROWS = 2_000

        fun merge(runs: List<TextRun>): List<TextRun> {
            val out = ArrayList<TextRun>()
            for (r in runs) {
                if (r.text.isEmpty()) continue
                val last = out.lastOrNull()
                if (last != null && last.copy(text = "") == r.copy(text = "")) out[out.lastIndex] = last.copy(text = last.text + r.text)
                else out += r
            }
            // Sin espacios sobrantes al inicio y al final del párrafo.
            if (out.isNotEmpty()) {
                out[0] = out[0].copy(text = out[0].text.trimStart(' '))
                out[out.lastIndex] = out.last().copy(text = out.last().text.trimEnd(' '))
            }
            return out.filter { it.text.isNotEmpty() }
        }

        fun isRaster(path: String): Boolean =
            path.substringAfterLast('.').lowercase() in setOf("png", "jpg", "jpeg", "gif", "bmp", "webp")

        /** 1 -> "1", "a", "A", "i", "I" según el formato de numeración. */
        fun formatNumber(n: Int, fmt: String): String = when (fmt) {
            "lowerLetter", "a" -> letters(n).lowercase()
            "upperLetter", "A" -> letters(n)
            "lowerRoman", "i" -> roman(n).lowercase()
            "upperRoman", "I" -> roman(n)
            else -> n.toString()
        }

        private fun letters(n: Int): String {
            var x = n; val sb = StringBuilder()
            while (x > 0) { x--; sb.insert(0, 'A' + x % 26); x /= 26 }
            return sb.toString()
        }

        private fun roman(n: Int): String {
            if (n <= 0 || n >= 4000) return n.toString()
            val v = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
            val s = arrayOf("M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I")
            var x = n; val sb = StringBuilder()
            for (i in v.indices) while (x >= v[i]) { sb.append(s[i]); x -= v[i] }
            return sb.toString()
        }
    }
}
