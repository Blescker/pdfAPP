package pe.blesscker.lector.ui.scan

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import pe.blesscker.lector.appContainer
import pe.blesscker.lector.core.scan.EdgeDetector
import pe.blesscker.lector.core.scan.Gray
import pe.blesscker.lector.core.scan.P
import pe.blesscker.lector.core.scan.Quad
import pe.blesscker.lector.core.scan.ScanFilter
import pe.blesscker.lector.core.scan.ScanGeometry
import pe.blesscker.lector.ui.icons.LectorIcons
import java.util.concurrent.Executors
import kotlin.math.max

private val Dark = Color(0xFF0E0F10)
private val Panel = Color(0xFF1C1D20)
private val Accent = Color(0xFF5CCFC2)
private val Soft = Color(0xFFA3A7AD)
private val OnAccent = Color(0xFF0E0F10)

/**
 * Escáner: vista previa con la hoja marcada, captura sola cuando la hoja queda quieta,
 * filtros, ajuste de esquinas y, al terminar, pasa las páginas al lienzo.
 */
@Composable
fun ScanScreen(onBack: () -> Unit, onDone: (List<Uri>) -> Unit) {
    val context = LocalContext.current
    val c = context.appContainer
    val vm: ScanViewModel = viewModel { ScanViewModel(c.scanProcessor) }
    val ui by vm.ui.collectAsState()
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var asked by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; asked = true }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }

    var reviewing by rememberSaveable { mutableStateOf<Long?>(null) }
    var confirmExit by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(ui.message) { ui.message?.let { snackbar.showSnackbar(it); vm.messageShown() } }

    val exit = { if (ui.pages.isEmpty()) onBack() else confirmExit = true }
    BackHandler { if (reviewing != null) reviewing = null else exit() }

    Box(Modifier.fillMaxSize().background(Dark)) {
        val page = ui.pages.firstOrNull { it.id == reviewing }
        when {
            page != null -> ReviewPage(
                page = page,
                index = ui.pages.indexOf(page),
                count = ui.pages.size,
                thumb = vm.thumbs[page.id],
                onQuad = { vm.setQuad(page.id, it) },
                onGo = { i -> reviewing = ui.pages[i].id },
                onDelete = {
                    val i = ui.pages.indexOf(page)
                    vm.delete(page.id)
                    val rest = ui.pages.filter { it.id != page.id }
                    reviewing = rest.getOrNull(i.coerceAtMost(rest.lastIndex))?.id
                },
                onClose = { reviewing = null },
            )
            granted -> CameraPane(ui, vm, onClose = exit, onReview = { ui.pages.lastOrNull()?.let { reviewing = it.id } }, onDone = { vm.finish(onDone) })
            else -> NoPermission(asked, onClose = onBack, onAsk = { permission.launch(Manifest.permission.CAMERA) }, onSettings = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            })
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 180.dp))
    }

    // Al volver de Ajustes con el permiso dado.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    if (confirmExit) AlertDialog(
        onDismissRequest = { confirmExit = false },
        title = { Text("¿Descartar el escaneo?") },
        text = { Text("Se perderán ${ui.pages.size} página(s) escaneadas.") },
        confirmButton = { TextButton({ confirmExit = false; onBack() }) { Text("Descartar") } },
        dismissButton = { TextButton({ confirmExit = false }) { Text("Seguir") } },
    )
}

