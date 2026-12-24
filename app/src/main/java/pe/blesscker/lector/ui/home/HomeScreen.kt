package pe.blesscker.lector.ui.home

import android.net.Uri
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import pe.blesscker.lector.appContainer
import pe.blesscker.lector.core.files.DocumentKinds
import pe.blesscker.lector.core.files.ShareIntents
import pe.blesscker.lector.data.library.DocumentEntity
import pe.blesscker.lector.data.library.FolderEntity
import pe.blesscker.lector.data.library.LibraryFormat
import pe.blesscker.lector.data.library.LibraryRepository
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.theme.LectorTheme

/** Tipos que se pueden abrir desde el botón "Abrir". */
val OPENABLE_TYPES = arrayOf("application/pdf", "image/*", "text/plain", *DocumentKinds.OFFICE_MIMES)

/** Biblioteca (Biblioteca.html): recientes, favoritos y carpetas. */
@Composable
fun HomeScreen(
    onOpen: suspend (Uri) -> Boolean,
    onOpenFolder: (FolderEntity) -> Unit,
    onSettings: () -> Unit,
    onTools: () -> Unit = {},
) {
    val context = LocalContext.current
    val c = context.appContainer
    val vm: HomeViewModel = viewModel { HomeViewModel(c.library, c.folders) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val tab by vm.tab.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val recents by vm.recents.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val folders by vm.folderList.collectAsStateWithLifecycle()

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { onOpen(uri) }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) vm.addFolder(tree)
    }

    fun openDoc(doc: DocumentEntity) {
        scope.launch {
            if (!onOpen(Uri.parse(doc.uri))) {
                val r = snackbar.showSnackbar(
                    "No se pudo abrir «${DocumentKinds.titleOf(doc.name)}». Se movió, se borró o ya no hay permiso.",
                    actionLabel = "Quitar",
                    withDismissAction = true,
                )
                if (r == SnackbarResult.ActionPerformed) {
                    if (doc.favorite) vm.toggleFavorite(doc)
                    vm.removeFromRecents(doc)
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        HomeContent(
            tab = tab,
            query = query,
            recents = recents,
            favorites = favorites,
            folders = folders,
            now = System.currentTimeMillis(),
            actions = HomeActions(
                onTab = vm::setTab,
                onQuery = vm::setQuery,
                onOpenDoc = ::openDoc,
                onPick = { pick.launch(OPENABLE_TYPES) },
                onSettings = onSettings,
                onTools = onTools,
                onToggleFavorite = vm::toggleFavorite,
                onRemoveRecent = vm::removeFromRecents,
                onShare = { ShareIntents.share(context, Uri.parse(it.uri), it.mimeType, it.name) },
                onAddFolder = { pickFolder.launch(null) },
                onOpenFolder = onOpenFolder,
                onRemoveFolder = vm::removeFolder,
            ),
            thumb = { uri -> HomeThumbs.get(uri) { vm.thumb(uri) } },
        )
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 88.dp))
    }
}

/** Miniaturas ya leídas del disco, para no recargarlas al volver a la lista. */
private object HomeThumbs {
    private val cache = LruCache<String, ImageBitmap>(80)
    fun peek(uri: String): ImageBitmap? = cache.get(uri)
    suspend fun get(uri: String, load: suspend () -> android.graphics.Bitmap?): ImageBitmap? =
        cache.get(uri) ?: load()?.asImageBitmap()?.also { cache.put(uri, it) }
}

class HomeActions(
    val onTab: (HomeTab) -> Unit = {},
    val onQuery: (String) -> Unit = {},
    val onOpenDoc: (DocumentEntity) -> Unit = {},
    val onPick: () -> Unit = {},
    val onSettings: () -> Unit = {},
    val onTools: () -> Unit = {},
    val onToggleFavorite: (DocumentEntity) -> Unit = {},
    val onRemoveRecent: (DocumentEntity) -> Unit = {},
    val onShare: (DocumentEntity) -> Unit = {},
    val onAddFolder: () -> Unit = {},
    val onOpenFolder: (FolderEntity) -> Unit = {},
    val onRemoveFolder: (FolderEntity) -> Unit = {},
)

