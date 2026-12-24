package pe.blesscker.lector.ui.canvas

import android.net.Uri
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import pe.blesscker.lector.appContainer
import pe.blesscker.lector.core.annot.Pt
import pe.blesscker.lector.core.canvas.CanvasItem
import pe.blesscker.lector.core.canvas.CanvasLayout
import pe.blesscker.lector.core.canvas.CanvasPage
import pe.blesscker.lector.core.canvas.CanvasQuality
import pe.blesscker.lector.core.canvas.Corner
import pe.blesscker.lector.core.canvas.Crop
import pe.blesscker.lector.core.canvas.Edge
import pe.blesscker.lector.core.canvas.Paper
import pe.blesscker.lector.core.canvas.Sheet
import pe.blesscker.lector.core.canvas.SizeMm
import pe.blesscker.lector.core.canvas.SnapGuides
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.theme.LectorTheme
import pe.blesscker.lector.ui.tools.Segmented
import pe.blesscker.lector.ui.tools.reorderGestures
import pe.blesscker.lector.ui.tools.reorderItem
import pe.blesscker.lector.ui.tools.rememberGridReorder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Lienzo "Imagen a PDF": hojas en blanco donde se ponen, mueven, escalan, giran y recortan
 * imágenes. Las guías pegan la imagen al centro, a los márgenes, a los bordes y a las otras imágenes.
 */
@Composable
fun CanvasScreen(start: List<Uri>, startSheet: Sheet?, startAngle: Float, title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val c = context.appContainer
    val vm: CanvasViewModel = viewModel {
        CanvasViewModel(c.canvasImages, c.canvasWriter, c.files, c.toolJobs)
    }
    LaunchedEffect(Unit) { vm.start(start, startSheet, startAngle) }
    val ui by vm.ui.collectAsState()
    val jobState by c.toolJobs.state.collectAsState()
    val busy = jobState is pe.blesscker.lector.core.tools.ToolJobState.Running

    var quality by rememberSaveable { mutableStateOf(CanvasQuality.MEDIUM) }
    var askQuality by remember { mutableStateOf(false) }
    var askDiscard by remember { mutableStateOf(false) }
    var sheetDialog by remember { mutableStateOf(false) }
    var deletePage by remember { mutableStateOf<Int?>(null) }
    val snackbar = remember { SnackbarHostState() }

    val pickAdd = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.add(uris, onePerPage = false)
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        if (dest != null && vm.create(dest, quality)) onBack()
    }
    LaunchedEffect(ui.message) {
        ui.message?.let { snackbar.showSnackbar(it, withDismissAction = true); vm.messageShown() }
    }

    val leave = { if (ui.imageCount > 0) askDiscard = true else onBack() }
    BackHandler { if (ui.cropping != null) vm.cancelCrop() else leave() }

    CanvasContent(
        ui = ui,
        previews = vm.previews,
        busy = busy,
        snackbar = snackbar,
        onCancel = leave,
        onCreate = { askQuality = true },
        actions = CanvasActions(
            select = vm::select, move = vm::move, settle = vm::settle, front = vm::bringToFront,
            rotate90 = vm::rotate90, crop = vm::startCrop, fill = vm::fillSheet, center = vm::center,
            remove = vm::removeSelected, add = { pickAdd.launch(arrayOf("image/*")) },
            paper = vm::setPaper, sheetOptions = { sheetDialog = true },
            selectPage = vm::selectPage, addPage = vm::addPage, deletePage = { i ->
                if (ui.pages.getOrNull(i)?.items.isNullOrEmpty()) vm.deletePage(i) else deletePage = i
            },
            movePage = vm::movePage, setCrop = vm::setCrop, commitCrop = vm::commitCrop, cancelCrop = vm::cancelCrop,
        ),
    )

    if (askQuality) {
        QualityDialog(quality, onSelect = { quality = it }, onDismiss = { askQuality = false }) {
            askQuality = false
            val stamp = SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.ROOT).format(Date())
            create.launch("$title $stamp.pdf")
        }
    }
    if (askDiscard) {
        AlertDialog(
            onDismissRequest = { askDiscard = false },
            title = { Text("¿Salir sin crear el PDF?") },
            text = { Text("Se pierde lo que armaste en el lienzo. Tus imágenes no se tocan.") },
            confirmButton = { TextButton(onClick = { askDiscard = false; onBack() }) { Text("Salir") } },
            dismissButton = { TextButton(onClick = { askDiscard = false }) { Text("Seguir editando") } },
        )
    }
    deletePage?.let { i ->
        AlertDialog(
            onDismissRequest = { deletePage = null },
            title = { Text("¿Quitar la página ${i + 1}?") },
            text = { Text("Sus imágenes salen del lienzo (los archivos no se tocan).") },
            confirmButton = { TextButton(onClick = { vm.deletePage(i); deletePage = null }) { Text("Quitar") } },
            dismissButton = { TextButton(onClick = { deletePage = null }) { Text("Cancelar") } },
        )
    }
    if (sheetDialog) {
        SheetDialog(ui.sheet, onLandscape = vm::setLandscape, onMargin = vm::setMargin, onDismiss = { sheetDialog = false })
    }
}

