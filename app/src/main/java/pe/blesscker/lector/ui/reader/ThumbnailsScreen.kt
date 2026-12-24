package pe.blesscker.lector.ui.reader

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pe.blesscker.lector.core.pdf.PageColor
import pe.blesscker.lector.core.pdf.PageColorMatrices
import pe.blesscker.lector.ui.components.LectorTopBar
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.theme.LectorTheme

/** Cuadrícula de miniaturas para saltar a una página. */
@Composable
fun ThumbnailsScreen(
    pageCount: Int,
    currentPage: Int,
    pageColor: PageColor,
    cache: ThumbnailCache,
    onPick: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val c = LectorTheme.colors
    BackHandler(onBack = onClose)
    val grid = rememberLazyGridState(initialFirstVisibleItemIndex = (currentPage - 3).coerceAtLeast(0))
    val filter = remember(pageColor) {
        PageColorMatrices.forColor(pageColor)?.let { ColorFilter.colorMatrix(ColorMatrix(it)) }
    }
    Column(Modifier.fillMaxSize().background(c.bg)) {
        LectorTopBar(title = "Miniaturas", subtitle = "Página ${currentPage + 1} de $pageCount", onBack = onClose) {
            IconButton(onClick = onClose) { Icon(LectorIcons.Close, "Cerrar", tint = c.text) }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            state = grid,
            contentPadding = PaddingValues(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.weight(1f).navigationBarsPadding(),
        ) {
            items(pageCount, key = { it }) { page ->
                Thumb(page, page == currentPage, cache, filter) { onPick(page) }
            }
        }
    }
}

@Composable
private fun Thumb(page: Int, current: Boolean, cache: ThumbnailCache, filter: ColorFilter?, onClick: () -> Unit) {
    val c = LectorTheme.colors
    val bitmap by produceState<Bitmap?>(cache.peek(page), page) { value = cache.get(page) }
    val shape = RoundedCornerShape(8.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
        val ratio = bitmap?.let { it.width.toFloat() / it.height } ?: 0.707f
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(shape)
                .background(if (bitmap == null) c.surface2 else androidx.compose.ui.graphics.Color.White)
                .border(if (current) 3.dp else 1.dp, if (current) c.accent else c.line, shape),
        ) {
            bitmap?.let {
                Image(
                    it.asImageBitmap(), contentDescription = "Página ${page + 1}",
                    contentScale = ContentScale.Fit, colorFilter = filter,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "${page + 1}",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (current) FontWeight.Bold else FontWeight.Medium),
            color = if (current) c.accent else c.textMuted,
        )
    }
}