@Composable
fun HomeContent(
    tab: HomeTab,
    query: String,
    recents: List<DocumentEntity>?,
    favorites: List<DocumentEntity>?,
    folders: List<FolderEntity>?,
    now: Long,
    actions: HomeActions,
    thumb: suspend (String) -> ImageBitmap? = { null },
) {
    val c = LectorTheme.colors
    var info by remember { mutableStateOf<DocumentEntity?>(null) }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            // Encabezado
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Lector",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
                    color = c.text,
                )
                IconButton(onClick = actions.onTools, modifier = Modifier.size(48.dp).testTag("open_tools")) {
                    Icon(LectorIcons.Tools, "Herramientas", tint = c.text)
                }
                IconButton(onClick = actions.onSettings, modifier = Modifier.size(48.dp)) {
                    Icon(LectorIcons.Settings, "Ajustes", tint = c.text)
                }
            }
            SearchField(query, actions.onQuery, if (tab == HomeTab.FOLDERS) "Buscar carpetas" else "Buscar en tus PDF")
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeTab.entries.forEach { t -> TabChip(t.label, t == tab) { actions.onTab(t) } }
            }
            Spacer(Modifier.height(8.dp))

            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 104.dp),
            ) {
                when (tab) {
                    HomeTab.RECENTS, HomeTab.FAVORITES -> {
                        val all = if (tab == HomeTab.RECENTS) recents else favorites
                        val list = all.orEmpty().filter { LibraryFormat.matches(it.name, query) }
                        val cont = if (tab == HomeTab.RECENTS && query.isBlank()) LibraryFormat.continueReading(list) else null
                        if (cont != null) {
                            item(key = "cont-label") { SectionLabel("Seguir leyendo") }
                            item(key = "cont") { ContinueCard(cont, now, thumb) { actions.onOpenDoc(cont) } }
                            item(key = "list-label") { SectionLabel(if (tab == HomeTab.RECENTS) "Recientes" else "Favoritos") }
                        }
                        when {
                            all == null -> Unit
                            all.isEmpty() && tab == HomeTab.RECENTS -> item(key = "empty") {
                                EmptyState(LectorIcons.FilePdf, "Aún no abriste nada", "Toca «Abrir» y elige un PDF, una imagen o un TXT. La próxima vez estará aquí.")
                            }
                            all.isEmpty() -> item(key = "empty") {
                                EmptyState(LectorIcons.Star, "Sin favoritos", "En cualquier archivo, toca ⋮ y luego «Marcar como favorito».")
                            }
                            list.isEmpty() -> item(key = "empty") {
                                EmptyState(LectorIcons.Search, "Nada coincide", "No hay archivos con «${query.trim()}» en el nombre.")
                            }
                        }
                        items(list, key = { it.uri }) { doc ->
                            DocRow(
                                doc = doc,
                                now = now,
                                thumb = thumb,
                                inRecents = tab == HomeTab.RECENTS,
                                onClick = { actions.onOpenDoc(doc) },
                                onFavorite = { actions.onToggleFavorite(doc) },
                                onShare = { actions.onShare(doc) },
                                onRemove = { actions.onRemoveRecent(doc) },
                                onInfo = { info = doc },
                            )
                        }
                    }
                    HomeTab.FOLDERS -> {
                        val list = folders.orEmpty().filter { LibraryFormat.matches(it.name, query) }
                        if (folders != null && folders.isEmpty()) {
                            item(key = "empty") {
                                EmptyState(
                                    LectorIcons.Folder,
                                    "Tus carpetas",
                                    "Elige una carpeta (por ejemplo Descargas o Documentos) para ver sus PDF sin buscarlos cada vez. La app solo puede ver las carpetas que tú elijas.",
                                )
                            }
                        }
                        items(list, key = { it.treeUri }) { f ->
                            FolderRow(f, onClick = { actions.onOpenFolder(f) }, onRemove = { actions.onRemoveFolder(f) })
                        }
                        item(key = "add") { AddFolderButton(actions.onAddFolder) }
                    }
                }
                item(key = "stamp") { PrivacyStamp(Modifier.padding(top = 20.dp)) }
            }
        }

        // FAB "Abrir"
        Row(
            Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(20.dp)
                .height(56.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(c.accent)
                .clickable(onClickLabel = "Abrir un archivo", onClick = actions.onPick)
                .padding(horizontal = 20.dp)
                .testTag("fab_open"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(LectorIcons.Plus, null, tint = c.bg, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text("Abrir", color = c.bg, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp))
        }
    }

    info?.let { doc -> InfoDialog(doc, now) { info = null } }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, placeholder: String) {
    val c = LectorTheme.colors
    Row(
        Modifier
            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp)
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(c.surface2)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(LectorIcons.Search, null, tint = c.textMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(placeholder, color = c.textMuted, fontSize = 15.sp)
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = TextStyle(color = c.text, fontSize = 15.sp),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().testTag("home_search"),
            )
        }
        if (query.isNotEmpty()) {
            IconButton(onClick = { onQuery("") }, modifier = Modifier.size(44.dp)) {
                Icon(LectorIcons.Close, "Borrar búsqueda", tint = c.textMuted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun TabChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = LectorTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier
            .heightIn(min = 44.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .height(36.dp)
                .clip(shape)
                .then(if (selected) Modifier.background(c.accent) else Modifier.border(1.dp, c.line, shape))
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                color = if (selected) c.bg else c.text,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
        color = LectorTheme.colors.textMuted,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun DocThumb(doc: DocumentEntity, width: Int, height: Int, thumb: suspend (String) -> ImageBitmap?) {
    val c = LectorTheme.colors
    val bitmap by produceState(HomeThumbs.peek(doc.uri), doc.uri) { if (value == null) value = thumb(doc.uri) }
    Box(
        Modifier
            .size(width.dp, height.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (bitmap != null) Color.White else c.surface2)
            .border(1.dp, c.line, RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center,
    ) {
        val b = bitmap
        if (b != null) {
            Image(b, null, contentScale = if (doc.kind == LibraryRepository.KIND_PDF) ContentScale.FillWidth else ContentScale.Crop, modifier = Modifier.fillMaxSize(), alignment = Alignment.TopCenter)
        } else {
            val icon = when (doc.kind) {
                LibraryRepository.KIND_IMAGE -> LectorIcons.Image
                LibraryRepository.KIND_TEXT -> LectorIcons.FileText
                LibraryRepository.KIND_OFFICE -> if (DocumentKinds.isSheet(doc.name)) LectorIcons.FileSheet else LectorIcons.FileDoc
                else -> LectorIcons.FilePdf
            }
            Icon(icon, null, tint = c.textMuted, modifier = Modifier.size((width / 2).dp))
        }
    }
}

@Composable
private fun ContinueCard(doc: DocumentEntity, now: Long, thumb: suspend (String) -> ImageBitmap?, onClick: () -> Unit) {
    val c = LectorTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.line, shape)
            .clickable(onClickLabel = "Seguir leyendo", onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DocThumb(doc, 64, 86, thumb)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                DocumentKinds.titleOf(doc.name),
                color = c.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Página ${doc.lastPage + 1} de ${doc.pageCount} · ${LibraryFormat.relativeDay(doc.lastOpened, now)}",
                color = c.textMuted,
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(10.dp))
            val progress = LibraryFormat.progress(doc.lastPage, doc.pageCount)
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.surface2)) {
                Box(Modifier.fillMaxWidth(progress).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.accent))
            }
        }
    }
}

