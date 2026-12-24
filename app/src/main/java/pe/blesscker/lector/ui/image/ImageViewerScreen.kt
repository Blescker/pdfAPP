package pe.blesscker.lector.ui.image

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pe.blesscker.lector.appContainer
import pe.blesscker.lector.core.files.DocumentKinds
import pe.blesscker.lector.core.files.FileInfo
import pe.blesscker.lector.core.image.ImageMath
import pe.blesscker.lector.core.pdf.SheetSize
import pe.blesscker.lector.ui.components.BottomAction
import pe.blesscker.lector.ui.components.LectorTopBar
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.reader.ChoiceCard
import pe.blesscker.lector.ui.reader.ErrorMessage
import pe.blesscker.lector.ui.theme.LectorTheme

private sealed interface ImageState {
    data object Loading : ImageState
    data class Ready(
        val bitmap: Bitmap,
        val title: String,
        val info: FileInfo,
        val originalW: Int,
        val originalH: Int,
    ) : ImageState
    data class Error(val message: String) : ImageState
}

@Composable
fun ImageViewerScreen(uri: Uri, onBack: () -> Unit, onOpenPdf: (Uri) -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val state by produceState<ImageState>(ImageState.Loading, uri) { value = loadImage(context, uri) }
    var barsVisible by rememberSaveable { mutableStateOf(true) }
    var rotation by rememberSaveable { mutableIntStateOf(0) }
    var showInfo by rememberSaveable { mutableStateOf(false) }
    var askSheet by rememberSaveable { mutableStateOf(false) }
    var sheetSize by rememberSaveable { mutableStateOf(SheetSize.A4) }
    var converting by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val c = LectorTheme.colors
    val ready = state as? ImageState.Ready

    // Espacio de las barras: la imagen se ajusta entre ellas y no queda tapada.
    val statusPx = WindowInsets.statusBars.getTop(density)
    val navPx = WindowInsets.navigationBars.getBottom(density)
    var topBarPx by remember { mutableIntStateOf(0) }
    var bottomBarPx by remember { mutableIntStateOf(0) }
    val padTop = if (topBarPx > 0) topBarPx else statusPx + with(density) { 57.dp.roundToPx() }
    val padBottom = if (bottomBarPx > 0) bottomBarPx else navPx + with(density) { 74.dp.roundToPx() }

    val createPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        if (dest == null || ready == null) return@rememberLauncherForActivityResult
        converting = true
        scope.launch {
            val ok = try {
                context.appContainer.imageToPdf.convert(uri, dest, rotation, sheetSize)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                false
            } catch (e: Exception) {
                false
            }
            converting = false
            if (ok) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(dest, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val r = snackbar.showSnackbar("PDF guardado", actionLabel = "Abrir", duration = SnackbarDuration.Long)
                if (r == SnackbarResult.ActionPerformed) onOpenPdf(dest)
            } else {
                snackbar.showSnackbar("No se pudo crear el PDF.")
            }
        }
    }

    Box(Modifier.fillMaxSize().background(c.surface2)) {
        when (val s = state) {
            ImageState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = c.accent)
            is ImageState.Error -> ErrorMessage(s.message, onBack, Modifier.align(Alignment.Center))
            is ImageState.Ready -> ZoomableImage(
                bitmap = s.bitmap,
                rotation = rotation,
                padTopPx = padTop,
                padBottomPx = padBottom,
                onTap = { barsVisible = !barsVisible },
            )
        }

        AnimatedVisibility(
            visible = barsVisible || ready == null,
            enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            LectorTopBar(
                title = ready?.title ?: "",
                subtitle = ready?.let { "${it.originalW} × ${it.originalH}" },
                onBack = onBack,
                modifier = Modifier.onSizeChanged { if (it.height > 0) topBarPx = it.height },
            )
        }

        if (ready != null) {
            AnimatedVisibility(
                visible = barsVisible,
                enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Column(
                    Modifier.fillMaxWidth().background(c.surface).onSizeChanged { if (it.height > 0) bottomBarPx = it.height },
                ) {
                    HorizontalDivider(color = c.line, thickness = 1.dp)
                    Row(Modifier.navigationBarsPadding().padding(horizontal = 6.dp, vertical = 8.dp)) {
                        BottomAction(LectorIcons.RotateLeft, "Girar izq.", { rotation = (rotation + 270) % 360 })
                        BottomAction(LectorIcons.RotateRight, "Girar der.", { rotation = (rotation + 90) % 360 })
                        BottomAction(LectorIcons.ToPdf, "A PDF", { askSheet = true }, enabled = !converting)
                        BottomAction(LectorIcons.Share, "Compartir", { share(context, ready.info) })
                        BottomAction(LectorIcons.Info, "Detalles", { showInfo = true })
                    }
                }
            }
        }

        SnackbarHost(
            snackbar,
            Modifier.align(Alignment.BottomCenter).padding(bottom = with(density) { padBottom.toDp() } + 8.dp),
        )

        if (converting) {
            Box(Modifier.fillMaxSize().background(c.bg.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = c.accent)
                    Spacer(Modifier.height(12.dp))
                    Text("Creando PDF…", color = c.text)
                }
            }
        }
    }

    if (askSheet && ready != null) {
        SheetSizeDialog(
            selected = sheetSize,
            onSelect = { sheetSize = it },
            onConfirm = { askSheet = false; createPdf.launch("${ready.title}.pdf") },
            onDismiss = { askSheet = false },
        )
    }
    if (showInfo && ready != null) {
        InfoSheet(ready, onDismiss = { showInfo = false })
    }
}

