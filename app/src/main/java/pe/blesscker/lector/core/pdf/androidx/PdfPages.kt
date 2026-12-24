package pe.blesscker.lector.core.pdf.androidx

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.util.SparseArray
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnLayout
import androidx.pdf.PdfPoint
import androidx.pdf.view.PdfView
import pe.blesscker.lector.core.pdf.PageColor
import pe.blesscker.lector.core.pdf.PageColorMatrices
import pe.blesscker.lector.core.pdf.PageSlot
import pe.blesscker.lector.core.pdf.PdfDoc
import pe.blesscker.lector.core.pdf.ReadingPosition
import pe.blesscker.lector.core.pdf.ScrollMode
import pe.blesscker.lector.core.pdf.ViewportMath
import kotlin.math.abs

/** PdfView de Jetpack con detección de toque simple (para la pantalla completa). */
@SuppressLint("ViewConstructor")
internal class LectorPdfView(context: Context, onSingleTap: () -> Unit) : PdfView(context) {
    private val tapDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            onSingleTap()
            return false
        }
    })

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent?): Boolean {
        if (event != null) tapDetector.onTouchEvent(event)
        return super.onTouchEvent(event)
    }
}

/**
 * Lo que la pantalla del lector puede pedirle al visor. Se crea con [rememberPdfPagesController].
 */
class PdfPagesController internal constructor() {
    internal var view: LectorPdfView? = null
    internal var mode: ScrollMode = ScrollMode.CONTINUOUS
    internal var pageCount: Int = 0

    /** Página que más se ve (0..n-1). */
    var currentPage by mutableIntStateOf(0)
        internal set

    fun goToPage(page: Int) {
        val v = view ?: return
        if (pageCount == 0) return
        v.scrollToPage(page.coerceIn(0, pageCount - 1))
    }

    /** Posición actual para guardarla, o null si aún no hay nada en pantalla. */
    fun snapshot(): ReadingPosition? {
        val v = view ?: return null
        if (v.width == 0 || pageCount == 0) return null
        val slots = lastSlots
        val page = ViewportMath.currentPage(slots, v.height.toFloat()) ?: return null
        val rect = lastRects[page] ?: return null
        val center = v.viewToPdfPoint(v.width / 2f, v.height / 2f)
        val viewportW = (v.width - v.paddingLeft - v.paddingRight).toFloat()
        val rel = if (viewportW > 0) rect.width() / viewportW else 1f
        return if (center != null && center.pageNum == page) {
            ReadingPosition(page, center.x, center.y, rel)
        } else {
            ReadingPosition(page, zoomRelative = rel)
        }
    }

    internal var lastSlots: List<PageSlot> = emptyList()
    internal val lastRects = HashMap<Int, RectF>()

    /** Zoom que pone la página [page] al ancho ([continuous]) o entera a la vista. */
    internal fun zoomFor(page: Int, continuous: Boolean): Float? {
        val v = view ?: return null
        val rect = lastRects[page] ?: return null
        val z = v.zoom
        if (z <= 0f) return null
        val wPt = rect.width() / z
        val hPt = rect.height() / z
        val vw = (v.width - v.paddingLeft - v.paddingRight).toFloat()
        val vh = (v.height - v.paddingTop - v.paddingBottom).toFloat()
        return if (continuous) ViewportMath.fitWidthZoom(vw, wPt)
        else ViewportMath.fitPageZoom(vw, vh, wPt, hPt) * 0.98f
    }

    internal fun applyMode(newMode: ScrollMode) {
        val changed = mode != newMode
        mode = newMode
        val v = view ?: return
        if (!changed || lastRects.isEmpty()) return
        val page = currentPage
        zoomFor(page, continuous = newMode == ScrollMode.CONTINUOUS)?.let { v.zoom = it.coerceIn(v.minZoom, v.maxZoom) }
        v.scrollToPage(page)
    }
}

@Composable
fun rememberPdfPagesController(): PdfPagesController = remember { PdfPagesController() }

/**
 * Las páginas del PDF. Recibe un [PdfDoc] del [AndroidxPdfEngine].
 *
 * @param initialPosition dónde abrir (última posición guardada), o null para empezar arriba.
 * @param onPosition se llama cada vez que cambia la vista; el que llama decide cuándo guardar.
 */
