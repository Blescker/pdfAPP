package pe.blesscker.lector.core.pdf.pdfbox

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pe.blesscker.lector.core.tools.CompressLevel
import pe.blesscker.lector.core.tools.PageItem
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PdfOpsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Before fun init() = PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())

    /** Documento de [n] páginas; la página i mide 200+i puntos de ancho, para reconocerla. */
    private fun doc(n: Int, offset: Int = 0): PDDocument {
        val d = PDDocument()
        repeat(n) { i -> d.addPage(PDPage(PDRectangle(200f + offset + i, 300f))) }
        return d
    }

    private fun widths(d: PDDocument) = (0 until d.numberOfPages).map { d.getPage(it).mediaBox.width.toInt() }

    private fun reload(d: PDDocument, password: String? = null): PDDocument {
        val f: File = tmp.newFile()
        d.save(f)
        d.close()
        return if (password == null) PDDocument.load(f) else PDDocument.load(f, password)
    }

    @Test fun mergeKeepsOrderAndAllPages() {
        val a = doc(2)
        val b = doc(3, offset = 100)
        val out = reload(PdfOps.merge(listOf(b, a)))
        assertEquals(listOf(300, 301, 302, 200, 201), widths(out))
        out.close(); a.close(); b.close()
    }

    @Test fun mergeAcceptsAnEncryptedSource() {
        val locked = doc(2)
        locked.protect(StandardProtectionPolicy("dueño", "clave", AccessPermission()).apply { encryptionKeyLength = 128 })
        val opened = reload(locked, "clave")
        val plain = doc(1, offset = 50)
        val out = reload(PdfOps.merge(listOf(opened, plain)))
        assertEquals(false, out.isEncrypted)
        assertEquals(listOf(200, 201, 250), widths(out))
        out.close(); opened.close(); plain.close()
    }

    @Test fun extractTakesExactRange() {
        val d = doc(7)
        val part = reload(PdfOps.extract(d, 2..4))
        assertEquals(listOf(202, 203, 204), widths(part))
        val one = reload(PdfOps.extract(d, 6..6))
        assertEquals(listOf(206), widths(one))
        part.close(); one.close(); d.close()
    }

    @Test fun organizeReordersRotatesAndDrops() {
        val d = doc(4)
        d.getPage(1).rotation = 90
        PdfOps.organize(d, listOf(PageItem(3), PageItem(1, 270), PageItem(0, 90)))
        val out = reload(d)
        assertEquals(listOf(203, 201, 200), widths(out))
        assertEquals(listOf(0, 0, 90), (0 until 3).map { out.getPage(it).rotation })
        out.close()
    }

    @Test(expected = IllegalArgumentException::class)
    fun organizeRefusesEmpty() {
        doc(2).use { PdfOps.organize(it, emptyList()) }
    }

    @Test fun refusesWhenAssemblyIsForbidden() {
        val d = doc(2)
        val perms = AccessPermission().apply { setCanAssembleDocument(false) }
        d.protect(StandardProtectionPolicy("dueño", "", perms).apply { encryptionKeyLength = 128 })
        val opened = reload(d, "")
        try {
            PdfOps.requireAssemble(opened)
            throw AssertionError("debería rechazar")
        } catch (e: ToolRefusedException) {
            assertTrue(e.message!!.contains("no permite"))
        } finally {
            opened.close()
        }
    }

    /** Una foto grande sin pérdida (ruido de color, para que pese) en una página. */
    private fun photoPdf(side: Int): PDDocument {
        val d = PDDocument()
        val page = PDPage(PDRectangle.A4)
        d.addPage(page)
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val rnd = java.util.Random(7)
        for (y in 0 until side) for (x in 0 until side) {
            val v = (x * 255 / side + rnd.nextInt(40)).coerceAtMost(255)
            bmp.setPixel(x, y, Color.rgb(v, (y * 255 / side), 255 - v))
        }
        val img = LosslessFactory.createFromImage(d, bmp)
        PDPageContentStream(d, page).use { it.drawImage(img, 50f, 200f, 400f, 400f) }
        return d
    }

    @Test fun compressShrinksABigImage() {
        val d = photoPdf(1800)
        val before = File(tmp.root, "antes.pdf").also { d.save(it) }.length()
        val n = PdfOps.compress(d, CompressLevel.HIGH)
        val after = File(tmp.root, "despues.pdf").also { d.save(it) }.length()
        d.close()
        assertEquals(1, n)
        assertTrue("antes $before, después $after", after < before / 2)
        val check = PDDocument.load(File(tmp.root, "despues.pdf"))
        val res = check.getPage(0).resources
        val img = res.getXObject(res.xObjectNames.first()) as com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
        assertEquals(CompressLevel.HIGH.maxSide, maxOf(img.width, img.height))
        assertEquals("jpg", img.suffix)
        // La máscara de transparencia original sigue puesta.
        assertTrue(img.cosObject.containsKey(com.tom_roush.pdfbox.cos.COSName.SMASK))
        check.close()
    }

    @Test fun compressLeavesTinyImagesAlone() {
        val d = photoPdf(60)
        assertEquals(0, PdfOps.compress(d, CompressLevel.HIGH))
        d.close()
    }

    @Test(expected = kotlinx.coroutines.CancellationException::class)
    fun compressStopsWhenCancelled() {
        val d = photoPdf(200)
        try {
            PdfOps.compress(d, CompressLevel.MEDIUM, check = { throw kotlinx.coroutines.CancellationException("cancelado") })
        } finally {
            d.close()
        }
    }
}