/** Lo que la pantalla puede pedir; separado para probar la UI sin ViewModel. */
class CanvasActions(
    val select: (Long?) -> Unit = {},
    val move: (CanvasItem) -> Unit = {},
    val settle: () -> Unit = {},
    val front: (Long) -> Unit = {},
    val rotate90: () -> Unit = {},
    val crop: () -> Unit = {},
    val fill: () -> Unit = {},
    val center: () -> Unit = {},
    val remove: () -> Unit = {},
    val add: () -> Unit = {},
    val paper: (Paper) -> Unit = {},
    val sheetOptions: () -> Unit = {},
    val selectPage: (Int) -> Unit = {},
    val addPage: () -> Unit = {},
    val deletePage: (Int) -> Unit = {},
    val movePage: (Int, Int) -> Unit = { _, _ -> },
    val setCrop: (Crop) -> Unit = {},
    val commitCrop: () -> Unit = {},
    val cancelCrop: () -> Unit = {},
)

@Composable
fun CanvasContent(
    ui: CanvasUi,
    previews: Map<String, ImageBitmap>,
    busy: Boolean,
    onCancel: () -> Unit,
    onCreate: () -> Unit,
    actions: CanvasActions,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    val c = LectorTheme.colors
    Column(Modifier.fillMaxSize().background(c.bg)) {
        CanvasTopBar(ui, busy, onCancel, onCreate)
        Box(Modifier.weight(1f).fillMaxWidth().background(c.surface2)) {
            SheetEditor(ui, previews, actions)
            if (ui.page.items.isEmpty() && ui.loading == 0) {
                Button(
                    onClick = actions.add,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent),
                    modifier = Modifier.align(Alignment.Center).heightIn(min = 48.dp).testTag("canvas_empty_add"),
                ) { Icon(LectorIcons.Plus, null); Spacer(Modifier.width(8.dp)); Text("Añadir imagen") }
            }
            val hint = when {
                ui.loading > 0 -> "Leyendo imágenes…"
                ui.cropping != null -> "Arrastra las esquinas o el recuadro para recortar"
                ui.selected != null -> "Arrastra la imagen: se pega al centro y a los márgenes"
                ui.page.items.isNotEmpty() -> "Toca una imagen para moverla, escalarla o girarla"
                else -> null
            }
            if (hint != null) {
                Text(
                    hint, color = c.textMuted, fontSize = 12.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 6.dp, start = 16.dp, end = 16.dp),
                )
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
        if (ui.cropping != null) CropBar(actions) else ToolsBar(ui, previews, actions)
    }
}