@Composable
private fun CameraPane(ui: ScanUi, vm: ScanViewModel, onClose: () -> Unit, onReview: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = LocalView.current
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FIT_CENTER } }
    val capture = remember { mutableStateOf<ImageCapture?>(null) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val main = remember { ContextCompat.getMainExecutor(context) }

    val shoot by rememberUpdatedState {
        val ic = capture.value
        if (ic != null && vm.beginCapture()) {
            view.performHapticFeedback(
                if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY,
            )
            ic.takePicture(main, object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bmp = runCatching { upright(image) }.getOrNull()
                    image.close()
                    if (bmp != null) vm.onPhoto(bmp) else vm.captureFailed()
                }
                override fun onError(exception: ImageCaptureException) = vm.captureFailed()
            })
        }
    }

    LaunchedEffect(ui.flash) {
        capture.value?.flashMode = ui.flash.toCameraX()
    }

    DisposableEffect(owner) {
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        future.addListener({
            val p = runCatching { future.get() }.getOrNull() ?: return@addListener
            provider = p
            val ratio = ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()
            val preview = Preview.Builder().setResolutionSelector(ratio).build().also { it.surfaceProvider = previewView.surfaceProvider }
            val ic = ImageCapture.Builder()
                .setResolutionSelector(ratio)
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setFlashMode(vm.ui.value.flash.toCameraX())
                .build()
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(ratio)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(analysisExecutor) { proxy ->
                try {
                    val deg = proxy.imageInfo.rotationDegrees
                    val gray = yPlane(proxy, ANALYSIS_SIDE)
                    val q = runCatching { EdgeDetector.detect(gray) }.getOrNull()?.let { ScanGeometry.rotateUpright(it, deg) }
                    val (w, h) = if (deg % 180 == 0) proxy.width to proxy.height else proxy.height to proxy.width
                    if (vm.onFrame(q, w, h, System.currentTimeMillis())) main.execute { shoot() }
                } finally {
                    proxy.close()
                }
            }
            runCatching {
                p.unbindAll()
                p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, ic, analysis)
                capture.value = ic
            }.onFailure { vm.captureFailed() }
        }, main)
        onDispose {
            provider?.unbindAll()
            capture.value = null
        }
    }
    DisposableEffect(Unit) { onDispose { analysisExecutor.shutdown() } }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(LectorIcons.Close, "Cerrar", "scan_close", onClose)
            Text("Escanear", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 4.dp))
            Pill("Auto: ${if (ui.auto) "sí" else "no"}", "scan_auto", active = ui.auto) { vm.setAuto(!ui.auto) }
            Spacer(Modifier.width(8.dp))
            Pill("Flash: ${ui.flash.label}", "scan_flash", active = ui.flash != FlashMode.OFF) {
                vm.setFlash(FlashMode.entries[(ui.flash.ordinal + 1) % FlashMode.entries.size])
            }
            Spacer(Modifier.width(8.dp))
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            AndroidView({ previewView }, Modifier.fillMaxSize())
            // El cuadro de la vista previa centrado (FIT_CENTER) con la proporción de la imagen.
            val aspect = ui.frameWidth.toFloat() / ui.frameHeight
            val boxW = minOf(maxWidth.value, maxHeight.value * aspect)
            val boxH = boxW / aspect
            Canvas(Modifier.size(boxW.dp, boxH.dp)) {
                val q = ui.live ?: return@Canvas
                val path = quadPath(q, size.width, size.height)
                drawPath(path, Accent.copy(alpha = 0.12f))
                drawPath(path, Accent, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                q.points.forEach { drawCircle(Accent, 6.dp.toPx(), Offset(it.x * size.width, it.y * size.height)) }
            }
            val hint = when {
                ui.capturing -> "Capturando…"
                ui.live != null && ui.auto -> "Documento detectado · se captura solo"
                ui.live != null -> "Documento detectado"
                else -> "Apunta a una hoja con buena luz"
            }
            Text(
                hint, color = Color.White, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
                    .clip(RoundedCornerShape(16.dp)).background(Color(0xCC1C1D20)).padding(horizontal = 14.dp, vertical = 8.dp)
                    .testTag("scan_hint"),
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.Center) {
            ScanFilter.entries.forEach { f ->
                Chip(f.label, "scan_filter_${f.label}", f == ui.filter) { vm.setFilter(f) }
                Spacer(Modifier.width(8.dp))
            }
        }
        Row(Modifier.fillMaxWidth().height(120.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Stack(ui, ui.pages.lastOrNull()?.let { vm.thumbs[it.id] }, onReview) }
            Shutter(ui.hold, ui.capturing) { shoot() }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                val ready = ui.pages.isNotEmpty()
                Text(
                    "Listo", color = if (ready) OnAccent else Soft, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(if (ready) Accent else Panel)
                        .clickable(enabled = ready, onClick = onDone).padding(horizontal = 18.dp, vertical = 12.dp).testTag("scan_done"),
                )
            }
        }
    }
}

