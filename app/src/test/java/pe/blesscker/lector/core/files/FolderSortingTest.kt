package pe.blesscker.lector.core.files

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FolderSortingTest {
    private fun item(name: String, mime: String?, dir: Boolean = false) =
        FolderItem(Uri.EMPTY, name, name, mime, null, null, dir)

    @Test fun foldersFirstThenByNameAndHidesUnknown() {
        val sorted = FolderSorting.visibleSorted(
            listOf(
                item("zeta.pdf", "application/pdf"),
                item("Fotos", null, dir = true),
                item("notas.pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
                item("Apuntes.txt", "text/plain"),
                item("archivo", null, dir = true),
                item("b.jpg", "image/jpeg"),
            ),
        )
        assertEquals(listOf("archivo", "Fotos", "Apuntes.txt", "b.jpg", "zeta.pdf"), sorted.map { it.name })
    }
}
