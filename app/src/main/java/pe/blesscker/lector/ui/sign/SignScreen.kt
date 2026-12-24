package pe.blesscker.lector.ui.sign

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import pe.blesscker.lector.core.annot.Pt
import pe.blesscker.lector.core.annot.PtRect
import pe.blesscker.lector.core.canvas.SnapGuides
import pe.blesscker.lector.core.pdf.pdfbox.SignaturePlacement
import pe.blesscker.lector.core.sign.InkColor
import pe.blesscker.lector.core.sign.SignatureInk
import pe.blesscker.lector.ui.annotate.SaveOption
import pe.blesscker.lector.ui.annotate.SaveResult
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.theme.LectorTheme
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/** Margen de las guías "Margen": 10 mm. */
private const val MARGIN_PT = 28.35f
/** Lo mínimo que puede medir una firma (ancho, en puntos ≈ 1 cm). */
private const val MIN_WIDTH_PT = 28f

/**
 * Pantalla Firmar (mockup Firmar.html). Se abre encima del lector, en la página actual.
 * [onFinished] recibe el resultado al guardar, o null si se salió sin guardar.
 */
@Composable
fun SignScreen(vm: SignViewModel, documentTitle: String, onFinished: (SaveResult?) -> Unit) {
    val ui by vm.ui.collectAsState()
    var showSave by remember { mutableStateOf(false) }
    var confirmOverwrite by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var help by remember { mutableStateOf(false) }
    var pad by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<SavedSignature?>(null) }

    val done: (SaveResult) -> Unit = { r -> if (r is SaveResult.Failed) error = r.message else onFinished(r) }
    val createCopy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        if (dest != null) vm.saveCopy(dest, done)
    }

    fun exit() {
        if (ui.hasChanges) showSave = true else { vm.finish(); onFinished(null) }
    }
    BackHandler(enabled = !ui.saving) { exit() }

    SignContent(
        ui = ui,
        documentTitle = documentTitle,
        actions = object : SignActions {
            override fun onBack() = exit()
            override fun onApply() { if (ui.hasChanges) showSave = true }
            override fun onHelp() { help = true }
            override fun onPage(page: Int) = vm.goToPage(page)
            override fun onViewport(widthPx: Int) = vm.setViewportWidth(widthPx)
            override fun onPlace(signatureId: Long) = vm.place(signatureId)
            override fun onNew() { pad = true }
            override fun onDeleteSignature(sig: SavedSignature) { deleting = sig }
            override fun onSelect(id: Long?) = vm.select(id)
            override fun onMove(id: Long, rect: PtRect) = vm.move(id, rect)
            override fun onRemove(id: Long) = vm.remove(id)
        },
    )

    if (pad) {
        SignaturePad(
            onSave = { bmp -> pad = false; vm.addSignature(bmp) },
            onDismiss = { pad = false },
        )
    }
    if (help) {
        AlertDialog(
            onDismissRequest = { help = false },
            icon = { Icon(LectorIcons.Info, null) },
            title = { Text("Sobre la firma") },
            text = {
                Text(
                    "Es una firma dibujada: una imagen de tu firma dentro del PDF, como cuando firmas en papel.\n\n" +
                        "No es una firma digital con certificado: no prueba quién firmó ni impide que alguien cambie el PDF después.\n\n" +
                        "Tus firmas se guardan solo en este teléfono y nunca se comparten solas.",
                )
            },
            confirmButton = { TextButton(onClick = { help = false }) { Text("Entendido") } },
        )
    }
    deleting?.let { sig ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("¿Borrar esta firma?") },
            text = { Text("Se borra del teléfono. Los PDF que ya firmaste no cambian.") },
            confirmButton = {
                TextButton(onClick = { deleting = null; vm.deleteSignature(sig) }, modifier = Modifier.testTag("confirm_delete_signature")) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } },
        )
    }
    if (showSave) {
        val c = LectorTheme.colors
        AlertDialog(
            onDismissRequest = { showSave = false },
            title = { Text("Guardar firma") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("La firma queda dibujada dentro de la página.", color = c.textMuted, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(4.dp))
                    SaveOption("Guardar copia", "Crea un PDF nuevo; el original queda igual.", primary = true, tag = "save_copy") {
                        showSave = false; createCopy.launch("${documentTitle.ifBlank { "Documento" }} (firmado).pdf")
                    }
                    SaveOption("Guardar", "Reemplaza el archivo original.", primary = false, tag = "save_overwrite") {
                        showSave = false; confirmOverwrite = true
                    }
                    SaveOption("Descartar", "Sale sin firmar.", primary = false, tag = "save_discard") {
                        showSave = false; vm.finish(); onFinished(null)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSave = false }) { Text("Seguir") } },
        )
    }
    if (confirmOverwrite) {
        AlertDialog(
            onDismissRequest = { confirmOverwrite = false },
            icon = { Icon(LectorIcons.Alert, null) },
            title = { Text("¿Reemplazar el original?") },
            text = { Text("La firma se dibujará dentro de «$documentTitle» y se reemplazará el archivo. Esto no se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = { confirmOverwrite = false; vm.overwrite(done) }, modifier = Modifier.testTag("confirm_overwrite")) { Text("Reemplazar") }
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

interface SignActions {
    fun onBack()
    fun onApply()
    fun onHelp()
    fun onPage(page: Int)
    fun onViewport(widthPx: Int)
    fun onPlace(signatureId: Long)
    fun onNew()
    fun onDeleteSignature(sig: SavedSignature)
    fun onSelect(id: Long?)
    fun onMove(id: Long, rect: PtRect)
    fun onRemove(id: Long)
}

@Composable
fun SignContent(ui: SignUi, documentTitle: String, actions: SignActions) {
    val c = LectorTheme.colors
    Column(Modifier.fillMaxSize().background(c.surface2).testTag("sign_screen")) {
        SignTopBar(ui, documentTitle, actions)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                ui.error != null -> Text(
                    ui.error, color = c.text, style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                )
                ui.page == null -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = c.accent)
                else -> {
                    SignPage(ui, actions)
                    if (ui.loading) CircularProgressIndicator(Modifier.align(Alignment.Center), color = c.accent)
                }
            }
            if (ui.saving) {
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)).clickable(enabled = true, onClick = {}),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(Modifier.clip(RoundedCornerShape(16.dp)).background(c.surface).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = c.accent)
                        Spacer(Modifier.height(12.dp))
                        Text("Guardando…", color = c.text)
                    }
                }
            }
        }
        if (ui.error == null) SignaturesSheet(ui, actions)
    }
}

