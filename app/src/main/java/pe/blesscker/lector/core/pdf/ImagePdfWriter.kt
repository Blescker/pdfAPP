package pe.blesscker.lector.core.pdf

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.Locale

/**
 * Escribe un PDF mínimo con una imagen JPEG por página, sin dependencias.
 * El JPEG va tal cual (DCTDecode): el archivo pesa casi lo mismo que la foto.
 */
object ImagePdfWriter {

    /** Una página: el JPEG, su tamaño en píxeles, la hoja en puntos y dónde va la imagen. */
    class Page(
        val jpeg: ByteArray,
        val pixelWidth: Int,
        val pixelHeight: Int,
        val layout: PdfPageLayout,
    )

    fun write(pages: List<Page>, out: OutputStream) {
        require(pages.isNotEmpty()) { "Sin páginas" }
        val buf = CountingStream(out)
        val offsets = ArrayList<Long>()
        fun obj(body: () -> Unit) {
            offsets += buf.count
            buf.ascii("${offsets.size} 0 obj\n")
            body()
            buf.ascii("\nendobj\n")
        }

        buf.ascii("%PDF-1.4\n")
        buf.write(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))

        // 1: catálogo, 2: árbol de páginas; luego por página: página, contenido, imagen.
        val pageObjIds = pages.indices.map { 3 + it * 3 }
        obj { buf.ascii("<< /Type /Catalog /Pages 2 0 R >>") }
        obj {
            buf.ascii("<< /Type /Pages /Count ${pages.size} /Kids [${pageObjIds.joinToString(" ") { "$it 0 R" }}] >>")
        }
        pages.forEachIndexed { i, p ->
            val pageId = pageObjIds[i]
            val l = p.layout
            obj {
                buf.ascii(
                    "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${n(l.pageWidth)} ${n(l.pageHeight)}] " +
                        "/Resources << /XObject << /Im0 ${pageId + 2} 0 R >> >> /Contents ${pageId + 1} 0 R >>",
                )
            }
            val content = "q ${n(l.imageWidth)} 0 0 ${n(l.imageHeight)} ${n(l.imageX)} ${n(l.imageY)} cm /Im0 Do Q"
            obj {
                buf.ascii("<< /Length ${content.length} >>\nstream\n$content\nendstream")
            }
            obj {
                buf.ascii(
                    "<< /Type /XObject /Subtype /Image /Width ${p.pixelWidth} /Height ${p.pixelHeight} " +
                        "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${p.jpeg.size} >>\nstream\n",
                )
                buf.write(p.jpeg)
                buf.ascii("\nendstream")
            }
        }

        val xref = buf.count
        val total = offsets.size + 1
        val sb = StringBuilder("xref\n0 $total\n0000000000 65535 f \n")
        offsets.forEach { sb.append(String.format(Locale.ROOT, "%010d 00000 n \n", it)) }
        sb.append("trailer\n<< /Size $total /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        buf.ascii(sb.toString())
        buf.flush()
    }

    fun toBytes(pages: List<Page>): ByteArray = ByteArrayOutputStream().also { write(pages, it) }.toByteArray()

    private fun n(v: Float) = String.format(Locale.ROOT, "%.2f", v)

    private class CountingStream(private val out: OutputStream) : OutputStream() {
        var count = 0L
            private set
        override fun write(b: Int) { out.write(b); count++ }
        override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); count += len }
        override fun flush() = out.flush()
        fun ascii(s: String) = write(s.toByteArray(Charsets.ISO_8859_1))
    }
}

/** Hoja de [pageWidth]×[pageHeight] pt con la imagen en el rectángulo (origen abajo a la izquierda). */
data class PdfPageLayout(
    val pageWidth: Float,
    val pageHeight: Float,
    val imageX: Float,
    val imageY: Float,
    val imageWidth: Float,
    val imageHeight: Float,
)

enum class SheetSize { FIT_IMAGE, A4 }

object PdfPageLayouts {
    const val A4_SHORT = 595.28f
    const val A4_LONG = 841.89f
    /** 10 mm en puntos. */
    const val MARGIN = 28.35f

    /**
     * A4: la orientación sigue a la imagen, con margen de 10 mm y la imagen centrada.
     * Ajustar a la imagen: hoja del tamaño de la imagen con el lado largo de un A4.
     */
    fun forImage(pixelWidth: Int, pixelHeight: Int, sheet: SheetSize): PdfPageLayout {
        val w = pixelWidth.coerceAtLeast(1).toFloat()
        val h = pixelHeight.coerceAtLeast(1).toFloat()
        val landscape = w > h
        return when (sheet) {
            SheetSize.FIT_IMAGE -> {
                val scale = A4_LONG / maxOf(w, h)
                PdfPageLayout(w * scale, h * scale, 0f, 0f, w * scale, h * scale)
            }
            SheetSize.A4 -> {
                val pw = if (landscape) A4_LONG else A4_SHORT
                val ph = if (landscape) A4_SHORT else A4_LONG
                val boxW = pw - 2 * MARGIN
                val boxH = ph - 2 * MARGIN
                val scale = minOf(boxW / w, boxH / h)
                val iw = w * scale
                val ih = h * scale
                PdfPageLayout(pw, ph, (pw - iw) / 2f, (ph - ih) / 2f, iw, ih)
            }
        }
    }
}