@Composable
private fun CanvasTopBar(ui: CanvasUi, busy: Boolean, onCancel: () -> Unit, onCreate: () -> Unit) {
    val c = LectorTheme.colors
    Row(
        Modifier.fillMaxWidth().background(c.surface).statusBarsPadding().height(60.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 44.dp).testTag("canvas_cancel")) {
            Icon(LectorIcons.Close, null, tint = c.text, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Cancelar", color = c.text, fontSize = 14.sp)
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Imagen a PDF", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text("Página ${ui.current + 1} de ${ui.pages.size}", color = c.textMuted, fontSize = 12.sp, maxLines = 1)
        }
        Button(
            onClick = onCreate,
            enabled = ui.imageCount > 0 && ui.loading == 0 && ui.cropping == null && !busy,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.accent),
            modifier = Modifier.heightIn(min = 44.dp).testTag("canvas_create"),
        ) { Text("Crear PDF", fontWeight = FontWeight.SemiBold) }
    }
}

/** Escala y origen de la hoja en pantalla: px por mm. */
private data class Geometry(val scale: Float, val origin: Offset, val size: SizeMm) {
    fun toMm(p: Offset) = Pt((p.x - origin.x) / scale, (p.y - origin.y) / scale)
    fun toPx(p: Pt) = Offset(origin.x + p.x * scale, origin.y + p.y * scale)
    val rect: Rect get() = Rect(origin, Size(size.width * scale, size.height * scale))
}

private enum class DragKind { NONE, MOVE, CORNER, EDGE, ROTATE, CROP_CORNER, CROP_MOVE }