@Composable
private fun SignTopBar(ui: SignUi, documentTitle: String, actions: SignActions) {
    val c = LectorTheme.colors
    Column(Modifier.fillMaxWidth().background(c.surface)) {
        Row(Modifier.statusBarsPadding().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = actions::onBack, enabled = !ui.saving) { Icon(LectorIcons.Back, "Volver", tint = c.text) }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text("Firmar", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1)
                if (ui.pageCount > 0) {
                    Text("$documentTitle, página ${ui.pageIndex + 1}", style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 1)
                }
            }
            IconButton(onClick = actions::onHelp, modifier = Modifier.testTag("sign_help")) {
                Icon(LectorIcons.Info, "Sobre la firma", tint = c.text, modifier = Modifier.size(20.dp))
            }
            val enabled = ui.hasChanges && !ui.saving
            Box(
                Modifier
                    .padding(start = 4.dp, end = 8.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (enabled) c.accent else c.accent.copy(alpha = 0.35f))
                    .clickable(enabled = enabled, role = Role.Button, onClick = actions::onApply)
                    .testTag("sign_apply")
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Aplicar", color = c.bg, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp))
            }
        }
        HorizontalDivider(color = c.line, thickness = 1.dp)
    }
}

private sealed interface Drag {
    data class Move(val id: Long, val grab: Pt, val start: PtRect) : Drag
    data class Resize(val id: Long, val anchor: Pt, val aspect: Float) : Drag
    data object Pan : Drag
}

