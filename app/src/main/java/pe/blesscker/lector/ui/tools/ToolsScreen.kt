package pe.blesscker.lector.ui.tools

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pe.blesscker.lector.appContainer
import pe.blesscker.lector.core.tools.ToolJobState
import pe.blesscker.lector.core.tools.ToolJobs
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.theme.LectorTheme

/** Herramientas que trabajan sobre un PDF ya elegido. */
enum class ToolMode(val title: String) {
    SPLIT("Dividir PDF"),
    ROTATE("Rotar páginas"),
    ORGANIZE("Reordenar páginas"),
    COMPRESS("Comprimir PDF"),
    EXPORT("Exportar como imagen"),
}

/** Pantalla Herramientas (Herramientas.html). */
@Composable
fun ToolsScreen(
    onBack: () -> Unit,
    onMerge: () -> Unit,
    onTool: (ToolMode, Uri) -> Unit,
    onOpen: suspend (Uri) -> Boolean,
) {
    val context = LocalContext.current
    val c = context.appContainer
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    // Sobrevive a girar la pantalla mientras el selector está abierto.
    var pending by rememberSaveable { mutableStateOf<ToolMode?>(null) }

    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val mode = pending
        if (uri != null && mode != null) {
            // El trabajo puede seguir después de salir de la pantalla: conviene tener el permiso guardado.
            c.files.persistReadPermission(uri)
            onTool(mode, uri)
        }
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { onOpen(uri) }
    }

    ToolsContent(
        onBack = onBack,
        onPick = { item ->
            when (item) {
                ToolItem.MERGE -> onMerge()
                ToolItem.IMAGES -> pickImage.launch(arrayOf("image/*"))
                ToolItem.SCAN -> scope.launch {
                    snackbar.showSnackbar("Escanear con la cámara llega en la próxima versión.", withDismissAction = true)
                }
                else -> {
                    pending = item.mode
                    pickPdf.launch(arrayOf("application/pdf"))
                }
            }
        },
        snackbar = snackbar,
    )
}

enum class ToolItem(val title: String, val detail: String, val icon: ImageVector, val mode: ToolMode?) {
    MERGE("Unir PDF", "Junta varios en uno", LectorIcons.Merge, null),
    SPLIT("Dividir", "Separa por páginas o rangos", LectorIcons.Split, ToolMode.SPLIT),
    ROTATE("Rotar páginas", "Endereza hojas al revés", LectorIcons.RotateRight, ToolMode.ROTATE),
    COMPRESS("Comprimir", "Baja el peso del archivo", LectorIcons.Compress, ToolMode.COMPRESS),
    ORGANIZE("Reordenar", "Mueve o borra páginas", LectorIcons.Reorder, ToolMode.ORGANIZE),
    IMAGES("Imágenes a PDF", "Abre una imagen y pásala a PDF", LectorIcons.Image, null),
    EXPORT("Exportar imágenes", "Páginas a PNG o JPG", LectorIcons.Export, ToolMode.EXPORT),
    SCAN("Escanear", "Con la cámara", LectorIcons.Camera, null),
}

@Composable
fun ToolsContent(onBack: () -> Unit, onPick: (ToolItem) -> Unit, snackbar: SnackbarHostState = remember { SnackbarHostState() }) {
    val c = LectorTheme.colors
    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxSize()) {
            ToolTopBar("Herramientas", onBack)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
                ToolItem.entries.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { item -> ToolCard(item, Modifier.weight(1f)) { onPick(item) } }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                LocalStamp()
                Spacer(Modifier.navigationBarsPadding())
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
}

@Composable
private fun ToolCard(item: ToolItem, modifier: Modifier, onClick: () -> Unit) {
    val c = LectorTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.line, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("tool_${item.name.lowercase()}")
            .heightIn(min = 132.dp)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.accentSoft),
            contentAlignment = Alignment.Center,
        ) { Icon(item.icon, null, tint = c.accent, modifier = Modifier.size(22.dp)) }
        Text(item.title, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(item.detail, color = c.textMuted, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
internal fun LocalStamp(modifier: Modifier = Modifier) {
    val c = LectorTheme.colors
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.surface2).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(LectorIcons.Shield, null, tint = c.textMuted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text("Todo se hace en tu teléfono. Nada se sube a internet.", color = c.textMuted, fontSize = 13.sp)
    }
}

/** Barra de las pantallas de herramientas: volver y título (como en el mockup). */
@Composable
internal fun ToolTopBar(title: String, onBack: () -> Unit, subtitle: String? = null) {
    val c = LectorTheme.colors
    Column(Modifier.fillMaxWidth().background(c.surface)) {
        Row(
            Modifier.statusBarsPadding().height(56.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(LectorIcons.Back, "Volver", tint = c.text) }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(title, color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                if (subtitle != null) Text(subtitle, color = c.textMuted, fontSize = 12.sp, maxLines = 1)
            }
        }
        HorizontalDivider(color = c.line, thickness = 1.dp)
    }
}

/**
 * Progreso de la herramienta en marcha, encima de cualquier pantalla, con "Cancelar"; al
 * terminar, el resultado con "Abrir" si dejó un PDF.
 */
@Composable
fun ToolJobHost(jobs: ToolJobs, onOpen: (Uri) -> Unit, modifier: Modifier = Modifier) {
    val state by jobs.state.collectAsState()
    val c = LectorTheme.colors
    when (val s = state) {
        is ToolJobState.Running -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier
                    .navigationBarsPadding()
                    .padding(12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(c.surface)
                    .border(1.dp, c.line, RoundedCornerShape(16.dp))
                    .testTag("tool_progress")
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.title, color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("${(s.progress * 100).toInt()} %", color = c.textMuted, fontSize = 12.sp)
                    }
                    TextButton(onClick = jobs::cancel, modifier = Modifier.heightIn(min = 44.dp)) { Text("Cancelar") }
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { s.progress },
                    modifier = Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 6.dp),
                    color = c.accent,
                    trackColor = c.surface2,
                )
            }
        }
        is ToolJobState.Done -> AlertDialog(
            onDismissRequest = jobs::dismiss,
            title = { Text("Listo") },
            text = { Text(s.outcome.message) },
            confirmButton = {
                val open = s.outcome.open
                if (open != null) {
                    TextButton(onClick = { jobs.dismiss(); onOpen(open) }) { Text("Abrir") }
                } else {
                    TextButton(onClick = jobs::dismiss) { Text("Aceptar") }
                }
            },
            dismissButton = if (s.outcome.open != null) ({ TextButton(onClick = jobs::dismiss) { Text("Cerrar") } }) else null,
        )
        is ToolJobState.Failed -> AlertDialog(
            onDismissRequest = jobs::dismiss,
            icon = { Icon(LectorIcons.Alert, null) },
            title = { Text("No se pudo terminar") },
            text = { Text(s.message) },
            confirmButton = { TextButton(onClick = jobs::dismiss) { Text("Aceptar") } },
        )
        null -> Unit
    }
}
