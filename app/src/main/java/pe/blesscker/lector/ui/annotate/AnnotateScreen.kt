package pe.blesscker.lector.ui.annotate

import android.graphics.Paint
import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pe.blesscker.lector.core.annot.Annot
import pe.blesscker.lector.core.annot.AnnotColor
import pe.blesscker.lector.core.annot.AnnotStyle
import pe.blesscker.lector.core.annot.AnnotTool
import pe.blesscker.lector.core.annot.Pt
import pe.blesscker.lector.core.annot.PtRect
import pe.blesscker.lector.core.annot.TextSnap
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.theme.LectorTheme
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pantalla Anotar (mockup Anotar.html). Se abre encima del lector, en la página actual.
 * [onFinished] recibe el resultado al guardar, o null si se salió sin guardar.
 */
@Composable
fun AnnotateScreen(vm: AnnotateViewModel, documentTitle: String, onFinished: (SaveResult?) -> Unit) {
    val ui by vm.ui.collectAsState()
    var showSave by remember { mutableStateOf(false) }
    var confirmOverwrite by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val done: (SaveResult) -> Unit = { r ->
        if (r is SaveResult.Failed) error = r.message else onFinished(r)
    }
    val createCopy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        if (dest != null) vm.saveCopy(dest, done)
    }

    fun exit() {
        if (ui.hasChanges) showSave = true else { vm.finish(); onFinished(null) }
    }
    BackHandler(enabled = !ui.saving) { exit() }

    AnnotateContent(
        ui = ui,
        actions = object : AnnotateActions {
            override fun onDone() = exit()
            override fun onUndo() { vm.undo() }
            override fun onRedo() { vm.redo() }
            override fun onTool(tool: AnnotTool) = vm.setTool(tool)
            override fun onColor(color: AnnotColor) = vm.setColor(color)
            override fun onPage(page: Int) = vm.goToPage(page)
            override fun onViewport(widthPx: Int) = vm.setViewportWidth(widthPx)
            override fun onMarkup(rects: List<PtRect>, underline: Boolean) = vm.addMarkup(rects, underline)
            override fun onInk(points: List<Pt>) = vm.addInk(points)
            override fun onAddText(at: Pt, text: String) = vm.addText(at, text)
            override fun onEditText(old: Annot.FreeText, text: String) = vm.editText(old, text)
            override fun onAddNote(at: Pt, text: String) = vm.addNote(at, text)
            override fun onEditNote(old: Annot.Note, text: String) = vm.editNote(old, text)
            override fun onErase(list: List<Annot>) = vm.erase(list)
            override fun onPickText(at: Pt, hit: Annot.TextEdit?) = vm.pickText(at, hit)
            override fun onConfirmTextEdit(text: String) = vm.confirmTextEdit(text)
            override fun onCancelTextEdit() = vm.cancelTextEdit()
            override fun onClearNotice() = vm.clearNotice()
        },
    )

    if (showSave) {
        SaveDialog(
            onCopy = { showSave = false; createCopy.launch(copyName(documentTitle)) },
            onOverwrite = { showSave = false; confirmOverwrite = true },
            onDiscard = { showSave = false; vm.finish(); onFinished(null) },
            onDismiss = { showSave = false },
        )
    }
    if (confirmOverwrite) {
        AlertDialog(
            onDismissRequest = { confirmOverwrite = false },
            icon = { Icon(LectorIcons.Alert, null) },
            title = { Text("¿Reemplazar el original?") },
            text = { Text("Se guardarán las anotaciones dentro de «$documentTitle» y se reemplazará el archivo. Esto no se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = { confirmOverwrite = false; vm.overwrite(done) }, modifier = Modifier.testTag("confirm_overwrite")) {
                    Text("Reemplazar")
                }
            },
            dismissButton = { TextButton(onClick = { confirmOverwrite = false }) { Text("Cancelar") } },
        )
    }
    error?.let { msg ->
        AlertDialog(
            onDismissRequest = { error = null },
            title = { Text("No se guardó") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("Entendido") } },
        )
    }
}

private fun copyName(title: String): String = "${title.ifBlank { "Documento" }} (anotado).pdf"