@Composable
private fun Stack(ui: ScanUi, thumb: ImageBitmap?, onReview: () -> Unit) {
    if (ui.pages.isEmpty()) return Spacer(Modifier.size(56.dp))
    Box(Modifier.size(64.dp).clickable(onClick = onReview).semantics { contentDescription = "Revisar páginas" }.testTag("scan_stack")) {
        Box(Modifier.size(48.dp, 58.dp).offset(6.dp, 4.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF3A3D42)))
        Box(Modifier.size(48.dp, 58.dp).clip(RoundedCornerShape(6.dp)).background(Color.White).border(1.dp, Color(0xFF2E3034), RoundedCornerShape(6.dp))) {
            thumb?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Text(
            "${ui.pages.size}", color = OnAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(Accent).padding(top = 2.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun Shutter(hold: Float, capturing: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(84.dp).clip(CircleShape).clickable(enabled = !capturing, onClick = onClick)
            .semantics { contentDescription = "Tomar foto" }.testTag("scan_shutter"),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Color.White.copy(alpha = 0.35f), size.minDimension / 2 - 2.dp.toPx(), style = Stroke(4.dp.toPx()))
            if (hold > 0f) drawArc(Accent, -90f, 360f * hold, false, topLeft = Offset(2.dp.toPx(), 2.dp.toPx()),
                size = androidx.compose.ui.geometry.Size(size.width - 4.dp.toPx(), size.height - 4.dp.toPx()), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
        }
        Box(Modifier.size(68.dp).clip(CircleShape).background(if (capturing) Soft else Color.White))
    }
}

/** Una página: la foto con sus 4 esquinas para ajustar a mano, y el resultado. */
@Composable
private fun ReviewPage(
    page: ScanPage, index: Int, count: Int, thumb: ImageBitmap?,
    onQuad: (Quad) -> Unit, onGo: (Int) -> Unit, onDelete: () -> Unit, onClose: () -> Unit,
) {
    val context = LocalContext.current
    val photo by produceState<ImageBitmap?>(null, page.original) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            context.appContainer.scanProcessor.decode(page.original, 1400)?.asImageBitmap()
        }
    }
    var quad by remember(page.id, page.quad) { mutableStateOf(page.quad) }
    var showResult by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(LectorIcons.Back, "Volver a la cámara", "review_back", onClose)
            Text("Página ${index + 1} de $count", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 4.dp))
            Pill(if (showResult) "Ver esquinas" else "Ver resultado", "review_toggle", active = showResult) { showResult = !showResult }
            Spacer(Modifier.width(4.dp))
            RoundIcon(LectorIcons.Trash, "Borrar página", "review_delete", onDelete)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
            if (showResult) {
                if (thumb != null) Image(thumb, "Página escaneada", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                else Text("Procesando…", color = Soft)
                return@BoxWithConstraints
            }
            val img = photo ?: return@BoxWithConstraints Text("Cargando…", color = Soft)
            val aspect = img.width.toFloat() / img.height
            val boxW = minOf(maxWidth.value, maxHeight.value * aspect)
            val boxH = boxW / aspect
            val latest by rememberUpdatedState(quad)
            Box(Modifier.size(boxW.dp, boxH.dp)) {
                Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                Canvas(
                    Modifier.fillMaxSize().testTag("review_corners").pointerInput(page.id) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val w = size.width.toFloat(); val h = size.height.toFloat()
                            val pts = latest.points
                            val i = pts.indices.minBy { Offset(pts[it].x * w, pts[it].y * h).minus(down.position).getDistance() }
                            if (Offset(pts[i].x * w, pts[i].y * h).minus(down.position).getDistance() > 48.dp.toPx()) return@awaitEachGesture
                            down.consume()
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (!ch.pressed) break
                                ch.consume()
                                val p = P((ch.position.x / w).coerceIn(0f, 1f), (ch.position.y / h).coerceIn(0f, 1f))
                                val list = latest.points.toMutableList().also { it[i] = p }
                                val next = Quad(list[0], list[1], list[2], list[3])
                                if (next.isConvex()) quad = next
                            }
                            onQuad(quad)
                        }
                    },
                ) {
                    val path = quadPath(quad, size.width, size.height)
                    val outside = Path().apply {
                        addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                        addPath(path)
                        fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                    }
                    drawPath(outside, Color.Black.copy(alpha = 0.45f))
                    drawPath(path, Accent, style = Stroke(2.5.dp.toPx()))
                    quad.points.forEach {
                        val o = Offset(it.x * size.width, it.y * size.height)
                        drawCircle(Color.White, 13.dp.toPx(), o)
                        drawCircle(Accent, 13.dp.toPx(), o, style = Stroke(3.dp.toPx()))
                    }
                }
            }
        }
        Text(
            if (showResult) "Así quedará la página." else "Arrastra las esquinas hasta los bordes de la hoja.",
            color = Soft, fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Pill("Toda la foto", "review_full", active = false, modifier = Modifier.weight(1f)) { quad = Quad.FULL; onQuad(Quad.FULL) }
            page.detected?.let { d -> Pill("Detectado", "review_detected", active = false, modifier = Modifier.weight(1f)) { quad = d; onQuad(d) } }
            Pill("‹ Anterior", "review_prev", active = false, enabled = index > 0, modifier = Modifier.weight(1f)) { onGo(index - 1) }
            Pill("Siguiente ›", "review_next", active = false, enabled = index < count - 1, modifier = Modifier.weight(1f)) { onGo(index + 1) }
        }
    }
}

