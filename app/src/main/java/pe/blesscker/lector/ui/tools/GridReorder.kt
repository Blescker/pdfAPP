package pe.blesscker.lector.ui.tools

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.zIndex

/**
 * Reordenar arrastrando en una cuadrícula perezosa: mantener pulsado un elemento, moverlo, y los
 * demás se corren. Cerca del borde la lista se desplaza sola.
 */
class GridReorderState internal constructor(
    val grid: LazyGridState,
    private val onMove: (from: Int, to: Int) -> Unit,
    private val onStart: () -> Unit,
) {
    var dragging by mutableStateOf<Int?>(null)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    internal var autoScroll by mutableFloatStateOf(0f)

    private fun info(index: Int): LazyGridItemInfo? = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }

    /**
     * [pointer] viene en coordenadas de la cuadrícula; las posiciones de los elementos empiezan
     * después del relleno superior. La cuadrícula no debe tener relleno horizontal en
     * contentPadding (ponlo con Modifier.padding).
     */
    internal fun start(pointer: Offset) {
        val at = pointer + Offset(0f, grid.layoutInfo.viewportStartOffset.toFloat())
        val hit = grid.layoutInfo.visibleItemsInfo.firstOrNull { item ->
            val o = item.offset
            at.x >= o.x && at.x < o.x + item.size.width && at.y >= o.y && at.y < o.y + item.size.height
        } ?: return
        dragging = hit.index
        offset = Offset.Zero
        onStart()
    }

    internal fun drag(delta: Offset) {
        val index = dragging ?: return
        offset += delta
        settle(index)
    }

    /** Si el centro del arrastrado cayó sobre otro elemento, los cambia de lugar. */
    private fun settle(index: Int) {
        val current = info(index) ?: return
        val center = current.offset.toOffset() + Offset(current.size.width / 2f, current.size.height / 2f) + offset
        val target = grid.layoutInfo.visibleItemsInfo.firstOrNull { item ->
            item.index != index &&
                center.x >= item.offset.x && center.x < item.offset.x + item.size.width &&
                center.y >= item.offset.y && center.y < item.offset.y + item.size.height
        }
        if (target != null) {
            onMove(index, target.index)
            offset += current.offset.toOffset() - target.offset.toOffset()
            dragging = target.index
        }
        // Desplazamiento automático cerca de los bordes.
        val vp = grid.layoutInfo
        val edge = 72f
        autoScroll = when {
            center.y < vp.viewportStartOffset + edge -> -14f
            center.y > vp.viewportEndOffset - edge -> 14f
            else -> 0f
        }
    }

    internal suspend fun scrollStep() {
        val index = dragging ?: return
        if (autoScroll == 0f) return
        val used = grid.scrollBy(autoScroll)
        // El elemento se movió con el contenido: se compensa para que siga bajo el dedo.
        offset += Offset(0f, used)
        settle(index)
    }

    internal fun end() {
        dragging = null
        offset = Offset.Zero
        autoScroll = 0f
    }
}

@Composable
fun rememberGridReorder(grid: LazyGridState, onMove: (from: Int, to: Int) -> Unit): GridReorderState {
    val haptic = LocalHapticFeedback.current
    val move by rememberUpdatedState(onMove)
    val state = remember(grid) {
        GridReorderState(grid, { a, b -> move(a, b) }, { haptic.performHapticFeedback(HapticFeedbackType.LongPress) })
    }
    LaunchedEffect(state, state.dragging != null) {
        while (state.dragging != null) {
            withFrameNanos { }
            state.scrollStep()
        }
    }
    return state
}

/** Va en la cuadrícula: reconoce el gesto de mantener pulsado y arrastrar. */
fun Modifier.reorderGestures(state: GridReorderState, enabled: Boolean = true): Modifier =
    if (!enabled) this else pointerInput(state) {
        detectDragGesturesAfterLongPress(
            onDragStart = state::start,
            onDrag = { change, delta -> change.consume(); state.drag(delta) },
            onDragEnd = state::end,
            onDragCancel = state::end,
        )
    }

/** Va en cada elemento: el arrastrado sigue al dedo y queda por encima de los demás. */
fun Modifier.reorderItem(state: GridReorderState, index: Int): Modifier =
    if (state.dragging == index) {
        zIndex(1f).graphicsLayer {
            translationX = state.offset.x
            translationY = state.offset.y
            scaleX = 1.04f
            scaleY = 1.04f
            shadowElevation = 12f
        }
    } else this
