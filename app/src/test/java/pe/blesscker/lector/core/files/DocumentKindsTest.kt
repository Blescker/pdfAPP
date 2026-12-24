package pe.blesscker.lector.core.files

import org.junit.Assert.assertEquals
import org.junit.Test

class DocumentKindsTest {
    @Test fun mimePdf() = assertEquals(DocumentKind.PDF, DocumentKinds.detect("application/pdf", "x.bin"))
    @Test fun mimeImage() = assertEquals(DocumentKind.IMAGE, DocumentKinds.detect("image/webp", null))
    @Test fun genericMimeFallsBackToExtension() {
        assertEquals(DocumentKind.PDF, DocumentKinds.detect("application/octet-stream", "Factura.PDF"))
        assertEquals(DocumentKind.IMAGE, DocumentKinds.detect(null, "foto.JPEG"))
        assertEquals(DocumentKind.UNKNOWN, DocumentKinds.detect(null, "notas.docx"))
        assertEquals(DocumentKind.UNKNOWN, DocumentKinds.detect(null, null))
    }
    @Test fun text() {
        assertEquals(DocumentKind.TEXT, DocumentKinds.detect("text/plain", "a.bin"))
        assertEquals(DocumentKind.TEXT, DocumentKinds.detect(null, "LEEME.TXT"))
    }
    @Test fun titles() {
        assertEquals("Manual", DocumentKinds.titleOf("Manual.pdf"))
        assertEquals("foto", DocumentKinds.titleOf("foto.png"))
        assertEquals("v1.2 informe", DocumentKinds.titleOf("v1.2 informe"))
        assertEquals(".pdf", DocumentKinds.titleOf(".pdf"))
    }
}