@Composable
private fun SheetEditor(ui: CanvasUi, previews: Map<String, ImageBitmap>, actions: CanvasActions) {
    val c = LectorTheme.colors
    val density = LocalDensity.current
    val view = LocalView.current
    val slop = LocalViewConfiguration.current.touchSlop
    val measurer = rememberTextMeasurer()
    var guides by remember { mutableStateOf<List<SnapGuides.Guide>>(emptyList()) }
    var angleLabel by remember { mutableStateOf<String?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().testTag("canvas_sheet")) {
        val pad = with(density) { 20.dp.toPx() }
        // Arriba cabe el asa de girar (30 dp sobre la hoja + su círculo).
        val topPad = with(density) { 52.dp.toPx() }
        val bottomPad = with(density) { 44.dp.toPx() }
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val size = ui.pageSize
        val scale = minOf((w - 2 * pad) / size.width, (h - topPad - bottomPad) / size.height).coerceAtLeast(0.1f)
        val geom = Geometry(scale, Offset((w - size.width * scale) / 2f, topPad + (h - topPad - bottomPad - size.height * scale) / 2f), size)
        val state by rememberUpdatedState(ui)
        val g by rememberUpdatedState(geom)

        Canvas(
            Modifier.fillMaxSize().semantics { contentDescription = "Hoja ${ui.current + 1}" }.pointerInput(Unit) {
                val handleR = 24.dp.toPx()
                val rotateGap = 30.dp.toPx()
                val threshold = 8.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val s = state
                    val geo = g
                    val p0 = geo.toMm(down.position)
                    val r = handleR / geo.scale
                    val thr = threshold / geo.scale
                    val sel = s.selectedItem
                    var kind = DragKind.NONE
                    var corner = Corner.BOTTOM_RIGHT
                    var edge = Edge.RIGHT
                    var item0: CanvasItem? = null
                    var grab = Offset.Zero
                    var cropCorner = 0
                    fun near(a: Pt) = hypot(a.x - p0.x, a.y - p0.y) <= r

                    val crop = s.cropping
                    if (crop != null && sel != null) {
                        val full = CanvasLayout.applyCrop(sel, Crop.FULL)
                        item0 = full
                        val pts = cropCorners(full, crop)
                        val hit = pts.indexOfFirst { near(it) }
                        if (hit >= 0) { kind = DragKind.CROP_CORNER; cropCorner = hit }
                        else if (CanvasLayout.hit(full, p0.x, p0.y)) kind = DragKind.CROP_MOVE
                    } else {
                        if (sel != null) {
                            val rot = CanvasLayout.rotateHandle(sel, rotateGap / geo.scale)
                            val hitCorner = Corner.entries.firstOrNull { near(CanvasLayout.corner(sel, it)) }
                            val hitEdge = Edge.entries.firstOrNull { near(CanvasLayout.edge(sel, it)) }
                            when {
                                near(rot) -> kind = DragKind.ROTATE
                                hitCorner != null -> { kind = DragKind.CORNER; corner = hitCorner; val k = CanvasLayout.corner(sel, hitCorner); grab = Offset(k.x - p0.x, k.y - p0.y) }
                                hitEdge != null -> { kind = DragKind.EDGE; edge = hitEdge; val k = CanvasLayout.edge(sel, hitEdge); grab = Offset(k.x - p0.x, k.y - p0.y) }
                            }
                            if (kind != DragKind.NONE) item0 = sel
                        }
                        if (kind == DragKind.NONE) {
                            val hit = s.page.items.lastOrNull { CanvasLayout.hit(it, p0.x, p0.y) }
                            if (hit != null) {
                                kind = DragKind.MOVE; item0 = hit; grab = Offset(hit.cx - p0.x, hit.cy - p0.y)
                                if (hit.id != s.selected) actions.select(hit.id)
                            } else actions.select(null)
                        }
                    }
                    val start = item0 ?: return@awaitEachGesture
                    val lines = CanvasLayout.guides(s.pageSize, s.sheet, s.page.items.filter { it.id != start.id })
                    val a0 = start.angle
                    val f0 = CanvasLayout.fingerAngle(start, p0)
                    var startCrop = crop ?: Crop.FULL
                    var lastKey = emptySet<Pair<SnapGuides.Axis, Float>>()
                    var lastSnapped = CanvasLayout.isRightAngle(a0)
                    var moved = false
                    var travel = 0f
                    fun tick() = view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    fun show(active: List<SnapGuides.Guide>) {
                        val key = active.map { it.axis to it.pos }.toSet()
                        if (!lastKey.containsAll(key)) tick()
                        lastKey = key
                        guides = active
                    }

                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        travel += ch.positionChange().getDistance()
                        if (!moved && travel < slop) continue
                        if (!moved && kind == DragKind.MOVE) actions.front(start.id)
                        moved = true
                        ch.consume()
                        val f = geo.toMm(ch.position)
                        val fx = f.x + grab.x; val fy = f.y + grab.y
                        when (kind) {
                            DragKind.MOVE -> {
                                val (it, res) = CanvasLayout.move(start, fx, fy, lines, thr)
                                actions.move(it); show(res.active)
                            }
                            DragKind.CORNER -> {
                                val (it, res) = CanvasLayout.resizeCorner(start, corner, Pt(fx, fy), lines, thr)
                                actions.move(it); show(res?.active.orEmpty())
                            }
                            DragKind.EDGE -> actions.move(CanvasLayout.resizeEdge(start, edge, Pt(fx, fy)))
                            DragKind.ROTATE -> {
                                val snap = CanvasLayout.snapAngle(a0 + CanvasLayout.fingerAngle(start, f) - f0)
                                if (snap.snapped && !lastSnapped) tick()
                                lastSnapped = snap.snapped
                                angleLabel = "${snap.angle.roundToInt() % 360}°"
                                actions.move(start.copy(angle = snap.angle))
                            }
                            DragKind.CROP_CORNER -> {
                                val (u, v) = CanvasLayout.toLocal(start, f.x, f.y)
                                val nx = (u / start.width + 0.5f).coerceIn(0f, 1f)
                                val ny = (v / start.height + 0.5f).coerceIn(0f, 1f)
                                val m = Crop.MIN
                                val cc = startCrop
                                val next = when (cropCorner) {
                                    0 -> cc.copy(left = minOf(nx, cc.right - m), top = minOf(ny, cc.bottom - m))
                                    1 -> cc.copy(right = maxOf(nx, cc.left + m), top = minOf(ny, cc.bottom - m))
                                    2 -> cc.copy(right = maxOf(nx, cc.left + m), bottom = maxOf(ny, cc.top + m))
                                    else -> cc.copy(left = minOf(nx, cc.right - m), bottom = maxOf(ny, cc.top + m))
                                }
                                actions.setCrop(next)
                            }
                            DragKind.CROP_MOVE -> {
                                val (u0, v0) = CanvasLayout.toLocal(start, p0.x, p0.y)
                                val (u, v) = CanvasLayout.toLocal(start, f.x, f.y)
                                val dx = ((u - u0) / start.width).coerceIn(-startCrop.left, 1f - startCrop.right)
                                val dy = ((v - v0) / start.height).coerceIn(-startCrop.top, 1f - startCrop.bottom)
                                actions.setCrop(Crop(startCrop.left + dx, startCrop.top + dy, startCrop.right + dx, startCrop.bottom + dy))
                            }
                            DragKind.NONE -> Unit
                        }
                    }
                    guides = emptyList()
                    angleLabel = null
                    if (moved && kind != DragKind.CROP_CORNER && kind != DragKind.CROP_MOVE) actions.settle()
                    @Suppress("UNUSED_VALUE")
                    startCrop = Crop.FULL
                }
            },
        ) {
            val sheetRect = geom.rect
            // Hoja con una sombra suave.
            drawRoundRect(Color.Black.copy(alpha = 0.10f), sheetRect.topLeft + Offset(0f, 3.dp.toPx()), sheetRect.size, androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
            drawRect(Color.White, sheetRect.topLeft, sheetRect.size)
            val margin = ui.sheet.effectiveMargin
            if (margin > 0f) {
                val m = margin * geom.scale
                drawRect(
                    Color(0xFF9AA0A6), Offset(sheetRect.left + m, sheetRect.top + m), Size(sheetRect.width - 2 * m, sheetRect.height - 2 * m),
                    style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))),
                )
                val label = measurer.measure("margen ${margin.roundToInt()} mm", TextStyle(fontSize = 9.sp, color = Color(0xFF5C6066)))
                if (m > label.size.height + 4) drawText(label, topLeft = Offset(sheetRect.left + m + 4.dp.toPx(), sheetRect.top + (m - label.size.height) / 2f))
            }
            val cropping = ui.cropping
            clipRect(sheetRect.left, sheetRect.top, sheetRect.right, sheetRect.bottom) {
                ui.page.items.forEach { item ->
                    if (cropping != null && item.id == ui.selected) return@forEach
                    drawItem(item, previews[item.source], geom)
                }
            }
            val sel = ui.selectedItem
            if (sel != null && cropping != null) {
                drawCropOverlay(sel, cropping, previews[sel.source], geom, c.accent)
            } else if (sel != null) {
                drawSelection(sel, geom, c.accent, 30.dp.toPx())
            }
            // Guías activas: línea naranja de lado a lado y una etiqueta por eje.
            val labeled = mutableSetOf<SnapGuides.Axis>()
            guides.forEach { gd ->
                val sw = 1.5.dp.toPx()
                if (gd.axis == SnapGuides.Axis.VERTICAL) {
                    val x = geom.origin.x + gd.pos * geom.scale
                    drawLine(c.guide, Offset(x, sheetRect.top - 8.dp.toPx()), Offset(x, sheetRect.bottom + 8.dp.toPx()), sw)
                } else {
                    val y = geom.origin.y + gd.pos * geom.scale
                    drawLine(c.guide, Offset(sheetRect.left - 8.dp.toPx(), y), Offset(sheetRect.right + 8.dp.toPx(), y), sw)
                }
                if (labeled.add(gd.axis)) {
                    val t = measurer.measure(gd.kind.label, TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = c.guide))
                    val pw = t.size.width + 12.dp.toPx(); val ph = t.size.height + 4.dp.toPx()
                    val at = if (gd.axis == SnapGuides.Axis.VERTICAL) {
                        Offset(geom.origin.x + gd.pos * geom.scale - pw / 2f, sheetRect.top - ph - 10.dp.toPx())
                    } else {
                        Offset(sheetRect.left + 4.dp.toPx(), geom.origin.y + gd.pos * geom.scale - ph - 3.dp.toPx())
                    }
                    val pill = androidx.compose.ui.geometry.CornerRadius(ph / 2f)
                    drawRoundRect(Color.White, at, Size(pw, ph), pill)
                    drawRoundRect(c.guide, at, Size(pw, ph), pill, style = Stroke(1.dp.toPx()))
                    drawText(t, topLeft = at + Offset(6.dp.toPx(), 2.dp.toPx()))
                }
            }
        }
        angleLabel?.let { label ->
            Text(
                label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp)
                    .clip(RoundedCornerShape(10.dp)).background(Color(0xCC1B1C1E)).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

/** Esquinas del recorte en la hoja (0 arriba-izq, 1 arriba-der, 2 abajo-der, 3 abajo-izq). */
private fun cropCorners(full: CanvasItem, crop: Crop): List<Pt> = listOf(
    crop.left to crop.top, crop.right to crop.top, crop.right to crop.bottom, crop.left to crop.bottom,
).map { (x, y) -> CanvasLayout.toWorld(full, (x - 0.5f) * full.width, (y - 0.5f) * full.height) }

private fun DrawScope.drawItem(item: CanvasItem, bmp: ImageBitmap?, geom: Geometry, alpha: Float = 1f) {
    val center = geom.toPx(Pt(item.cx, item.cy))
    val w = item.width * geom.scale; val h = item.height * geom.scale
    translate(center.x, center.y) {
        rotate(item.angle, pivot = Offset.Zero) {
            if (bmp == null) {
                drawRect(Color(0xFFDEDED9), Offset(-w / 2f, -h / 2f), Size(w, h))
                return@rotate
            }
            val cr = item.crop
            val src = IntOffset((cr.left * bmp.width).roundToInt(), (cr.top * bmp.height).roundToInt())
            val srcSize = IntSize(
                (cr.width * bmp.width).roundToInt().coerceIn(1, bmp.width - src.x),
                (cr.height * bmp.height).roundToInt().coerceIn(1, bmp.height - src.y),
            )
            drawImage(
                bmp, srcOffset = src, srcSize = srcSize,
                dstOffset = IntOffset((-w / 2f).roundToInt(), (-h / 2f).roundToInt()),
                dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
                alpha = alpha,
            )
        }
    }
}

private fun DrawScope.quad(points: List<Offset>) = Path().apply {
    moveTo(points[0].x, points[0].y); points.drop(1).forEach { lineTo(it.x, it.y) }; close()
}

private fun DrawScope.drawHandle(at: Offset, accent: Color, radius: Float) {
    drawCircle(Color.White, radius, at)
    drawCircle(accent, radius, at, style = Stroke(2.dp.toPx()))
}

private fun DrawScope.drawSelection(item: CanvasItem, geom: Geometry, accent: Color, rotateGap: Float) {
    val corners = Corner.entries.map { geom.toPx(CanvasLayout.corner(item, it)) }
    drawPath(quad(corners), accent, style = Stroke(2.dp.toPx()))
    val top = geom.toPx(CanvasLayout.edge(item, Edge.TOP))
    val rot = geom.toPx(CanvasLayout.rotateHandle(item, rotateGap / geom.scale))
    drawLine(accent, top, rot, 2.dp.toPx())
    drawCircle(accent, 10.dp.toPx(), rot)
    drawCircle(Color.White, 4.dp.toPx(), rot)
    Edge.entries.forEach { e -> drawCircle(accent, 4.dp.toPx(), geom.toPx(CanvasLayout.edge(item, e))) }
    corners.forEach { drawHandle(it, accent, 7.dp.toPx()) }
}

private fun DrawScope.drawCropOverlay(item: CanvasItem, crop: Crop, bmp: ImageBitmap?, geom: Geometry, accent: Color) {
    val full = CanvasLayout.applyCrop(item, Crop.FULL)
    drawItem(full, bmp, geom)
    val outer = Corner.entries.map { geom.toPx(CanvasLayout.corner(full, it)) }
    val inner = cropCorners(full, crop).map(geom::toPx)
    val dim = Path().apply {
        fillType = PathFillType.EvenOdd
        addPath(quad(outer)); addPath(quad(inner))
    }
    drawPath(dim, Color.Black.copy(alpha = 0.55f))
    drawPath(quad(inner), accent, style = Stroke(2.dp.toPx()))
    inner.forEach { drawHandle(it, accent, 8.dp.toPx()) }
}

@Composable
private fun ToolsBar(ui: CanvasUi, previews: Map<String, ImageBitmap>, actions: CanvasActions) {
    val c = LectorTheme.colors
    val sel = ui.selectedItem
    val size = ui.pageSize
    val centered = sel != null && abs(sel.cx - size.width / 2f) < 0.05f && abs(sel.cy - size.height / 2f) < 0.05f
    Column(Modifier.fillMaxWidth().background(c.surface).navigationBarsPadding().padding(top = 10.dp, bottom = 8.dp)) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                Segmented(Paper.entries.toList(), ui.sheet.paper, { if (it == Paper.FIT) "Ajustar" else it.label }, "paper", actions.paper)
            }
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(c.surface2)
                    .clickable(onClickLabel = "Opciones de la hoja", role = Role.Button, onClick = actions.sheetOptions).testTag("canvas_sheet_options"),
                contentAlignment = Alignment.Center,
            ) { Icon(LectorIcons.Settings, "Hoja: orientación y margen", tint = c.text, modifier = Modifier.size(20.dp)) }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ToolButton(LectorIcons.Rotate90, "Rotar 90°", sel != null, onClick = actions.rotate90)
            ToolButton(LectorIcons.Crop, "Recortar", sel != null, onClick = actions.crop)
            ToolButton(LectorIcons.FillSheet, "Llenar hoja", sel != null, onClick = actions.fill)
            ToolButton(LectorIcons.CenterIt, "Centrar", sel != null, active = centered, onClick = actions.center)
            ToolButton(LectorIcons.Trash, "Quitar", sel != null, onClick = actions.remove)
            ToolButton(LectorIcons.Plus, "Añadir", true, onClick = actions.add)
        }
        PageStrip(ui, previews, actions)
    }
}