interface AnnotateActions {
    fun onDone()
    fun onUndo()
    fun onRedo()
    fun onTool(tool: AnnotTool)
    fun onColor(color: AnnotColor)
    fun onPage(page: Int)
    fun onViewport(widthPx: Int)
    fun onMarkup(rects: List<PtRect>, underline: Boolean)
    fun onInk(points: List<Pt>)
    fun onAddText(at: Pt, text: String)
    fun onEditText(old: Annot.FreeText, text: String)
    fun onAddNote(at: Pt, text: String)
    fun onEditNote(old: Annot.Note, text: String)
    fun onErase(list: List<Annot>)
    fun onPickText(at: Pt, hit: Annot.TextEdit?) {}
    fun onConfirmTextEdit(text: String) {}
    fun onCancelTextEdit() {}
    fun onClearNotice() {}
}

/** Diálogo para escribir texto o una nota. */
private sealed interface Editing {
    data class NewText(val at: Pt) : Editing
    data class EditText(val annot: Annot.FreeText) : Editing
    data class NewNote(val at: Pt) : Editing
    data class EditNote(val annot: Annot.Note) : Editing
}

@Composable
fun AnnotateContent(ui: AnnotateUi, actions: AnnotateActions) {
    val c = LectorTheme.colors
    var editing by remember { mutableStateOf<Editing?>(null) }
    var openNote by remember { mutableStateOf<Annot.Note?>(null) }
    LaunchedEffect(ui.pageIndex) { openNote = null }
    // Si la nota abierta cambió (se editó o se deshizo), se cierra el globo.
    LaunchedEffect(ui.annotations) { if (openNote != null && ui.annotations.none { it.id == openNote?.id }) openNote = null }

    Column(Modifier.fillMaxSize().background(c.surface2).testTag("annotate_screen")) {
        AnnotateTopBar(ui, actions)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val page = ui.page
            when {
                ui.error != null -> Text(
                    ui.error, color = c.text, style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                )
                page == null -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = c.accent)
                else -> {
                    PageCanvas(
                        ui = ui,
                        onMarkup = actions::onMarkup,
                        onInk = actions::onInk,
                        onErase = actions::onErase,
                        onTapPoint = { pt, hit ->
                            when {
                                hit is Annot.Note && ui.tool != AnnotTool.ERASER -> openNote = hit
                                ui.tool == AnnotTool.TEXT && hit is Annot.FreeText -> editing = Editing.EditText(hit)
                                ui.tool == AnnotTool.TEXT -> editing = Editing.NewText(pt)
                                ui.tool == AnnotTool.NOTE -> editing = Editing.NewNote(pt)
                                ui.tool == AnnotTool.EDIT -> actions.onPickText(pt, hit as? Annot.TextEdit)
                                else -> openNote = null
                            }
                        },
                        onViewport = actions::onViewport,
                        notePosition = openNote,
                        noteCard = { note ->
                            NoteCard(
                                note = note,
                                onEdit = { openNote = null; editing = Editing.EditNote(note) },
                                onDelete = { openNote = null; actions.onErase(listOf(note)) },
                                onClose = { openNote = null },
                            )
                        },
                    )
                    if (ui.loading) CircularProgressIndicator(Modifier.align(Alignment.Center), color = c.accent)
                    val notice = ui.notice
                    LaunchedEffect(notice) { if (notice != null) { kotlinx.coroutines.delay(5000); actions.onClearNotice() } }
                    val hint = notice ?: hintFor(ui)
                    if (hint != null) {
                        Text(
                            hint,
                            color = c.text,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 8.dp, start = 16.dp, end = 16.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(c.surface.copy(alpha = 0.94f))
                                .then(if (notice != null) Modifier.clickable { actions.onClearNotice() }.testTag("annot_notice") else Modifier)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            if (ui.saving) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)).clickable(enabled = true, onClick = {}), contentAlignment = Alignment.Center) {
                    Column(
                        Modifier.clip(RoundedCornerShape(16.dp)).background(c.surface).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(color = c.accent)
                        Spacer(Modifier.height(12.dp))
                        Text("Guardando…", color = c.text)
                    }
                }
            }
        }
        AnnotateToolbar(ui, actions)
    }

    ui.textDraft?.let { d ->
        TextEntryDialog(
            title = "Editar texto del PDF",
            initial = d.text,
            placeholder = "Escribe el texto nuevo",
            note = "Se escribe con la misma fuente (${d.fontLabel}, ${"%.1f".format(java.util.Locale.ROOT, d.sizePt).removeSuffix(".0")} pt) y color. Déjalo vacío para borrarlo.",
            allowEmpty = true,
            onConfirm = actions::onConfirmTextEdit,
            onDismiss = actions::onCancelTextEdit,
        )
    }

    editing?.let { e ->
        val (title, initial) = when (e) {
            is Editing.NewText -> "Texto" to ""
            is Editing.EditText -> "Editar texto" to e.annot.text
            is Editing.NewNote -> "Nota" to ""
            is Editing.EditNote -> "Editar nota" to e.annot.text
        }
        TextEntryDialog(
            title = title,
            initial = initial,
            placeholder = if (e is Editing.NewNote || e is Editing.EditNote) "Escribe la nota" else "Escribe el texto",
            onConfirm = { text ->
                editing = null
                when (e) {
                    is Editing.NewText -> actions.onAddText(e.at, text)
                    is Editing.EditText -> actions.onEditText(e.annot, text)
                    is Editing.NewNote -> actions.onAddNote(e.at, text)
                    is Editing.EditNote -> actions.onEditNote(e.annot, text)
                }
            },
            onDismiss = { editing = null },
        )
    }
}

