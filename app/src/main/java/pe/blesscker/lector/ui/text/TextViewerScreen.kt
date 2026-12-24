package pe.blesscker.lector.ui.text

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pe.blesscker.lector.appContainer
import pe.blesscker.lector.core.files.DocumentKinds
import pe.blesscker.lector.core.files.ShareIntents
import pe.blesscker.lector.core.files.TextDecoding
import pe.blesscker.lector.ui.components.LectorTopBar
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.reader.ErrorMessage
import pe.blesscker.lector.ui.theme.LectorTheme

private sealed interface TextState {
    data object Loading : TextState
    data class Ready(val name: String, val lines: List<String>, val truncated: Boolean, val mime: String?) : TextState
    data class Error(val message: String) : TextState
}

/** Visor simple de TXT: texto seleccionable, tamaño de letra y compartir. */
@Composable
fun TextViewerScreen(uri: Uri, onBack: () -> Unit) {
    val context = LocalContext.current
    val c = LectorTheme.colors
    var fontSize by rememberSaveable { mutableFloatStateOf(16f) }
    val state by produceState<TextState>(TextState.Loading, uri) { value = load(context, uri) }

    Column(Modifier.fillMaxSize().background(c.bg)) {
        val ready = state as? TextState.Ready
        LectorTopBar(
            title = ready?.let { DocumentKinds.titleOf(it.name) } ?: "Texto",
            subtitle = ready?.let { "${it.lines.size} líneas" + if (it.truncated) " · se muestran los primeros 4 MB" else "" },
            onBack = onBack,
        ) {
            IconButton(onClick = { fontSize = (fontSize - 2f).coerceAtLeast(12f) }, modifier = Modifier) {
                Text("A−", color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
            IconButton(onClick = { fontSize = (fontSize + 2f).coerceAtMost(30f) }) {
                Text("A+", color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            }
            if (ready != null) {
                IconButton(onClick = { ShareIntents.share(context, uri, ready.mime ?: "text/plain", ready.name) }) {
                    Icon(LectorIcons.Share, "Compartir", tint = c.text)
                }
            }
        }
        when (val s = state) {
            TextState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.accent)
            }
            is TextState.Error -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ErrorMessage(s.message, onBack) }
            is TextState.Ready -> SelectionContainer(Modifier.fillMaxSize()) {
                LazyColumn(
                    Modifier.fillMaxSize().navigationBarsPadding(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    itemsIndexed(s.lines) { _, line ->
                        Text(
                            line.ifEmpty { " " },
                            Modifier.fillMaxWidth().padding(vertical = 1.dp),
                            color = c.text,
                            fontSize = fontSize.sp,
                            lineHeight = (fontSize * 1.45f).sp,
                        )
                    }
                }
            }
        }
    }
}

private const val MAX_BYTES = 4 * 1024 * 1024

private suspend fun load(context: Context, uri: Uri): TextState = withContext(Dispatchers.IO) {
    try {
        val info = runCatching { context.appContainer.files.describe(uri) }.getOrNull()
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(MAX_BYTES + 1)
            var n = 0
            while (n < buf.size) {
                val r = input.read(buf, n, buf.size - n)
                if (r < 0) break
                n += r
            }
            buf.copyOf(n)
        } ?: return@withContext TextState.Error("No se pudo leer el archivo.")
        val truncated = bytes.size > MAX_BYTES
        val text = TextDecoding.decode(if (truncated) bytes.copyOf(MAX_BYTES) else bytes)
        TextState.Ready(info?.displayName ?: "Texto", text.lines(), truncated, info?.mimeType)
    } catch (e: SecurityException) {
        TextState.Error("Ya no hay permiso para leer este archivo. Ábrelo de nuevo.")
    } catch (e: Exception) {
        TextState.Error("No se pudo leer el archivo.")
    }
}