@Composable
private fun SignPage(ui: SignUi, actions: SignActions) {
    val page = ui.page ?: return
    val g = page.geometry
    val c = LectorTheme.colors
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val images: Map<Long, ImageBitmap> = remember(ui.signatures) { ui.signatures.associate { it.id to it.bitmap.asImageBitmap() } }
    val pageImage = remember(page.bitmap) { page.bitmap?.asImageBitmap() }

    BoxWithConstraints(Modifier.fillMaxSize().testTag("sign_page")) {
        val cw = constraints.maxWidth.toFloat()
        val ch = constraints.maxHeight.toFloat()
        LaunchedEffect(constraints.maxWidth) { actions.onViewport(constraints.maxWidth) }
        val margin = with(density) { 16.dp.toPx() }
        val fit = min((cw - margin * 2) / g.displayWidth, (ch - margin * 2) / g.displayHeight).coerceAtLeast(0.01f)
        val pw = g.displayWidth * fit
        val ph = g.displayHeight * fit
        val origin = Offset((cw - pw) / 2f, (ch - ph) / 2f)

        var zoom by remember(page.index) { mutableFloatStateOf(1f) }
        var pan by remember(page.index) { mutableStateOf(Offset.Zero) }
        // Mientras se arrastra: el rectángulo en vivo y las guías activas.
        var live by remember(page.index) { mutableStateOf<Pair<Long, PtRect>?>(null) }
        var active by remember(page.index) { mutableStateOf<List<SnapGuides.Guide>>(emptyList()) }

        fun clampPan(p: Offset, z: Float): Offset {
            fun axis(v: Float, size: Float, container: Float, o: Float): Float {
                val scaled = size * z
                return if (scaled <= container) (container - scaled) / 2f - o else v.coerceIn(container - scaled - o, -o)
            }
            return Offset(axis(p.x, pw, cw, origin.x), axis(p.y, ph, ch, origin.y))
        }

        val scale = fit * zoom
        fun toPt(o: Offset) = Pt((o.x - origin.x - pan.x) / (fit * zoom), (o.y - origin.y - pan.y) / (fit * zoom))
        fun toPx(x: Float, y: Float) = Offset(origin.x + pan.x + x * scale, origin.y + pan.y + y * scale)

        val state = rememberUpdatedState(ui)
        val act = rememberUpdatedState(actions)

        val gestures = Modifier.pointerInput(page.index, fit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val u = state.value
                val sc = fit * zoom
                val start = toPt(down.position)
                val handleR = 24.dp.toPx() / sc
                val thr = 8.dp.toPx() / sc
                val onPage = u.pagePlacements
                val sel = u.selectedPlacement?.takeIf { it.page == page.index }
                val corner = sel?.let { s -> corners(s.rect).withIndex().firstOrNull { hypot(it.value.x - start.x, it.value.y - start.y) <= handleR } }
                val hit = (listOfNotNull(sel) + onPage.reversed()).firstOrNull { it.rect.contains(start.x, start.y, 4.dp.toPx() / sc) }
                val drag: Drag = when {
                    sel != null && corner != null -> {
                        val opp = corners(sel.rect)[(corner.index + 2) % 4]
                        Drag.Resize(sel.id, opp, sel.rect.width / sel.rect.height.coerceAtLeast(0.01f))
                    }
                    hit != null -> Drag.Move(hit.id, Pt(start.x - hit.rect.left, start.y - hit.rect.top), hit.rect)
                    else -> Drag.Pan
                }
                if (drag !is Drag.Pan) {
                    val id = if (drag is Drag.Move) drag.id else (drag as Drag.Resize).id
                    if (u.selected != id) act.value.onSelect(id)
                }
                val guides = buildGuides(u, page, g.displayWidth, g.displayHeight, exclude = (drag as? Drag.Move)?.id ?: (drag as? Drag.Resize)?.id)
                var moved = false
                var transforming = false
                var lastKey: Set<Pair<SnapGuides.Axis, Float>> = emptySet()
                var result: PtRect? = null
                while (true) {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty()) break
                    if (pressed.size >= 2) {
                        transforming = true
                        val z = event.calculateZoom()
                        val cen = event.calculateCentroid(useCurrent = true)
                        val newZoom = (zoom * z).coerceIn(1f, 4f)
                        val local = (cen - origin - pan) / zoom
                        pan = clampPan(cen - origin - local * newZoom + event.calculatePan(), newZoom)
                        zoom = newZoom
                        event.changes.forEach { it.consume() }
                        continue
                    }
                    if (transforming) { event.changes.forEach { it.consume() }; continue }
                    val ch0 = pressed.first()
                    if (!moved && (ch0.position - down.position).getDistance() > touchSlop) moved = true
                    if (!moved) continue
                    val p = toPt(ch0.position)
                    val w = g.displayWidth; val h = g.displayHeight
                    when (drag) {
                        is Drag.Move -> {
                            val rw = drag.start.width; val rh = drag.start.height
                            val l = (p.x - drag.grab.x).coerceIn(-rw * 0.5f, w - rw * 0.5f)
                            val t = (p.y - drag.grab.y).coerceIn(-rh * 0.5f, h - rh * 0.5f)
                            val r = SnapGuides.snapMove(PtRect(l, t, l + rw, t + rh), guides, thr)
                            result = r.rect; live = drag.id to r.rect; active = r.active
                            if (r.key.isNotEmpty() && r.key != lastKey) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            lastKey = r.key
                        }
                        is Drag.Resize -> {
                            val fx = p.x.coerceIn(0f, w); val fy = p.y.coerceIn(0f, h)
                            val r = SnapGuides.snapResize(drag.anchor, Pt(fx, fy), drag.aspect, guides, thr, MIN_WIDTH_PT)
                            if (r.rect.width <= w * 1.2f && r.rect.height <= h) {
                                result = r.rect; live = drag.id to r.rect; active = r.active
                                if (r.key.isNotEmpty() && r.key != lastKey) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                lastKey = r.key
                            }
                        }
                        Drag.Pan -> if (zoom > 1f) pan = clampPan(pan + ch0.positionChange(), zoom)
                    }
                    ch0.consume()
                }
                val id = (drag as? Drag.Move)?.id ?: (drag as? Drag.Resize)?.id
                val finalRect = result
                if (id != null && finalRect != null && !transforming) act.value.onMove(id, finalRect)
                if (!moved && !transforming && drag is Drag.Pan) act.value.onSelect(null)
                live = null; active = emptyList()
            }
        }

        Canvas(Modifier.fillMaxSize().then(gestures)) {
            val topLeft = toPx(0f, 0f)
            val size = Size(g.displayWidth * scale, g.displayHeight * scale)
            drawRect(Color.White, topLeft, size)
            pageImage?.let {
                drawImage(
                    it, srcOffset = IntOffset.Zero, srcSize = IntSize(it.width, it.height),
                    dstOffset = IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()),
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                    filterQuality = FilterQuality.Medium,
                )
            }
            // Guías activas (naranja).
            val gw = 1.5.dp.toPx()
            for (gd in active) {
                when (gd.axis) {
                    SnapGuides.Axis.VERTICAL -> drawLine(c.guide, toPx(gd.pos, 0f), toPx(gd.pos, g.displayHeight), gw)
                    SnapGuides.Axis.HORIZONTAL -> {
                        val from = if (gd.kind == SnapGuides.Kind.LINE) gd.from else 0f
                        val to = if (gd.kind == SnapGuides.Kind.LINE) gd.to else g.displayWidth
                        drawLine(c.guide, toPx(from, gd.pos), toPx(to, gd.pos), gw)
                    }
                }
            }
            for (p in ui.pagePlacements) {
                val img = images[p.signatureId] ?: continue
                val r = live?.takeIf { it.first == p.id }?.second ?: p.rect
                val tl = toPx(r.left, r.top)
                drawImage(
                    img, srcOffset = IntOffset.Zero, srcSize = IntSize(img.width, img.height),
                    dstOffset = IntOffset(tl.x.roundToInt(), tl.y.roundToInt()),
                    dstSize = IntSize((r.width * scale).roundToInt().coerceAtLeast(1), (r.height * scale).roundToInt().coerceAtLeast(1)),
                    filterQuality = FilterQuality.Medium,
                )
                if (p.id == ui.selected) {
                    drawRect(c.accent, tl, Size(r.width * scale, r.height * scale), style = Stroke(1.5.dp.toPx()))
                    val hr = 5.dp.toPx()
                    for (k in corners(r)) {
                        val o = toPx(k.x, k.y)
                        drawCircle(c.surface, hr, o)
                        drawCircle(c.accent, hr, o, style = Stroke(2.dp.toPx()))
                    }
                }
            }
        }

        // Etiqueta de la guía principal ("Sobre la línea", "Centro", "Margen"...).
        val main = active.firstOrNull { it.kind != SnapGuides.Kind.EDGE && it.kind != SnapGuides.Kind.OBJECT } ?: active.firstOrNull()
        val liveRect = live?.second
        if (main != null && liveRect != null) {
            var labelSize by remember { mutableStateOf(IntSize.Zero) }
            val gap = with(density) { 6.dp.toPx() }
            val pos = when (main.axis) {
                SnapGuides.Axis.HORIZONTAL -> {
                    val right = toPx(liveRect.right, main.pos)
                    val x = if (right.x + gap + labelSize.width < cw) right.x + gap else toPx(liveRect.left, 0f).x - gap - labelSize.width
                    Offset(x, right.y - labelSize.height / 2f)
                }
                SnapGuides.Axis.VERTICAL -> {
                    val b = toPx(main.pos, liveRect.bottom)
                    Offset(b.x - labelSize.width / 2f, b.y + gap)
                }
            }
            Text(
                main.label,
                color = c.guide,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                modifier = Modifier
                    .offset { IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) }
                    .onSizeChanged { labelSize = it }
                    .clip(RoundedCornerShape(4.dp))
                    .background(c.bg)
                    .border(1.dp, c.guide, RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                    .testTag("guide_label"),
            )
        }
    }
}