@Composable
fun PdfPages(
    doc: PdfDoc,
    controller: PdfPagesController,
    scrollMode: ScrollMode,
    pageColor: PageColor,
    initialPosition: ReadingPosition?,
    onTap: () -> Unit,
    onPageChanged: (Int) -> Unit,
    onPosition: (ReadingPosition) -> Unit,
    modifier: Modifier = Modifier,
) {
    val androidxDoc = doc as AndroidxPdfDoc
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnPage by rememberUpdatedState(onPageChanged)
    val currentOnPosition by rememberUpdatedState(onPosition)
    val spacingPx = with(LocalDensity.current) { 8.dp.roundToPx() }
    val pageModeSpacingPx = with(LocalDensity.current) { 24.dp.roundToPx() }

    // Tamaño de la página guardada, para fijar el zoom antes de pintar y evitar un salto.
    var restoreWidthPt by remember(doc) { mutableIntStateOf(0) }
    LaunchedEffect(doc, initialPosition) {
        val p = initialPosition ?: return@LaunchedEffect
        if (p.page < doc.pageCount) {
            restoreWidthPt = runCatching { doc.pageSize(p.page).widthPt }.getOrDefault(0).coerceAtLeast(1)
        }
    }
    val ready = initialPosition == null || initialPosition.page >= doc.pageCount || restoreWidthPt > 0

    if (!ready) return

    AndroidView(
        modifier = modifier,
        factory = { context ->
            LectorPdfView(context) { currentOnTap() }.apply {
                // La posición la guardamos nosotros (por documento); evitamos que PdfView pelee.
                isSaveEnabled = false
                verticalAlignment = PdfView.VERTICAL_ALIGNMENT_TOP
                controller.view = this
                controller.pageCount = doc.pageCount

                var gestureStartPage = 0
                var gestureStartScrollY = 0
                var snapping = false
                var restored = initialPosition == null

                addOnViewportChangedListener(object : PdfView.OnViewportChangedListener {
                    override fun onViewportChanged(
                        firstVisiblePage: Int,
                        visiblePagesCount: Int,
                        pageLocations: SparseArray<RectF>,
                        zoomLevel: Float,
                    ) {
                        val slots = ArrayList<PageSlot>(pageLocations.size())
                        controller.lastRects.clear()
                        for (i in 0 until pageLocations.size()) {
                            val r = pageLocations.valueAt(i)
                            val page = pageLocations.keyAt(i)
                            slots += PageSlot(page, r.top, r.bottom)
                            controller.lastRects[page] = RectF(r)
                        }
                        controller.lastSlots = slots
                        ViewportMath.currentPage(slots, height.toFloat())?.let { page ->
                            if (page != controller.currentPage) {
                                controller.currentPage = page
                                currentOnPage(page)
                            }
                        }
                        if (restored) controller.snapshot()?.let { currentOnPosition(it) }
                    }
                })

                addOnGestureStateChangedListener(object : PdfView.OnGestureStateChangedListener {
                    override fun onGestureStateChanged(newState: Int) {
                        when (newState) {
                            PdfView.GESTURE_STATE_INTERACTING -> {
                                restored = true
                                gestureStartPage = controller.currentPage
                                gestureStartScrollY = scrollY
                            }
                            PdfView.GESTURE_STATE_IDLE -> {
                                if (controller.mode != ScrollMode.PAGE) return
                                if (snapping) { snapping = false; return }
                                val fit = controller.zoomFor(controller.currentPage, continuous = false) ?: return
                                // Si el usuario hizo zoom para leer un detalle, no lo movemos.
                                if (zoom > fit * 1.15f) return
                                val target = ViewportMath.snapTarget(
                                    startPage = gestureStartPage,
                                    mostVisiblePage = controller.currentPage,
                                    scrollDeltaPx = (scrollY - gestureStartScrollY).toFloat(),
                                    viewportHeightPx = height.toFloat(),
                                    pageCount = doc.pageCount,
                                )
                                val rect = controller.lastRects[target]
                                val centered = rect != null && abs(rect.centerY() - height / 2f) < 2f
                                if (!centered) {
                                    snapping = true
                                    scrollToPage(target)
                                }
                            }
                        }
                    }
                })

                addOnFirstContentLoadListener {
                    // Comprobación: si la restauración temprana no llegó, se repite una vez.
                    val p = initialPosition
                    if (p != null && abs(controller.currentPage - p.page) > 0) {
                        scrollTo(p)
                    } else if (p == null && controller.mode == ScrollMode.PAGE) {
                        controller.zoomFor(0, continuous = false)?.let { zoom = it.coerceIn(minZoom, maxZoom) }
                        scrollToPage(0)
                    }
                    restored = true
                    controller.snapshot()?.let { currentOnPosition(it) }
                }

                pdfDocument = androidxDoc.document
                doOnLayout {
                    val p = initialPosition
                    if (p != null && p.page < doc.pageCount && restoreWidthPt > 0) {
                        val vw = (width - paddingLeft - paddingRight).toFloat()
                        zoom = (p.zoomRelative * vw / restoreWidthPt).coerceIn(minZoom, maxZoom)
                        scrollTo(p)
                    }
                }
            }
        },
        update = { view ->
            controller.applyMode(scrollMode)
            view.verticalPageSpacing = if (scrollMode == ScrollMode.PAGE) pageModeSpacingPx else spacingPx
            view.applyPageColor(pageColor)
        },
        onRelease = { view ->
            if (controller.view === view) controller.view = null
        },
    )

    DisposableEffect(controller) {
        onDispose { controller.view = null }
    }
}

private fun PdfView.scrollTo(p: ReadingPosition) {
    if (p.hasPoint) scrollToPosition(PdfPoint(p.page, p.x, p.y)) else scrollToPage(p.page)
}

private fun View.applyPageColor(color: PageColor) {
    val wanted = color.name
    if (tag == wanted) return
    tag = wanted
    val matrix = PageColorMatrices.forColor(color)
    if (matrix == null) {
        setLayerType(View.LAYER_TYPE_NONE, null)
    } else {
        // Capa por hardware con filtro de color: el PDF se pinta normal y la GPU lo recolorea.
        setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) })
    }
}