@Composable
private fun SheetSizeDialog(selected: SheetSize, onSelect: (SheetSize) -> Unit, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val c = LectorTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { androidx.compose.material3.Icon(LectorIcons.ToPdf, null) },
        title = { Text("Convertir a PDF") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Tamaño de la hoja", color = c.textMuted, style = MaterialTheme.typography.labelMedium)
                SheetSize.entries.forEach { size ->
                    ChoiceCard(size == selected, { onSelect(size) }, Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(
                                if (size == SheetSize.A4) "A4" else "Tamaño de la imagen",
                                style = MaterialTheme.typography.titleSmall, color = c.text,
                            )
                            Text(
                                if (size == SheetSize.A4) "Hoja estándar con margen, lista para imprimir."
                                else "La hoja tiene la forma de la foto, sin bordes.",
                                style = MaterialTheme.typography.bodySmall, color = c.textMuted,
                            )
                        }
                    }
                }
                Text(
                    "Se guarda una copia nueva; la imagen original no cambia.",
                    style = MaterialTheme.typography.bodySmall, color = c.textMuted,
                )
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Elegir dónde guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InfoSheet(ready: ImageState.Ready, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val c = LectorTheme.colors
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.surface) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Detalles", style = MaterialTheme.typography.titleLarge, color = c.text)
            Spacer(Modifier.height(12.dp))
            InfoRow("Nombre", ready.info.displayName)
            InfoRow("Resolución", "${ready.originalW} × ${ready.originalH} px")
            InfoRow("Megapíxeles", String.format(java.util.Locale.ROOT, "%.1f MP", ready.originalW.toLong() * ready.originalH / 1_000_000.0))
            ready.info.sizeBytes?.let { InfoRow("Tamaño", Formatter.formatShortFileSize(context, it)) }
            ready.info.mimeType?.let { InfoRow("Tipo", it) }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    val c = LectorTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(label, color = c.textMuted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.4f))
        Text(value, color = c.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.6f))
    }
    HorizontalDivider(color = c.line, thickness = 1.dp)
}

private fun share(context: Context, info: FileInfo) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = info.mimeType ?: "image/*"
        putExtra(Intent.EXTRA_STREAM, info.uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent.createChooser(send, "Compartir imagen"))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No hay apps para compartir.", Toast.LENGTH_SHORT).show()
    }
}

