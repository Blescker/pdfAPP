package pe.blesscker.lector.ui

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pe.blesscker.lector.core.annot.PageGeometry
import pe.blesscker.lector.core.annot.PtRect
import pe.blesscker.lector.core.pdf.pdfbox.SignaturePlacement
import pe.blesscker.lector.data.signatures.SignatureEntity
import pe.blesscker.lector.ui.sign.SavedSignature
import pe.blesscker.lector.ui.sign.SignActions
import pe.blesscker.lector.ui.sign.SignContent
import pe.blesscker.lector.ui.sign.SignPageState
import pe.blesscker.lector.ui.sign.SignUi
import pe.blesscker.lector.ui.theme.LectorTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SignUiTest {
    @get:Rule val rule = createComposeRule()

    private class Recorder(val state: () -> SignUi, val set: (SignUi) -> Unit) : SignActions {
        var applied = 0; var newPad = 0; var page = -1; var deleted: SavedSignature? = null
        override fun onBack() {}
        override fun onApply() { applied++ }
        override fun onHelp() {}
        override fun onPage(page: Int) { this.page = page }
        override fun onViewport(widthPx: Int) {}
        override fun onPlace(signatureId: Long) {
            val p = SignaturePlacement(1, 0, signatureId, PtRect(100f, 600f, 300f, 680f))
            set(state().copy(placements = state().placements + p, selected = p.id))
        }
        override fun onNew() { newPad++ }
        override fun onDeleteSignature(sig: SavedSignature) { deleted = sig }
        override fun onSelect(id: Long?) = set(state().copy(selected = id))
        override fun onMove(id: Long, rect: PtRect) {}
        override fun onRemove(id: Long) = set(state().copy(placements = state().placements.filterNot { it.id == id }, selected = null))
    }

    @Test fun placeSignatureEnablesApplyAndRemoveDisablesIt() {
        val sig = SavedSignature(SignatureEntity(5, "a.png", 300, 100, 0), Bitmap.createBitmap(300, 100, Bitmap.Config.ARGB_8888))
        var ui by mutableStateOf(
            SignUi(
                active = true, loading = false, pageCount = 3, pageIndex = 0,
                page = SignPageState(0, PageGeometry(0f, 0f, 595f, 842f, 0), emptyList(), null),
                signatures = listOf(sig),
            ),
        )
        val rec = Recorder({ ui }, { ui = it })
        rule.setContent { LectorTheme { SignContent(ui, "Contrato", rec) } }

        rule.onNodeWithText("Tus firmas").assertExists()
        rule.onNodeWithText("Contrato, página 1").assertExists()
        rule.onNodeWithTag("sign_apply").assertIsNotEnabled()
        rule.onNodeWithTag("signature_5").performClick()
        rule.onNodeWithTag("sign_apply").assertIsEnabled().performClick()
        assertEquals(1, rec.applied)
        rule.onNodeWithTag("sign_remove").performClick()
        rule.onNodeWithTag("sign_apply").assertIsNotEnabled()

        rule.onNodeWithTag("signature_new").performClick()
        assertEquals(1, rec.newPad)
        rule.onNodeWithTag("sign_next").performClick()
        assertEquals(1, rec.page)
    }
}