private fun corners(r: PtRect) = listOf(Pt(r.left, r.top), Pt(r.right, r.top), Pt(r.right, r.bottom), Pt(r.left, r.bottom))

private fun buildGuides(u: SignUi, page: SignPageState, w: Float, h: Float, exclude: Long?): List<SnapGuides.Guide> =
    SnapGuides.sheet(w, h, MARGIN_PT) +
        page.lines.map { SnapGuides.Guide(SnapGuides.Axis.HORIZONTAL, it.y, SnapGuides.Kind.LINE, it.left, it.right) } +
        SnapGuides.objects(u.pagePlacements.filter { it.id != exclude }.map(SignaturePlacement::rect))

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SignaturesSheet(ui: SignUi, actions: SignActions) {
    val c = LectorTheme.colors
    val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.line, shape)
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Tus firmas", color = c.text, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold))
                Text("Guardadas solo en este teléfono", color = c.textMuted, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp))
            }
            if (ui.pageCount > 1) {
                IconButton(onClick = { actions.onPage(ui.pageIndex - 1) }, enabled = ui.pageIndex > 0, modifier = Modifier.testTag("sign_prev")) {
                    Icon(LectorIcons.ChevronLeft, "Página anterior", tint = if (ui.pageIndex > 0) c.text else c.textMuted.copy(alpha = 0.4f))
                }
                Text("${ui.pageIndex + 1}/${ui.pageCount}", color = c.textMuted, style = MaterialTheme.typography.labelMedium)
                IconButton(onClick = { actions.onPage(ui.pageIndex + 1) }, enabled = ui.pageIndex < ui.pageCount - 1, modifier = Modifier.testTag("sign_next")) {
                    Icon(LectorIcons.ChevronRight, "Página siguiente", tint = if (ui.pageIndex < ui.pageCount - 1) c.text else c.textMuted.copy(alpha = 0.4f))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val selectedSig = ui.selectedPlacement?.signatureId
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(end = 8.dp)) {
            items(ui.signatures, key = { it.id }) { sig ->
                val sel = sig.id == selectedSig
                Box(
                    Modifier
                        .height(76.dp)
                        .width(132.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White)
                        .border(if (sel) 2.dp else 1.dp, if (sel) c.accent else c.line, RoundedCornerShape(14.dp))
                        .combinedClickable(
                            role = Role.Button,
                            onClickLabel = "Poner en la página",
                            onLongClickLabel = "Borrar firma",
                            onLongClick = { actions.onDeleteSignature(sig) },
                            onClick = { actions.onPlace(sig.id) },
                        )
                        .semantics { selected = sel; contentDescription = "Firma guardada" }
                        .testTag("signature_${sig.id}")
                        .padding(8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(sig.bitmap.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                }
            }
            item(key = "new") {
                val dash = c.textMuted
                Column(
                    Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .drawBehind {
                            drawRoundRect(
                                dash, cornerRadius = CornerRadius(14.dp.toPx()),
                                style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
                            )
                        }
                        .clickable(role = Role.Button, onClick = actions::onNew)
                        .testTag("signature_new"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    Icon(LectorIcons.Plus, null, tint = c.textMuted, modifier = Modifier.size(22.dp))
                    Text("Nueva", color = c.textMuted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        val selected = ui.selectedPlacement
        Row(Modifier.heightIn(min = 44.dp).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    ui.signatures.isEmpty() -> "Toca «Nueva» y dibuja tu firma con el dedo."
                    selected != null -> "Arrastra la firma o sus esquinas. Se pega a la línea de firma y a los márgenes."
                    ui.hasChanges -> "Toca una firma de la página para moverla, o «Aplicar» para guardar."
                    else -> "Toca una firma para ponerla en la página."
                },
                color = c.textMuted,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            if (selected != null) {
                TextButton(onClick = { actions.onRemove(selected.id) }, modifier = Modifier.testTag("sign_remove")) {
                    Icon(LectorIcons.Trash, null, modifier = Modifier.size(18.dp), tint = c.text)
                    Spacer(Modifier.width(6.dp))
                    Text("Quitar", color = c.text)
                }
            }
        }
    }
}

/** Panel para dibujar una firma nueva con el dedo. Siempre blanco: la tinta es oscura. */
@Composable
private fun SignaturePad(onSave: (Bitmap) -> Unit, onDismiss: () -> Unit) {
    val c = LectorTheme.colors
    val density = LocalDensity.current
    val strokes = remember { mutableStateListOf<List<Pt>>() }
    var current by remember { mutableStateOf<List<Pt>>(emptyList()) }
    var ink by remember { mutableStateOf(InkColor.BLUE) }
    val strokePx = with(density) { 3.dp.toPx() }
    val minInk = with(density) { 16.dp.toPx() }
    val canSave = SignatureInk.hasInk(strokes, minInk)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(c.surface)
                .padding(16.dp)
                .testTag("signature_pad"),
        ) {
            Text("Nueva firma", color = c.text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Text("Firma con el dedo. Se guarda solo en este teléfono.", color = c.textMuted, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White)
                    .border(1.dp, c.line, RoundedCornerShape(14.dp)),
            ) {
                Text(
                    "Firma aquí", color = Color(0xFF9A9EA4), style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 34.dp),
                )
                val inkColor = Color(ink.argb)
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .testTag("signature_canvas")
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                val pts = arrayListOf(Pt(down.position.x, down.position.y))
                                current = pts.toList()
                                while (true) {
                                    val e = awaitPointerEvent()
                                    val ch = e.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!ch.pressed) break
                                    val last = pts.last()
                                    if (hypot(ch.position.x - last.x, ch.position.y - last.y) > 1.5f) {
                                        pts += Pt(ch.position.x, ch.position.y)
                                        current = pts.toList()
                                    }
                                    ch.consume()
                                }
                                strokes += pts.toList()
                                current = emptyList()
                            }
                        },
                ) {
                    // Línea de base, como en papel.
                    val y = size.height - 28.dp.toPx()
                    drawLine(Color(0xFFDEDED9), Offset(16.dp.toPx(), y), Offset(size.width - 16.dp.toPx(), y), 1.dp.toPx())
                    val style = Stroke(strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    (strokes + listOf(current)).forEach { s ->
                        if (s.isEmpty()) return@forEach
                        drawPath(smooth(s), inkColor, style = style)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                InkColor.entries.forEach { color ->
                    val sel = color == ink
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.RadioButton, onClick = { ink = color })
                            .semantics { selected = sel; contentDescription = "Tinta ${color.label.lowercase()}" }
                            .testTag("ink_${color.name}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(if (sel) 34.dp else 26.dp)
                                .then(if (sel) Modifier.border(2.dp, c.accent, CircleShape).padding(5.dp) else Modifier)
                                .clip(CircleShape)
                                .background(Color(color.argb)),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { strokes.clear() }, enabled = strokes.isNotEmpty(), modifier = Modifier.testTag("pad_clear")) { Text("Borrar") }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Box(
                    Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(14.dp)).background(c.surface2)
                        .clickable(role = Role.Button, onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) { Text("Cancelar", color = c.text, style = MaterialTheme.typography.labelLarge) }
                Box(
                    Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (canSave) c.accent else c.accent.copy(alpha = 0.35f))
                        .clickable(enabled = canSave, role = Role.Button) {
                            SignatureInk.render(strokes.toList(), strokePx, ink.argb)?.let(onSave)
                        }
                        .testTag("pad_save"),
                    contentAlignment = Alignment.Center,
                ) { Text("Guardar", color = c.bg, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)) }
            }
        }
    }
}

/** El mismo suavizado que el PNG final ([SignatureInk.path]), para que se vea igual. */
private fun smooth(points: List<Pt>): Path = Path().apply {
    moveTo(points[0].x, points[0].y)
    if (points.size == 1) { lineTo(points[0].x + 0.1f, points[0].y); return@apply }
    for (i in 1 until points.size - 1) {
        val a = points[i]; val b = points[i + 1]
        quadraticTo(a.x, a.y, (a.x + b.x) / 2f, (a.y + b.y) / 2f)
    }
    lineTo(points.last().x, points.last().y)
}