@Composable
private fun ToolButton(icon: ImageVector, label: String, enabled: Boolean, active: Boolean = false, onClick: () -> Unit) {
    val c = LectorTheme.colors
    val tint = when { !enabled -> c.textMuted.copy(alpha = 0.45f); active -> c.accent; else -> c.text }
    Column(
        Modifier.width(70.dp).clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp).testTag("canvas_tool_$label"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(if (active) c.accentSoft else c.surface2),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.height(4.dp))
        Text(label, color = tint, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center)
    }
}

@Composable
private fun PageStrip(ui: CanvasUi, previews: Map<String, ImageBitmap>, actions: CanvasActions) {
    val c = LectorTheme.colors
    val grid = rememberLazyGridState()
    val reorder = rememberGridReorder(grid, actions.movePage)
    LazyHorizontalGrid(
        rows = GridCells.Fixed(1),
        state = grid,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().height(84.dp).padding(horizontal = 12.dp).reorderGestures(reorder),
    ) {
        itemsIndexed(ui.pages, key = { _, p -> p.key }) { i, page ->
            val on = i == ui.current
            Box(Modifier.fillMaxHeight().reorderItem(reorder, i)) {
                Column(
                    Modifier.fillMaxHeight().selectable(on, role = Role.Tab) { actions.selectPage(i) }.testTag("canvas_page_${i + 1}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val s = CanvasLayout.pageSize(ui.sheet, page)
                    Box(
                        Modifier.weight(1f).aspectRatio(s.width / s.height).clip(RoundedCornerShape(4.dp))
                            .border(if (on) 2.dp else 1.dp, if (on) c.accent else c.line, RoundedCornerShape(4.dp)),
                    ) { MiniPage(page, s, previews) }
                    Text("${i + 1}", color = if (on) c.accent else c.textMuted, fontSize = 11.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                }
                if (on && ui.pages.size > 1) {
                    Box(
                        Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-4).dp).size(28.dp)
                            .clickable(onClickLabel = "Quitar página", role = Role.Button) { actions.deletePage(i) }
                            .testTag("canvas_delete_page"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(20.dp).clip(CircleShape).background(c.text), contentAlignment = Alignment.Center) {
                            Icon(LectorIcons.Close, "Quitar página ${i + 1}", tint = c.surface, modifier = Modifier.size(12.dp))
                        }
                    }
                }
            }
        }
        item(key = "add") {
            Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.weight(1f).aspectRatio(0.72f).clip(RoundedCornerShape(4.dp)).background(c.surface2)
                        .clickable(onClickLabel = "Añadir página", role = Role.Button, onClick = actions.addPage).testTag("canvas_add_page"),
                    contentAlignment = Alignment.Center,
                ) { Icon(LectorIcons.Plus, "Añadir página", tint = c.textMuted, modifier = Modifier.size(20.dp)) }
                Text("Página", color = c.textMuted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun MiniPage(page: CanvasPage, size: SizeMm, previews: Map<String, ImageBitmap>) {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Color.White)
        val geom = Geometry(this.size.width / size.width, Offset.Zero, size)
        clipRect { page.items.forEach { drawItem(it, previews[it.source], geom) } }
    }
}

@Composable
private fun CropBar(actions: CanvasActions) {
    val c = LectorTheme.colors
    Row(
        Modifier.fillMaxWidth().background(c.surface).navigationBarsPadding().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(onClick = actions.cancelCrop, shape = RoundedCornerShape(14.dp), modifier = Modifier.heightIn(min = 48.dp).testTag("crop_cancel")) {
            Text("Cancelar", color = c.text)
        }
        OutlinedButton(onClick = { actions.setCrop(Crop.FULL) }, shape = RoundedCornerShape(14.dp), modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Sin recorte", color = c.text)
        }
        Button(
            onClick = actions.commitCrop,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.accent),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("crop_apply"),
        ) { Text("Recortar") }
    }
}