private fun hintFor(ui: AnnotateUi): String? {
    val page = ui.page ?: return null
    if (ui.annotations.isNotEmpty() || ui.loading) {
        return if ((ui.tool == AnnotTool.HIGHLIGHT || ui.tool == AnnotTool.UNDERLINE) && page.glyphs.isEmpty())
            "Esta página no tiene texto: marca el área arrastrando" else null
    }
    return when (ui.tool) {
        AnnotTool.HIGHLIGHT, AnnotTool.UNDERLINE ->
            if (page.glyphs.isEmpty()) "Esta página no tiene texto: marca el área arrastrando"
            else "Arrastra sobre el texto o toca una palabra"
        AnnotTool.PEN -> "Dibuja con un dedo · dos dedos para mover y acercar"
        AnnotTool.TEXT -> "Toca donde quieras escribir"
        AnnotTool.NOTE -> "Toca donde quieras dejar la nota"
        AnnotTool.EDIT -> if (page.glyphs.isEmpty()) "Esta página no tiene texto que se pueda editar" else "Toca el texto del PDF que quieras cambiar"
        AnnotTool.ERASER -> "Toca o arrastra sobre lo que quieras borrar"
    }
}

@Composable
private fun AnnotateTopBar(ui: AnnotateUi, actions: AnnotateActions) {
    val c = LectorTheme.colors
    Column(Modifier.fillMaxWidth().background(c.surface)) {
        Row(
            Modifier.statusBarsPadding().height(56.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = actions::onDone, enabled = !ui.saving) { Icon(LectorIcons.Back, "Volver", tint = c.text) }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text("Anotar", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1)
                if (ui.pageCount > 0) {
                    Text("Página ${ui.pageIndex + 1}", style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 1)
                }
            }
            val off = c.textMuted.copy(alpha = 0.4f)
            IconButton(onClick = actions::onUndo, enabled = ui.canUndo && !ui.saving, modifier = Modifier.testTag("annot_undo")) {
                Icon(LectorIcons.Undo, "Deshacer", tint = if (ui.canUndo) c.text else off, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = actions::onRedo, enabled = ui.canRedo && !ui.saving, modifier = Modifier.testTag("annot_redo")) {
                Icon(LectorIcons.Redo, "Rehacer", tint = if (ui.canRedo) c.text else off, modifier = Modifier.size(20.dp))
            }
            Box(
                Modifier
                    .padding(start = 4.dp, end = 8.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.accent)
                    .clickable(enabled = !ui.saving, role = Role.Button, onClick = actions::onDone)
                    .testTag("annot_done")
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Listo", color = c.bg, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp))
            }
        }
        HorizontalDivider(color = c.line, thickness = 1.dp)
    }
}

