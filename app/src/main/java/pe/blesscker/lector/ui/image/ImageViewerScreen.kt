package pe.blesscker.lector.ui.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pe.blesscker.lector.appContainer
import pe.blesscker.lector.core.files.DocumentKinds
import pe.blesscker.lector.core.image.ImageMath
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.reader.ErrorMessage
import pe.blesscker.lector.ui.theme.LectorTheme

private sealed interface ImageState {
    data object Loading : ImageState
    data class Ready(val bitmap: Bitmap, val title: String, val originalW: Int, val originalH: Int) : ImageState
    data class Error(val message: String) : ImageState
}

@Composable
fun ImageViewerScreen(uri: Uri, onBack: () -> Unit) {
    val context = LocalContext.current
    val state by produceState<ImageState>(ImageState.Loading, uri) {
        value = loadImage(context, uri)
    }
    var barsVisible by rememberSaveable { mutableStateOf(true) }
    val c = LectorTheme.colors

    Box(Modifier.fillMaxSize().background(c.surface2)) {
        when (val s = state) {
            ImageState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = c.accent)
            is ImageState.Error -> ErrorMessage(s.message, onBack, Modifier.align(Alignment.Center))
            is ImageState.Ready -> ZoomableImage(s.bitmap, onTap = { barsVisible = !barsVisible })
        }
        val ready = state as? ImageState.Ready
        AnimatedVisibility(
            visible = barsVisible || ready == null,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                Modifier.fillMaxWidth().background(c.surface).statusBarsPadding().height(56.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(LectorIcons.Back, "Volver", tint = c.text) }
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        ready?.title ?: "",
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif),
                        color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (ready != null) {
                        Text("${ready.originalW} × ${ready.originalH}", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                    }
                }
            }
        }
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
        ImageState.Ready(bitmap, DocumentKinds.titleOf(info.displayName), originalW, originalH)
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
private fun ZoomableImage(bitmap: Bitmap, onTap: () -> Unit) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    var box by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember(bitmap) { mutableFloatStateOf(1f) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }

    // Tamaño de la imagen en pantalla con zoom 1 (ajustada al contenedor).
    val fit = ImageMath.fitScale(bitmap.width.toFloat(), bitmap.height.toFloat(), box.width.toFloat(), box.height.toFloat())
    val contentW = bitmap.width * fit
    val contentH = bitmap.height * fit

    fun clamp(o: Offset, s: Float) = Offset(
        ImageMath.clampOffset(o.x, contentW, s, box.width.toFloat()),
        ImageMath.clampOffset(o.y, contentH, s, box.height.toFloat()),
    )

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { box = it }
            .pointerInput(bitmap) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { tap ->
                        if (scale > 1.05f) {
                            scale = 1f; offset = Offset.Zero
                        } else {
                            val s = ImageMath.DOUBLE_TAP_ZOOM
                            val center = Offset(box.width / 2f, box.height / 2f)
                            offset = clamp((center - tap) * (s - 1f), s)
                            scale = s
                        }
                    },
                )
            }
            .pointerInput(bitmap) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(ImageMath.MIN_ZOOM, ImageMath.MAX_ZOOM)
                    val center = Offset(box.width / 2f, box.height / 2f)
                    // Mantiene fijo el punto bajo los dedos mientras se pellizca.
                    val focus = centroid - center
                    val ratio = newScale / scale
                    val newOffset = (offset - focus) * ratio + focus + pan
                    scale = newScale
                    offset = clamp(newOffset, newScale)
                }
            }
            .testTag("zoomable_image"),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale; scaleY = scale
                    translationX = offset.x; translationY = offset.y
                },
        )
    }
}