@Composable
private fun DocRow(
    doc: DocumentEntity,
    now: Long,
    thumb: suspend (String) -> ImageBitmap?,
    inRecents: Boolean,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
    onShare: () -> Unit,
    onRemove: () -> Unit,
    onInfo: () -> Unit,
) {
    val c = LectorTheme.colors
    var menu by remember { mutableStateOf(false) }
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DocThumb(doc, 36, 48, thumb)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        DocumentKinds.titleOf(doc.name),
                        modifier = Modifier.weight(1f, fill = false),
                        color = c.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (doc.favorite) {
                        Spacer(Modifier.width(6.dp))
                        Icon(LectorIcons.StarFilled, "Favorito", tint = c.accent, modifier = Modifier.size(14.dp))
                    }
                }
                Text(
                    LibraryFormat.meta(doc.pageCount, doc.sizeBytes, doc.lastOpened, now),
                    color = c.textMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(44.dp)) {
                    Icon(LectorIcons.More, "Opciones de ${doc.name}", tint = c.textMuted, modifier = Modifier.size(20.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    MenuItem(if (doc.favorite) "Quitar de favoritos" else "Marcar como favorito", if (doc.favorite) LectorIcons.StarFilled else LectorIcons.Star) { menu = false; onFavorite() }
                    MenuItem("Compartir", LectorIcons.Share) { menu = false; onShare() }
                    if (inRecents) MenuItem("Quitar de recientes", LectorIcons.Remove) { menu = false; onRemove() }
                    MenuItem("Información", LectorIcons.Info) { menu = false; onInfo() }
                }
            }
        }
        HorizontalDivider(color = c.line, modifier = Modifier.padding(start = 50.dp))
    }
}

