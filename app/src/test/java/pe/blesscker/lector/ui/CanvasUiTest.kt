package pe.blesscker.lector.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pe.blesscker.lector.core.canvas.CanvasItem
import pe.blesscker.lector.core.canvas.CanvasPage
import pe.blesscker.lector.core.canvas.Paper
import pe.blesscker.lector.ui.canvas.CanvasActions
import pe.blesscker.lector.ui.canvas.CanvasContent
import pe.blesscker.lector.ui.canvas.CanvasUi
import pe.blesscker.lector.ui.theme.LectorTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CanvasUiTest {
    @get:Rule val rule = createComposeRule()

    private val item = CanvasItem(1, "content://x/1", 1200, 1600, cx = 105f, cy = 148.5f, width = 150f, height = 200f)

    @Test fun emptySheetOffersToAddAnImageAndCannotCreate() {
        var added = 0
        rule.setContent {
            LectorTheme { CanvasContent(CanvasUi(), emptyMap(), busy = false, onCancel = {}, onCreate = {}, actions = CanvasActions(add = { added++ })) }
        }
        rule.onNodeWithTag("canvas_create").assertIsNotEnabled()
        rule.onNodeWithTag("canvas_tool_Rotar 90°").assertIsNotEnabled()
        rule.onNodeWithTag("canvas_empty_add").performClick()
        assertEquals(1, added)
    }

    @Test fun selectedImageEnablesToolsAndPagesCanBeAdded() {
        val calls = mutableListOf<String>()
        var paper: Paper? = null
        val ui = CanvasUi(pages = listOf(CanvasPage(listOf(item), key = 1), CanvasPage(key = 2)), selected = 1)
        var created = false
        rule.setContent {
            LectorTheme {
                CanvasContent(
                    ui, emptyMap(), busy = false, onCancel = {}, onCreate = { created = true },
                    actions = CanvasActions(
                        rotate90 = { calls += "rotar" }, fill = { calls += "llenar" }, center = { calls += "centrar" },
                        addPage = { calls += "página" }, selectPage = { calls += "ir $it" }, paper = { paper = it },
                    ),
                )
            }
        }
        rule.onNodeWithText("Página 1 de 2").assertExists()
        rule.onNodeWithTag("canvas_tool_Rotar 90°").assertIsEnabled().performClick()
        rule.onNodeWithTag("canvas_tool_Llenar hoja").performClick()
        rule.onNodeWithTag("canvas_tool_Centrar").performClick()
        rule.onNodeWithTag("canvas_page_2").performClick()
        rule.onNodeWithTag("canvas_add_page").performClick()
        rule.onNodeWithText("Carta").performClick()
        rule.onNodeWithText("Ajustar").assertExists()
        rule.onNodeWithTag("canvas_create").assertIsEnabled().performClick()
        assertEquals(listOf("rotar", "llenar", "centrar", "ir 1", "página"), calls)
        assertEquals(Paper.LETTER, paper)
        assertTrue(created)
    }
}