@Composable
private fun QualityDialog(selected: CanvasQuality, onSelect: (CanvasQuality) -> Unit, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val c = LectorTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(LectorIcons.ToPdf, null) },
        title = { Text("Calidad de las imágenes") },
        text = {
            Column {
                CanvasQuality.entries.forEach { q ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .selectable(q == selected, role = Role.RadioButton) { onSelect(q) }
                            .padding(vertical = 6.dp).testTag("quality_${q.label}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(q == selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = c.accent))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(q.label, color = c.text, fontWeight = FontWeight.SemiBold)
                            Text(q.detail, color = c.textMuted, fontSize = 13.sp)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm, modifier = Modifier.testTag("quality_confirm")) { Text("Elegir dónde guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun SheetDialog(sheet: Sheet, onLandscape: (Boolean) -> Unit, onMargin: (Float) -> Unit, onDismiss: () -> Unit) {
    val c = LectorTheme.colors
    val fit = sheet.paper == Paper.FIT
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hoja") },
        text = {
            Column {
                if (fit) {
                    Text("En «Ajustar a imagen» la hoja toma la forma de la primera imagen de cada página, sin margen.", color = c.textMuted, fontSize = 13.sp)
                } else {
                    Text("Orientación", color = c.textMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Segmented(listOf(false, true), sheet.landscape, { if (it) "Horizontal" else "Vertical" }, "orientation", onLandscape)
                    Spacer(Modifier.height(16.dp))
                    Text("Margen: ${sheet.marginMm.roundToInt()} mm", color = c.textMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = sheet.marginMm, onValueChange = { onMargin(it.roundToInt().toFloat()) }, valueRange = 0f..30f, steps = 29,
                        colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent),
                        modifier = Modifier.testTag("margin_slider"),
                    )
                    Text("Las guías del margen ayudan a que nada quede pegado al borde al imprimir.", color = c.textMuted, fontSize = 12.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Listo") } },
    )
}
