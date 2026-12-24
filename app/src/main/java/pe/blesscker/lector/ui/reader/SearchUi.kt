package pe.blesscker.lector.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pe.blesscker.lector.core.pdf.SearchMatch
import pe.blesscker.lector.core.pdf.SearchSnippets
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.theme.LectorTheme

/** Barra superior de búsqueda (Busqueda.html): campo, "2 de 9", anterior/siguiente y lista de resultados. */
@Composable
fun SearchBar(
    state: SearchState,
    onQuery: (String) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onShowResults: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LectorTheme.colors
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(modifier.fillMaxWidth().background(c.surface)) {
        Row(
            Modifier.statusBarsPadding().height(56.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) { Icon(LectorIcons.Back, "Cerrar búsqueda", tint = c.text) }
            Box(
                Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp)).background(c.surface2).padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (state.query.isEmpty()) Text("Buscar en el documento", color = c.textMuted, fontSize = 15.sp)
                BasicTextField(
                    value = state.query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = TextStyle(color = c.text, fontSize = 15.sp),
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus(); onNext() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("search_field"),
                )
            }
            Spacer(Modifier.width(6.dp))
            when {
                state.searching -> CircularProgressIndicator(Modifier.size(20.dp).padding(2.dp), color = c.accent, strokeWidth = 2.dp)
                state.done -> Box(
                    Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = state.results.isNotEmpty(), onClick = onShowResults)
                        .padding(horizontal = 6.dp, vertical = 10.dp),
                ) {
                    Text(
                        if (state.results.isEmpty()) "0" else "${state.current + 1} de ${state.results.size}",
                        color = if (state.results.isEmpty()) c.guide else c.text,
                        fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.testTag("search_counter"),
                    )
                }
            }
            IconButton(onClick = onPrev, enabled = state.results.isNotEmpty()) {
                Icon(LectorIcons.ChevronUp, "Anterior", tint = if (state.results.isNotEmpty()) c.text else c.line)
            }
            IconButton(onClick = onNext, enabled = state.results.isNotEmpty()) {
                Icon(LectorIcons.ChevronDown, "Siguiente", tint = if (state.results.isNotEmpty()) c.text else c.line)
            }
        }
        val message = when {
            state.noText -> "Este PDF parece un escaneo (fotos de páginas): no tiene texto para buscar."
            state.done && state.results.isEmpty() -> "No se encontró «${state.query.trim()}»."
            else -> null
        }
        if (message != null) {
            Text(message, color = c.textMuted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        } else if (state.results.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onShowResults).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(SearchSnippets.summary(state.results.size, state.pagesWithResults), color = c.textMuted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Icon(LectorIcons.ListIcon, null, tint = c.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Ver todos", color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        HorizontalDivider(color = c.line)
    }
}

/** Hoja con todos los resultados: "pág. 35" y el fragmento con la coincidencia en negrita. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchResultsSheet(state: SearchState, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val c = LectorTheme.colors
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = c.surface) {
        Text(
            SearchSnippets.summary(state.results.size, state.pagesWithResults),
            color = c.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        val list = rememberLazyListState(initialFirstVisibleItemIndex = state.current.coerceAtLeast(0))
        LazyColumn(state = list, contentPadding = PaddingValues(bottom = 16.dp), modifier = Modifier.navigationBarsPadding()) {
            itemsIndexed(state.results) { i, m -> ResultRow(m, i == state.current) { onPick(i) } }
        }
    }
}

@Composable
private fun ResultRow(m: SearchMatch, current: Boolean, onClick: () -> Unit) {
    val c = LectorTheme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .then(if (current) Modifier.background(c.accentSoft) else Modifier)
            .clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text("pág. ${m.page + 1}", color = if (current) c.accent else c.textMuted, fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.width(64.dp))
        val text = buildAnnotatedString {
            append("«")
            append(m.snippet.before)
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = c.text, background = c.accentSoft)) { append(m.snippet.match) }
            append(m.snippet.after)
            append("»")
        }
        Text(text, color = c.textMuted, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}
