package pe.blesscker.lector.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pe.blesscker.lector.core.annot.Annot
import pe.blesscker.lector.core.annot.AnnotColor
import pe.blesscker.lector.core.annot.AnnotTool
import pe.blesscker.lector.core.annot.Pt
import pe.blesscker.lector.core.annot.PtRect
import pe.blesscker.lector.ui.annotate.AnnotateActions
import pe.blesscker.lector.ui.annotate.AnnotateContent
import pe.blesscker.lector.ui.annotate.AnnotateUi
import pe.blesscker.lector.ui.theme.LectorTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AnnotateUiTest {
    @get:Rule val rule = createComposeRule()

    private class Recorder(val state: () -> AnnotateUi, val set: (AnnotateUi) -> Unit) : AnnotateActions {
        var undo = 0; var done = 0; var page = -1
        override fun onDone() { done++ }
        override fun onUndo() { undo++ }
        override fun onRedo() {}
        override fun onTool(tool: AnnotTool) = set(state().copy(tool = tool))
        override fun onColor(color: AnnotColor) = set(state().copy(color = color))
        override fun onPage(page: Int) { this.page = page }
        override fun onViewport(widthPx: Int) {}
        override fun onMarkup(rects: List<PtRect>, underline: Boolean) {}
        override fun onInk(points: List<Pt>) {}
        override fun onAddText(at: Pt, text: String) {}
        override fun onEditText(old: Annot.FreeText, text: String) {}
        override fun onAddNote(at: Pt, text: String) {}
        override fun onEditNote(old: Annot.Note, text: String) {}
        override fun onErase(list: List<Annot>) {}
    }

    @Test fun toolsColorsAndUndo() {
        var ui by mutableStateOf(AnnotateUi(active = true, loading = false, pageCount = 3, pageIndex = 0))
        val rec = Recorder({ ui }, { ui = it })
        rule.setContent { LectorTheme { AnnotateContent(ui, rec) } }

        rule.onNodeWithTag("annot_undo").assertIsNotEnabled()
        rule.onNodeWithTag("annot_redo").assertIsNotEnabled()

        rule.onNodeWithTag("tool_PEN").performClick()
        assertEquals(AnnotTool.PEN, ui.tool)
        rule.onNodeWithTag("color_RED").performClick()
        assertEquals(AnnotColor.RED, ui.color)

        // Con Borrar los colores no aplican.
        rule.onNodeWithTag("tool_ERASER").performClick()
        rule.onNodeWithTag("color_BLUE").assertIsNotEnabled()

        ui = ui.copy(canUndo = true, hasChanges = true)
        rule.onNodeWithTag("annot_undo").assertIsEnabled().performClick()
        assertEquals(1, rec.undo)

        rule.onNodeWithTag("annot_next").performClick()
        assertEquals(1, rec.page)
        rule.onNodeWithTag("annot_done").performClick()
        assertEquals(1, rec.done)
    }
}