private val AnnotTool.icon get() = when (this) {
    AnnotTool.HIGHLIGHT -> LectorIcons.Highlight
    AnnotTool.UNDERLINE -> LectorIcons.Underline
    AnnotTool.PEN -> LectorIcons.Pen
    AnnotTool.TEXT -> LectorIcons.TextTool
    AnnotTool.EDIT -> LectorIcons.EditText
    AnnotTool.NOTE -> LectorIcons.Note
    AnnotTool.ERASER -> LectorIcons.Eraser
}

@Composable
private fun AnnotateToolbar(ui: AnnotateUi, actions: AnnotateActions) {
    val c = LectorTheme.colors
    Column(Modifier.fillMaxWidth().background(c.surface)) {
        HorizontalDivider(color = c.line, thickness = 1.dp)
        Column(
            Modifier.navigationBarsPadding().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                AnnotTool.entries.forEach { tool ->
                    val sel = tool == ui.tool
                    val tint = if (sel) c.accent else c.text
                    Column(
                        Modifier
                            .weight(1f)
                            .height(54.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (sel) c.accentSoft else Color.Transparent)
                            .clickable(role = Role.Tab, onClick = { actions.onTool(tool) })
                            .semantics { selected = sel }
                            .testTag("tool_${tool.name}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                    ) {
                        Icon(tool.icon, null, tint = tint, modifier = Modifier.size(20.dp))
                        Text(
                            tool.label, color = tint, maxLines = 1,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val colorsOn = ui.tool != AnnotTool.ERASER
                AnnotColor.entries.forEach { color ->
                    val sel = color == ui.color && colorsOn
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(enabled = colorsOn, role = Role.RadioButton, onClick = { actions.onColor(color) })
                            .semantics { selected = sel; contentDescription = color.label }
                            .testTag("color_${color.name}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(if (sel) 36.dp else 26.dp)
                                .then(if (sel) Modifier.border(2.dp, c.accent, CircleShape).padding(5.dp) else Modifier)
                                .clip(CircleShape)
                                .background(Color(color.argb).copy(alpha = if (colorsOn) 1f else 0.3f)),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (ui.pageCount > 1) {
                    IconButton(onClick = { actions.onPage(ui.pageIndex - 1) }, enabled = ui.pageIndex > 0, modifier = Modifier.testTag("annot_prev")) {
                        Icon(LectorIcons.ChevronLeft, "Página anterior", tint = if (ui.pageIndex > 0) c.text else c.textMuted.copy(alpha = 0.4f))
                    }
                    Text("${ui.pageIndex + 1}/${ui.pageCount}", color = c.textMuted, style = MaterialTheme.typography.labelMedium)
                    IconButton(
                        onClick = { actions.onPage(ui.pageIndex + 1) },
                        enabled = ui.pageIndex < ui.pageCount - 1,
                        modifier = Modifier.testTag("annot_next"),
                    ) {
                        Icon(LectorIcons.ChevronRight, "Página siguiente", tint = if (ui.pageIndex < ui.pageCount - 1) c.text else c.textMuted.copy(alpha = 0.4f))
                    }
                }
            }
        }
    }
}

/** Lo que se está dibujando con el dedo, antes de soltar. */
private sealed interface Draft {
    data class Marks(val rects: List<PtRect>) : Draft
    data class Stroke(val points: List<Pt>) : Draft
    data class Erasing(val ids: Set<Long>) : Draft
}

@Composable
private fun PageCanvas(
    ui: AnnotateUi,
    onMarkup: (List<PtRect>, Boolean) -> Unit,
    onInk: (List<Pt>) -> Unit,
    onErase: (List<Annot>) -> Unit,
    onTapPoint: (Pt, Annot?) -> Unit,
    onViewport: (Int) -> Unit,
    notePosition: Annot.Note?,
    noteCard: @Composable (Annot.Note) -> Unit,
) {
    val page = ui.page ?: return
    val g = page.geometry
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    BoxWithConstraints(Modifier.fillMaxSize().testTag("annot_page")) {
        val cw = constraints.maxWidth.toFloat()
        val ch = constraints.maxHeight.toFloat()
        LaunchedEffect(constraints.maxWidth) { onViewport(constraints.maxWidth) }
        val margin = with(density) { 12.dp.toPx() }
        // Página entera a la vista; dos dedos para acercar hasta 5x.
        val fit = min((cw - margin * 2) / g.displayWidth, (ch - margin * 2) / g.displayHeight).coerceAtLeast(0.01f)
        val pw = g.displayWidth * fit
        val ph = g.displayHeight * fit
        val origin = Offset((cw - pw) / 2f, (ch - ph) / 2f)

        var zoom by remember(page.index) { mutableFloatStateOf(1f) }
        var pan by remember(page.index) { mutableStateOf(Offset.Zero) }
        var draft by remember(page.index) { mutableStateOf<Draft?>(null) }
        // "Mover": con zoom, un dedo recorre la página en vez de dibujar.
        var moveMode by remember(page.index) { mutableStateOf(false) }
        LaunchedEffect(zoom > 1.01f) { if (zoom <= 1.01f) moveMode = false }
        val moveState = rememberUpdatedState(moveMode)

        fun clampPan(p: Offset, z: Float): Offset {
            fun axis(v: Float, size: Float, container: Float, o: Float): Float {
                val scaled = size * z
                return if (scaled <= container) (container - scaled) / 2f - o
                else v.coerceIn(container - scaled - o, -o)
            }
            return Offset(axis(p.x, pw, cw, origin.x), axis(p.y, ph, ch, origin.y))
        }

        val state = rememberUpdatedState(ui)
        val markupCb = rememberUpdatedState(onMarkup)
        val inkCb = rememberUpdatedState(onInk)
        val eraseCb = rememberUpdatedState(onErase)
        val tapCb = rememberUpdatedState(onTapPoint)
        val scale = fit * zoom

        fun toPt(o: Offset): Pt {
            val x = (o.x - origin.x - pan.x) / (fit * zoom)
            val y = (o.y - origin.y - pan.y) / (fit * zoom)
            return Pt(x, y)
        }

        val gestures = Modifier.pointerInput(page.index, fit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val u = state.value
                val glyphs = u.page?.glyphs.orEmpty()
                val slopPt = 10f / (fit * zoom) * density.density
                val start = toPt(down.position)
                // Las herramientas de tocar (texto, nota, editar) mueven la página al arrastrar.
                val tapTool = u.tool == AnnotTool.TEXT || u.tool == AnnotTool.NOTE || u.tool == AnnotTool.EDIT
                val panOnly = moveState.value || tapTool
                var transforming = false
                var moved = false
                val stroke = ArrayList<Pt>().apply { add(start) }
                val startGlyph = TextSnap.nearest(glyphs, start.x, start.y, 18f)
                val erased = LinkedHashSet<Long>()
                fun eraseAt(p: Pt) {
                    state.value.annotations.filter { it.hit(p.x, p.y, slopPt) }.forEach { erased += it.id }
                    draft = Draft.Erasing(erased.toSet())
                }
                if (u.tool == AnnotTool.ERASER && !panOnly) eraseAt(start)
                while (true) {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty()) break
                    if (pressed.size >= 2) {
                        if (!transforming) { transforming = true; draft = null }
                        val z = event.calculateZoom()
                        val c = event.calculateCentroid(useCurrent = true)
                        val newZoom = (zoom * z).coerceIn(1f, 5f)
                        val local = (c - origin - pan) / zoom
                        pan = clampPan(c - origin - local * newZoom + event.calculatePan(), newZoom)
                        zoom = newZoom
                        event.changes.forEach { it.consume() }
                        continue
                    }
                    val ch0 = pressed.first()
                    if (!moved && (ch0.position - down.position).getDistance() > touchSlop) moved = true
                    // Tras pellizcar, el dedo que queda mueve la página; lo mismo en modo Mover.
                    if (transforming || panOnly) {
                        if (transforming || moved) pan = clampPan(pan + ch0.positionChange(), zoom)
                        event.changes.forEach { it.consume() }
                        continue
                    }
                    if (moved) {
                        val p = toPt(ch0.position)
                        when (u.tool) {
                            AnnotTool.HIGHLIGHT, AnnotTool.UNDERLINE -> {
                                draft = Draft.Marks(
                                    if (glyphs.isNotEmpty() && startGlyph >= 0) {
                                        val end = TextSnap.nearest(glyphs, p.x, p.y, Float.MAX_VALUE)
                                        TextSnap.select(glyphs, startGlyph, end)
                                    } else if (glyphs.isEmpty()) {
                                        listOf(PtRect(min(start.x, p.x), min(start.y, p.y), maxOf(start.x, p.x), maxOf(start.y, p.y)))
                                    } else emptyList(),
                                )
                            }
                            AnnotTool.PEN -> {
                                val last = stroke.last()
                                if (hypot(p.x - last.x, p.y - last.y) > 0.3f) stroke += p
                                draft = Draft.Stroke(stroke.toList())
                            }
                            AnnotTool.ERASER -> eraseAt(p)
                            else -> Unit
                        }
                    }
                    ch0.consume()
                }
                if (transforming || (panOnly && moved)) { draft = null; return@awaitEachGesture }
                // En modo Mover, tocar no dibuja ni marca.
                if (moveState.value && !tapTool) { draft = null; return@awaitEachGesture }
                val d = draft
                draft = null
                val now = state.value
                when (now.tool) {
                    AnnotTool.HIGHLIGHT, AnnotTool.UNDERLINE -> {
                        val underline = now.tool == AnnotTool.UNDERLINE
                        if (moved) {
                            val rects = (d as? Draft.Marks)?.rects.orEmpty()
                            if (rects.isNotEmpty()) markupCb.value(rects, underline)
                        } else {
                            val hit = now.annotations.lastOrNull { it is Annot.Note && it.hit(start.x, start.y, slopPt) }
                            if (hit != null) tapCb.value(start, hit)
                            else if (startGlyph >= 0) {
                                val w = TextSnap.word(glyphs, startGlyph)
                                if (!w.isEmpty()) markupCb.value(TextSnap.select(glyphs, w.first, w.last), underline)
                            } else tapCb.value(start, null)
                        }
                    }
                    AnnotTool.PEN -> {
                        val hit = if (!moved) now.annotations.lastOrNull { it is Annot.Note && it.hit(start.x, start.y, slopPt) } else null
                        if (hit != null) tapCb.value(start, hit) else inkCb.value(stroke)
                    }
                    AnnotTool.ERASER -> {
                        val gone = now.annotations.filter { it.id in erased }
                        if (gone.isNotEmpty()) eraseCb.value(gone)
                    }
                    AnnotTool.TEXT, AnnotTool.NOTE, AnnotTool.EDIT -> if (!moved) {
                        tapCb.value(start, now.annotations.lastOrNull { it.hit(start.x, start.y, slopPt) })
                    }
                }
            }
        }

        val bitmap = remember(page.bitmap) { page.bitmap?.asImageBitmap() }
        val textPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.SANS_SERIF } }
        val editMark = LectorTheme.colors.accent
        val d = draft
        Canvas(Modifier.fillMaxSize().then(gestures)) {
            withTransform({
                translate(origin.x + pan.x, origin.y + pan.y)
                scale(scale, scale, Offset.Zero)
            }) {
                drawRect(Color.Black.copy(alpha = 0.10f), topLeft = Offset(0f, 0.8f / scale), size = Size(g.displayWidth, g.displayHeight + 1.5f / scale))
                drawRect(Color.White, size = Size(g.displayWidth, g.displayHeight))
                if (bitmap != null) {
                    drawImage(
                        bitmap,
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(g.displayWidth.roundToInt(), g.displayHeight.roundToInt()),
                        filterQuality = FilterQuality.Medium,
                    )
                }
                val erasing = (d as? Draft.Erasing)?.ids.orEmpty()
                ui.annotations.forEach { a -> drawAnnot(a, textPaint, scale, faded = a.id in erasing) }
                if (ui.tool == AnnotTool.EDIT) ui.annotations.forEach { a ->
                    if (a is Annot.TextEdit) {
                        val b = a.box.outset(1.5f)
                        drawRect(editMark, Offset(b.left, b.top), Size(b.width, b.height), style = Stroke(width = 1.2f / scale * density.density))
                    }
                }
                when (d) {
                    is Draft.Marks -> drawMarkup(d.rects, ui.color.argb, ui.tool == AnnotTool.UNDERLINE)
                    is Draft.Stroke -> drawInk(listOf(d.points), ui.color.argb, AnnotStyle.PEN_WIDTH, 1f)
                    else -> Unit
                }
            }
        }

        if (zoom > 1.01f) {
            val c = LectorTheme.colors
            Row(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
                    .heightIn(min = 44.dp)
                    .shadow(4.dp, RoundedCornerShape(22.dp))
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (moveMode) c.accent else c.surface)
                    .clickable(role = Role.Switch) { moveMode = !moveMode }
                    .semantics { selected = moveMode }
                    .padding(horizontal = 16.dp)
                    .testTag("annot_move"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (moveMode) "Mover: activado" else "Mover",
                    color = if (moveMode) c.bg else c.text,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }

        if (notePosition != null) {
            val b = notePosition.bounds()
            val x = origin.x + pan.x + b.left * scale
            val gap = with(density) { 6.dp.toPx() }
            val cardW = with(density) { 240.dp.toPx() }
            var cardH by remember(notePosition.id) { mutableFloatStateOf(with(density) { 120.dp.toPx() }) }
            val below = origin.y + pan.y + b.bottom * scale + gap
            val above = origin.y + pan.y + b.top * scale - gap - cardH
            // Debajo de la nota si cabe; si no, encima, para no taparla.
            val py = (if (below + cardH <= ch || above < 0f) below else above).coerceIn(0f, (ch - cardH).coerceAtLeast(0f))
            val px = x.coerceIn(with(density) { 8.dp.toPx() }, (cw - cardW - with(density) { 8.dp.toPx() }).coerceAtLeast(0f))
            Box(
                Modifier
                    .offset { IntOffset(px.roundToInt(), py.roundToInt()) }
                    .onSizeChanged { if (it.height > 0) cardH = it.height.toFloat() },
            ) { noteCard(notePosition) }
        }
    }
}

private fun DrawScope.drawMarkup(rects: List<PtRect>, argb: Int, underline: Boolean, alpha: Float = 1f) {
    val color = Color(argb)
    rects.forEach { r ->
        if (underline) {
            val y = r.bottom - AnnotStyle.UNDERLINE_WIDTH
            drawLine(color.copy(alpha = alpha), Offset(r.left, y), Offset(r.right, y), strokeWidth = AnnotStyle.UNDERLINE_WIDTH)
        } else {
            drawRect(color.copy(alpha = AnnotStyle.HIGHLIGHT_OPACITY * alpha), Offset(r.left, r.top), Size(r.width, r.height), blendMode = BlendMode.Multiply)
        }
    }
}

private fun DrawScope.drawInk(strokes: List<List<Pt>>, argb: Int, width: Float, alpha: Float) {
    val color = Color(argb).copy(alpha = alpha)
    strokes.forEach { s ->
        if (s.size == 1) {
            drawCircle(color, radius = width / 2f, center = Offset(s[0].x, s[0].y))
            return@forEach
        }
        val path = Path().apply {
            moveTo(s[0].x, s[0].y)
            for (i in 1 until s.size) lineTo(s[i].x, s[i].y)
        }
        drawPath(path, color, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private fun DrawScope.drawAnnot(a: Annot, paint: Paint, scale: Float, faded: Boolean) {
    val alpha = if (faded) 0.25f else 1f
    when (a) {
        is Annot.Markup -> drawMarkup(a.rects, a.color, a.underline, alpha)
        is Annot.Ink -> drawInk(a.strokes, a.color, a.width, alpha)
        is Annot.FreeText -> {
            paint.color = a.color
            paint.alpha = (255 * alpha).toInt()
            paint.textSize = a.fontSize
            val pad = AnnotStyle.TEXT_PAD
            a.text.lines().forEachIndexed { i, line ->
                drawContext.canvas.nativeCanvas.drawText(line, a.rect.left + pad + 1f, a.rect.top + pad + a.fontSize * (0.9f + 1.25f * i), paint)
            }
        }
        // El texto cambiado ya está en la imagen de la página; aquí solo se marca al borrarlo.
        is Annot.TextEdit -> if (faded) {
            drawRect(Color(0xFFE5484D).copy(alpha = 0.18f), Offset(a.box.left, a.box.top), Size(a.box.width, a.box.height))
        }
        is Annot.Note -> {
            val b = a.bounds()
            drawRoundRect(Color(a.color).copy(alpha = alpha), Offset(b.left, b.top), Size(b.width, b.height), CornerRadius(4f))
            val fill = Color(a.color)
            val dark = 0.299f * fill.red + 0.587f * fill.green + 0.114f * fill.blue < 0.5f
            val ink = (if (dark) Color.White else Color(0xFF1B1C1E)).copy(alpha = alpha)
            val s = b.width / 24f
            val path = Path().apply {
                moveTo(b.left + 5 * s, b.top + 5 * s); lineTo(b.left + 19 * s, b.top + 5 * s); lineTo(b.left + 19 * s, b.top + 15 * s)
                lineTo(b.left + 15 * s, b.top + 19 * s); lineTo(b.left + 5 * s, b.top + 19 * s); close()
            }
            drawPath(path, ink, style = Stroke(width = 1.6f * s, join = StrokeJoin.Round))
        }
    }
}

@Composable
private fun NoteCard(note: Annot.Note, onEdit: () -> Unit, onDelete: () -> Unit, onClose: () -> Unit) {
    val c = LectorTheme.colors
    Column(
        Modifier
            .widthIn(max = 240.dp)
            .shadow(6.dp, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .background(c.surface)
            .border(1.dp, c.line, RoundedCornerShape(12.dp))
            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 2.dp)
            .testTag("note_card"),
    ) {
        Text("Nota", color = c.text, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp))
        Text(
            note.text, color = c.text,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 17.sp),
            modifier = Modifier.padding(end = 8.dp).heightIn(max = 160.dp).verticalScroll(rememberScrollState()),
        )
        Row(Modifier.align(Alignment.End)) {
            TextButton(onClick = onDelete) { Text("Borrar") }
            TextButton(onClick = onEdit) { Text("Editar") }
            TextButton(onClick = onClose) { Text("Cerrar") }
        }
    }
}

@Composable
private fun TextEntryDialog(
    title: String,
    initial: String,
    placeholder: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    note: String? = null,
    allowEmpty: Boolean = false,
) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (note != null) Text(note, color = LectorTheme.colors.textMuted, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(AnnotStyle.MAX_TEXT) },
                placeholder = { Text(placeholder) },
                minLines = 2,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("annot_text_field"),
            )
          }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = allowEmpty || text.isNotBlank(), modifier = Modifier.testTag("annot_text_ok")) { Text("Listo") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun SaveDialog(onCopy: () -> Unit, onOverwrite: () -> Unit, onDiscard: () -> Unit, onDismiss: () -> Unit) {
    val c = LectorTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Guardar anotaciones") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Se guardan dentro del PDF como anotaciones estándar: se ven también en otros lectores.",
                    color = c.textMuted, style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(4.dp))
                SaveOption("Guardar copia", "Crea un PDF nuevo; el original queda igual.", primary = true, tag = "save_copy", onClick = onCopy)
                SaveOption("Guardar", "Reemplaza el archivo original.", primary = false, tag = "save_overwrite", onClick = onOverwrite)
                SaveOption("Descartar cambios", "Sale sin guardar las anotaciones.", primary = false, tag = "save_discard", onClick = onDiscard)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Seguir anotando") } },
    )
}

@Composable
internal fun SaveOption(title: String, detail: String, primary: Boolean, tag: String, onClick: () -> Unit) {
    val c = LectorTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (primary) c.accentSoft else c.surface2)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag)
            .heightIn(min = 52.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, color = if (primary) c.accent else c.text, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
        Text(detail, color = c.textMuted, style = MaterialTheme.typography.bodySmall)
    }
}