@Composable
internal fun MenuItem(label: String, icon: ImageVector, onClick: () -> Unit) {
    val c = LectorTheme.colors
    DropdownMenuItem(
        text = { Text(label, color = c.text) },
        leadingIcon = { Icon(icon, null, tint = c.textMuted, modifier = Modifier.size(20.dp)) },
        onClick = onClick,
    )
}

@Composable
private fun FolderRow(folder: FolderEntity, onClick: () -> Unit, onRemove: () -> Unit) {
    val c = LectorTheme.colors
    var menu by remember { mutableStateOf(false) }
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(c.accentSoft),
                contentAlignment = Alignment.Center,
            ) { Icon(LectorIcons.Folder, null, tint = c.accent, modifier = Modifier.size(22.dp)) }
            Spacer(Modifier.width(14.dp))
            Text(folder.name, Modifier.weight(1f), color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(44.dp)) {
                    Icon(LectorIcons.More, "Opciones de ${folder.name}", tint = c.textMuted, modifier = Modifier.size(20.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    MenuItem("Quitar carpeta", LectorIcons.Remove) { menu = false; onRemove() }
                }
            }
        }
        HorizontalDivider(color = c.line, modifier = Modifier.padding(start = 58.dp))
    }
}

@Composable
private fun AddFolderButton(onClick: () -> Unit) {
    val c = LectorTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, c.line, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(LectorIcons.FolderPlus, null, tint = c.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text("Añadir carpeta", color = c.accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun EmptyState(icon: ImageVector, title: String, text: String) {
    val c = LectorTheme.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(c.surface2), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = c.textMuted, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(title, color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(text, color = c.textMuted, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun PrivacyStamp(modifier: Modifier = Modifier) {
    val c = LectorTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(c.accentSoft)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(LectorIcons.Shield, null, tint = c.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text("Sin anuncios · Sin rastreo · Funciona sin internet", style = MaterialTheme.typography.labelMedium, color = c.text)
    }
}

@Composable
private fun InfoDialog(doc: DocumentEntity, now: Long, onDismiss: () -> Unit) {
    val c = LectorTheme.colors
    val type = when (doc.kind) {
        LibraryRepository.KIND_IMAGE -> "Imagen"
        LibraryRepository.KIND_TEXT -> "Texto"
        LibraryRepository.KIND_OFFICE -> if (DocumentKinds.isSheet(doc.name)) "Hoja de cálculo" else "Documento de texto"
        else -> "PDF"
    }
    val rows = listOfNotNull(
        "Nombre" to doc.name,
        "Tipo" to (doc.mimeType ?: type),
        doc.sizeBytes?.let { "Tamaño" to LibraryFormat.size(it) },
        doc.pageCount.takeIf { it > 0 }?.let { "Páginas" to it.toString() },
        if (doc.kind == LibraryRepository.KIND_PDF && doc.pageCount > 0) "Leído hasta" to "Página ${doc.lastPage + 1}" else null,
        "Abierto" to LibraryFormat.relativeDay(doc.lastOpened, now),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = { Text("Información", color = c.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { (k, v) ->
                    Column {
                        Text(k, color = c.textMuted, fontSize = 12.sp)
                        Text(v, color = c.text, fontSize = 15.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar", color = c.accent) } },
    )
}