@Composable
private fun NoPermission(asked: Boolean, onClose: () -> Unit, onAsk: () -> Unit, onSettings: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(24.dp)) {
        RoundIcon(LectorIcons.Close, "Cerrar", "scan_close", onClose)
        Spacer(Modifier.weight(1f))
        Icon(LectorIcons.Camera, null, tint = Accent, modifier = Modifier.size(48.dp).align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(16.dp))
        Text("Para escanear hace falta la cámara", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(8.dp))
        Text(
            "Solo se usa mientras estás en esta pantalla. Las fotos no salen del teléfono.",
            color = Soft, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(20.dp))
        Pill(if (asked) "Abrir ajustes" else "Permitir cámara", "scan_permission", active = true, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            if (asked) onSettings() else onAsk()
        }
        Spacer(Modifier.weight(1.4f))
    }
}

@Composable
private fun RoundIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = Color.White)
    }
}

@Composable
private fun Pill(text: String, tag: String, active: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.height(44.dp).clip(RoundedCornerShape(14.dp)).background(if (active) Color(0xFF173A37) else Panel)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp).testTag(tag),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (!enabled) Color(0xFF6B6F75) else if (active) Accent else Color.White, fontSize = 13.sp, maxLines = 1) }
}

@Composable
private fun Chip(text: String, tag: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(if (selected) Accent else Panel)
            .clickable(onClick = onClick).padding(horizontal = 16.dp).testTag(tag),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (selected) OnAccent else Color.White, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) }
}

private fun quadPath(q: Quad, w: Float, h: Float) = Path().apply {
    moveTo(q.tl.x * w, q.tl.y * h); lineTo(q.tr.x * w, q.tr.y * h)
    lineTo(q.br.x * w, q.br.y * h); lineTo(q.bl.x * w, q.bl.y * h); close()
}

private fun FlashMode.toCameraX() = when (this) {
    FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
    FlashMode.ON -> ImageCapture.FLASH_MODE_ON
    FlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
}

private const val ANALYSIS_SIDE = 320

/** Plano Y (luminancia) del cuadro, submuestreado a lo más [maxSide] de lado largo. */
private fun yPlane(proxy: ImageProxy, maxSide: Int): Gray {
    val plane = proxy.planes[0]
    val buf = plane.buffer
    val row = plane.rowStride; val pix = plane.pixelStride
    val step = max(1, (max(proxy.width, proxy.height) + maxSide - 1) / maxSide)
    val w = proxy.width / step; val h = proxy.height / step
    val out = ByteArray(w * h)
    for (y in 0 until h) {
        val base = y * step * row
        for (x in 0 until w) out[y * w + x] = buf.get(base + x * step * pix)
    }
    return Gray(w, h, out)
}

/** La foto como Bitmap, girada para verse derecha. */
private fun upright(image: ImageProxy): Bitmap {
    val bmp = image.toBitmap()
    val deg = image.imageInfo.rotationDegrees
    if (deg == 0) return bmp
    val m = Matrix().apply { postRotate(deg.toFloat()) }
    return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also { if (it !== bmp) bmp.recycle() }
}