private suspend fun loadImage(context: Context, uri: Uri): ImageState = withContext(Dispatchers.IO) {
    try {
        val info = context.appContainer.files.describe(uri)
        var originalW = 0
        var originalH = 0
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        // ImageDecoder aplica la orientación EXIF y reduce al decodificar.
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, imgInfo, _ ->
            originalW = imgInfo.size.width
            originalH = imgInfo.size.height
            val (w, h) = ImageMath.targetSize(originalW, originalH)
            if (w != originalW || h != originalH) decoder.setTargetSize(w, h)
            decoder.allocator = ImageDecoder.ALLOCATOR_HARDWARE
        }
        ImageState.Ready(bitmap, DocumentKinds.titleOf(info.displayName), info, originalW, originalH)
    } catch (e: CancellationException) {
        throw e
    } catch (e: OutOfMemoryError) {
        ImageState.Error("La imagen es demasiado grande para este teléfono.")
    } catch (e: SecurityException) {
        ImageState.Error("Ya no hay permiso para leer esta imagen. Vuelve a abrirla.")
    } catch (e: Exception) {
        ImageState.Error("No se pudo abrir la imagen. Puede estar dañada o en un formato no compatible.")
    }
}

@Composable
private fun ZoomableImage(bitmap: Bitmap, rotation: Int, padTopPx: Int, padBottomPx: Int, onTap: () -> Unit) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val density = LocalDensity.current
    var box by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember(bitmap, rotation) { mutableFloatStateOf(1f) }
    var offset by remember(bitmap, rotation) { mutableStateOf(Offset.Zero) }
    val animatedRotation by animateFloatAsState(rotation.toFloat(), label = "rotation")

    // Zona útil entre las barras.
    val areaW = box.width.toFloat()
    val areaH = (box.height - padTopPx - padBottomPx).coerceAtLeast(1).toFloat()
    val (visW, visH) = ImageMath.rotatedSize(bitmap.width.toFloat(), bitmap.height.toFloat(), rotation)
    val fit = ImageMath.fitScale(visW, visH, areaW, areaH)
    val contentW = visW * fit
    val contentH = visH * fit
    val center = Offset(areaW / 2f, padTopPx + areaH / 2f)

    fun clamp(o: Offset, s: Float) = Offset(
        ImageMath.clampOffset(o.x, contentW, s, areaW),
        ImageMath.clampOffset(o.y, contentH, s, areaH),
    )

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { box = it }
            .pointerInput(bitmap, rotation, padTopPx, padBottomPx) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { tap ->
                        if (scale > 1.05f) {
                            scale = 1f; offset = Offset.Zero
                        } else {
                            val s = ImageMath.DOUBLE_TAP_ZOOM
                            offset = clamp((center - tap) * (s - 1f), s)
                            scale = s
                        }
                    },
                )
            }
            .pointerInput(bitmap, rotation, padTopPx, padBottomPx) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(ImageMath.MIN_ZOOM, ImageMath.MAX_ZOOM)
                    // Mantiene fijo el punto bajo los dedos mientras se pellizca.
                    val focus = centroid - center
                    val ratio = newScale / scale
                    val newOffset = (offset - focus) * ratio + focus + pan
                    scale = newScale
                    offset = clamp(newOffset, newScale)
                }
            }
            .testTag("zoomable_image"),
    ) {
        // La imagen se dibuja con su tamaño sin girar y el giro se aplica en la capa.
        val drawW = with(density) { (bitmap.width * fit).toDp() }
        val drawH = with(density) { (bitmap.height * fit).toDp() }
        Box(
            Modifier.fillMaxSize().padding(
                top = with(density) { padTopPx.toDp() },
                bottom = with(density) { padBottomPx.toDp() },
            ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    // requiredSize: al girar, el ancho sin girar puede pasar del de la pantalla y
                    // size() lo recortaría deformando la imagen.
                    .requiredSize(drawW, drawH)
                    .graphicsLayer {
                        rotationZ = animatedRotation
                        scaleX = scale; scaleY = scale
                        translationX = offset.x; translationY = offset.y
                    },
            )
        }
    }
}
