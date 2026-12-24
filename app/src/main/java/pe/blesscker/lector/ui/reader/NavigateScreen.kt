package pe.blesscker.lector.ui.reader

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pe.blesscker.lector.core.pdf.OutlineItem
import pe.blesscker.lector.core.pdf.PageColor
import pe.blesscker.lector.core.pdf.PageColorMatrices
import pe.blesscker.lector.data.library.BookmarkEntity
import pe.blesscker.lector.ui.components.LectorTopBar
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.theme.LectorTheme

enum class NavTab(val label: String) { BOOKMARKS("Marcadores"), OUTLINE("Índice"), THUMBS("Miniaturas") }

/** Panel Navegar (Notas.html): marcadores, índice y miniaturas. Cada toque lleva a su página. */
@Composable
fun NavigateScreen(
    title: String,
    pageCount: Int,
    currentPage: Int,
    pageColor: PageColor,
    initialTab: NavTab,
    bookmarks: List<BookmarkEntity>,
    outline: OutlineState,
    cache: ThumbnailCache?,
    onLoadOutline: () -> Unit,
    onRenameBookmark: (Long, String) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onAddBookmark: () -> Unit,
    onPick: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val c = LectorTheme.colors
    BackHandler(onBack = onClose)
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    LaunchedEffect(tab) { if (tab == NavTab.OUTLINE) onLoadOutline() }

    Column(Modifier.fillMaxSize().background(c.bg)) {
        LectorTopBar(title = "Navegar", subtitle = title, onBack = onClose) {
            IconButton(onClick = onClose) { Icon(LectorIcons.Close, "Cerrar", tint = c.text) }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(12.dp)).background(c.surface2).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            NavTab.entries.forEach { t ->
                val on = t == tab
                Box(
                    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(10.dp))
                        .then(if (on) Modifier.background(c.surface) else Modifier)
                        .clickable { tab = t }
                        .testTag("nav_tab_${t.name.lowercase()}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(t.label, color = if (on) c.text else c.textMuted, fontSize = 14.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium)
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                NavTab.BOOKMARKS -> BookmarksList(bookmarks, currentPage, onPick, onRenameBookmark, onDeleteBookmark, onAddBookmark)
                NavTab.OUTLINE -> OutlineList(outline, currentPage, onPick)
                NavTab.THUMBS -> if (cache != null) ThumbGrid(pageCount, currentPage, pageColor, cache, onPick)
            }
        }
    }
}

@Composable
private fun BookmarksList(
    bookmarks: List<BookmarkEntity>,
    currentPage: Int,
    onPick: (Int) -> Unit,
    onRename: (Long, String) -> Unit,
    onDelete: (Long) -> Unit,
    onAdd: () -> Unit,
) {
    val c = LectorTheme.colors
    var editing by remember { mutableStateOf<BookmarkEntity?>(null) }
    val hasCurrent = bookmarks.any { it.page == currentPage }
    LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(), contentPadding = PaddingValues(16.dp)) {
        if (!hasCurrent) {
            item {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                        .background(c.accentSoft).clickable(onClick = onAdd).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(LectorIcons.Plus, null, tint = c.accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Marcar la página ${currentPage + 1}", color = c.accent, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
        if (bookmarks.isEmpty()) {
            item { Empty("Aún no hay marcadores.\nToca el marcador de arriba mientras lees para guardar una página.") }
        }
        items(bookmarks, key = { it.id }) { b ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onPick(b.page) }.padding(start = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(LectorIcons.BookmarkFilled, null, tint = if (b.page == currentPage) c.accent else c.textMuted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(b.name, color = c.text, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("pág. ${b.page + 1}", color = c.textMuted, fontSize = 13.sp)
                }
                IconButton(onClick = { editing = b }) { Icon(LectorIcons.Edit, "Cambiar nombre", tint = c.textMuted) }
                IconButton(onClick = { onDelete(b.id) }) { Icon(LectorIcons.Close, "Quitar marcador", tint = c.textMuted) }
            }
            HorizontalDivider(color = c.line)
        }
    }
    editing?.let { b ->
        var text by remember(b.id) { mutableStateOf(b.name) }
        AlertDialog(
            onDismissRequest = { editing = null },
            containerColor = c.surface,
            title = { Text("Nombre del marcador", color = c.text) },
            text = { OutlinedTextField(value = text, onValueChange = { text = it.take(120) }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = { onRename(b.id, text); editing = null }, enabled = text.isNotBlank()) { Text("Guardar", color = c.accent) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancelar", color = c.textMuted) } },
        )
    }
}

@Composable
private fun OutlineList(outline: OutlineState, currentPage: Int, onPick: (Int) -> Unit) {
    val c = LectorTheme.colors
    when (outline) {
        OutlineState.Idle, OutlineState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = c.accent)
        }
        is OutlineState.Loaded -> if (outline.items.isEmpty()) {
            Empty("Este PDF no tiene índice.\nUsa las miniaturas o los marcadores para moverte.")
        } else {
            // La entrada activa es la última que empieza en o antes de la página actual.
            val active = outline.items.indexOfLast { it.page <= currentPage }
            LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(outline.items.size) { i -> OutlineRow(outline.items[i], i == active, onPick) }
            }
        }
    }
}

@Composable
private fun OutlineRow(item: OutlineItem, active: Boolean, onPick: (Int) -> Unit) {
    val c = LectorTheme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .then(if (active) Modifier.background(c.accentSoft) else Modifier)
            .clickable { onPick(item.page) }
            .padding(start = 20.dp + (item.level.coerceAtMost(4) * 16).dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            item.title.ifBlank { "Sin título" },
            Modifier.weight(1f).padding(vertical = 10.dp),
            color = if (active) c.accent else c.text,
            fontSize = if (item.level == 0) 15.sp else 14.sp,
            fontWeight = if (item.level == 0) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(12.dp))
        Text("${item.page + 1}", color = c.textMuted, fontSize = 13.sp)
    }
}

@Composable
private fun ThumbGrid(pageCount: Int, currentPage: Int, pageColor: PageColor, cache: ThumbnailCache, onPick: (Int) -> Unit) {
    val grid = rememberLazyGridState(initialFirstVisibleItemIndex = (currentPage - 3).coerceAtLeast(0))
    val filter = remember(pageColor) { PageColorMatrices.forColor(pageColor)?.let { ColorFilter.colorMatrix(ColorMatrix(it)) } }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        state = grid,
        contentPadding = PaddingValues(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
    ) {
        items(pageCount, key = { it }) { page -> Thumb(page, page == currentPage, cache, filter) { onPick(page) } }
    }
}

@Composable
private fun Empty(text: String) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = LectorTheme.colors.textMuted, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
