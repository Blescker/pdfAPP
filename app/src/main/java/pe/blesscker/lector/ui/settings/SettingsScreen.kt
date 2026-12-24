package pe.blesscker.lector.ui.settings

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pe.blesscker.lector.appContainer
import pe.blesscker.lector.core.pdf.PageColor
import pe.blesscker.lector.core.pdf.ScrollMode
import pe.blesscker.lector.data.AppTheme
import pe.blesscker.lector.ui.components.LectorTopBar
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.theme.LectorTheme

/** Ajustes y privacidad (Ajustes.html). */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val c = context.appContainer
    val prefs = c.readerPrefs
    val scope = rememberCoroutineScope()
    val theme by prefs.appTheme.collectAsState(AppTheme.SYSTEM)
    val pageColor by prefs.pageColor.collectAsState(PageColor.NORMAL)
    val scroll by prefs.scrollMode.collectAsState(ScrollMode.CONTINUOUS)
    val keepOn by prefs.keepScreenOn.collectAsState(false)
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
    }
    var confirmClear by remember { mutableStateOf(false) }
    var cleared by remember { mutableStateOf(false) }

    SettingsContent(
        theme = theme,
        pageColor = pageColor,
        scroll = scroll,
        keepScreenOn = keepOn,
        version = version,
        recentsCleared = cleared,
        onBack = onBack,
        onTheme = { scope.launch { prefs.setAppTheme(it) } },
        onPageColor = { scope.launch { prefs.setPageColor(it) } },
        onScroll = { scope.launch { prefs.setScrollMode(it) } },
        onKeepScreenOn = { scope.launch { prefs.setKeepScreenOn(it) } },
        onClearRecents = { confirmClear = true },
    )

    if (confirmClear) {
        val colors = LectorTheme.colors
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = colors.surface,
            title = { Text("¿Borrar la lista de recientes?", color = colors.text) },
            text = {
                Text(
                    "Se quita la lista y sus miniaturas. Tus archivos no se tocan, y los favoritos y las carpetas se quedan.",
                    color = colors.textMuted,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch { c.library.clearRecents(); cleared = true }
                }) { Text("Borrar", color = colors.guide) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar", color = colors.accent) } },
        )
    }
}

@Composable
fun SettingsContent(
    theme: AppTheme,
    pageColor: PageColor,
    scroll: ScrollMode,
    keepScreenOn: Boolean,
    version: String,
    recentsCleared: Boolean,
    onBack: () -> Unit,
    onTheme: (AppTheme) -> Unit,
    onPageColor: (PageColor) -> Unit,
    onScroll: (ScrollMode) -> Unit,
    onKeepScreenOn: (Boolean) -> Unit,
    onClearRecents: () -> Unit,
) {
    val c = LectorTheme.colors
    Column(Modifier.fillMaxSize().background(c.bg)) {
        LectorTopBar(title = "Ajustes", subtitle = null, onBack = onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Header("Apariencia")
            Card {
                Label("Tema de la app")
                Segmented(
                    listOf(AppTheme.SYSTEM to "Sistema", AppTheme.LIGHT to "Claro", AppTheme.DARK to "Oscuro"),
                    theme,
                    onTheme,
                )
                Spacer(Modifier.height(16.dp))
                Label("Color de la página")
                Segmented(
                    listOf(PageColor.NORMAL to "Normal", PageColor.SEPIA to "Sepia", PageColor.NIGHT to "Nocturna"),
                    pageColor,
                    onPageColor,
                )
            }

            Header("Lectura")
            Card {
                Label("Desplazamiento")
                Segmented(listOf(ScrollMode.CONTINUOUS to "Continuo", ScrollMode.PAGE to "Por página"), scroll, onScroll)
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(value = keepScreenOn, role = Role.Switch, onValueChange = onKeepScreenOn),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Mantener la pantalla encendida", Modifier.weight(1f), color = c.text, fontSize = 15.sp)
                    Switch(
                        checked = keepScreenOn,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.bg),
                    )
                }
            }

            Header("Privacidad")
            Card {
                Text("Lo que esta app nunca hace", color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                Never(LectorIcons.Shield, "Sin permiso de internet", "No puede conectarse a nada.")
                Never(LectorIcons.Lock, "Solo los archivos que tú abres", "Usa el selector de archivos de Android.")
                Never(LectorIcons.Info, "Sin cuenta, anuncios ni estadísticas", "Nada sale de tu teléfono.")
            }

            Spacer(Modifier.height(16.dp))
            val shape = RoundedCornerShape(14.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(shape)
                    .border(1.dp, c.line, shape)
                    .clickable(enabled = !recentsCleared, onClick = onClearRecents),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (recentsCleared) "Lista de recientes borrada" else "Borrar la lista de recientes",
                    color = if (recentsCleared) c.textMuted else c.guide,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(20.dp))
            Text(
                "Lector $version · Código propio, sin librerías de anuncios",
                Modifier.fillMaxWidth(),
                color = c.textMuted,
                fontSize = 12.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        Modifier.padding(top = 16.dp, bottom = 8.dp),
        color = LectorTheme.colors.textMuted,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    val c = LectorTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.line, shape).padding(16.dp)) { content() }
}

@Composable
private fun Label(text: String) {
    Text(text, color = LectorTheme.colors.text, fontSize = 15.sp, modifier = Modifier.padding(bottom = 8.dp))
}

@Composable
private fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    val c = LectorTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface2).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .then(if (on) Modifier.background(c.surface).border(1.dp, c.line, RoundedCornerShape(10.dp)) else Modifier)
                    .clickable(onClick = { onSelect(value) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) c.text else c.textMuted, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun Never(icon: ImageVector, title: String, text: String) {
    val c = LectorTheme.colors
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(c.accentSoft), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = c.accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(text, color = c.textMuted, fontSize = 13.sp)
        }
    }
}
