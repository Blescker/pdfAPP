package pe.blesscker.lector.core.pdf.androidx

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.ColorDrawable
import android.graphics.Paint
import android.graphics.RectF
import android.util.SparseArray
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import androidx.compose.runtime.Composable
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
import androidx.pdf.Highlight
import androidx.pdf.PdfPoint
import androidx.pdf.PdfRect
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

    // Valores ya aplicados, para no reconfigurar el visor en cada recomposición.
    var appliedColor: PageColor? = null
    var appliedSpacing = -1
    var appliedPadTop = -1
    var appliedPadBottom = -1

    /**
     * androidx.pdf vuelve a "mostrar al desplazar" al engancharse a la ventana (initAccessibility) y crea un
     * desplazador nuevo al cargar o cambiar de tamaño. Antes de cada dibujo se vuelve a ocultar si cambió.
     */
    private var hiddenScroller: Any? = null

    @SuppressLint("RestrictedApi")
    override fun onDraw(canvas: android.graphics.Canvas) {
        val scroller = fastScroller
        if (fastScrollVisibility != PdfView.FastScrollVisibility.ALWAYS_HIDE || scroller !== hiddenScroller) {
            hideFastScroller()
            hiddenScroller = scroller
        }
        super.onDraw(canvas)
    }

    val visibleTop get() = paddingTop.toFloat()
    val visibleBottom get() = (height - paddingBottom).toFloat()
    val visibleCenterY get() = (visibleTop + visibleBottom) / 2f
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

    /** Lleva a un punto de la página (en puntos PDF), por ejemplo un resultado de búsqueda. */
    fun goToPoint(page: Int, x: Float, y: Float) {
        val v = view ?: return
        if (page !in 0 until pageCount) return
        v.scrollToPosition(PdfPoint(page, x, y))
    }

    /** Marca rectángulos sobre las páginas (resultados de búsqueda). Lista vacía = quitar marcas. */
    fun setHighlights(marks: List<PageMark>) {
        pendingMarks = marks
        view?.applyMarks(marks)
    }

    internal var pendingMarks: List<PageMark> = emptyList()

    /** Posición actual para guardarla, o null si aún no hay nada en pantalla. */
    fun snapshot(): ReadingPosition? {
        val v = view ?: return null
        if (v.width == 0 || pageCount == 0) return null
        val page = ViewportMath.currentPage(lastSlots, v.visibleTop, v.visibleBottom) ?: return null
        val rect = lastRects[page] ?: return null
        val center = v.viewToPdfPoint(v.width / 2f, v.visibleCenterY)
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
        else ViewportMath.fitPageZoom(vw, vh, wPt, hPt) * 0.97f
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
 * @param contentPaddingTopPx / [contentPaddingBottomPx] espacio de las barras: la página se
 *   acomoda entre ellas y al desplazar pasa por detrás.
 * @param initialPosition dónde abrir (última posición guardada), o null para empezar arriba.
 * @param onPosition se llama cuando cambia la vista; quien llama decide cuándo guardar.
 */
@Composable
fun PdfPages(
    doc: PdfDoc,
    controller: PdfPagesController,
    scrollMode: ScrollMode,
    pageColor: PageColor,
    initialPosition: ReadingPosition?,
    contentPaddingTopPx: Int,
    contentPaddingBottomPx: Int,
    onTap: () -> Unit,
    onPageChanged: (Int) -> Unit,
    onPosition: (ReadingPosition) -> Unit,
    modifier: Modifier = Modifier,
) {
    val androidxDoc = doc as AndroidxPdfDoc
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnPage by rememberUpdatedState(onPageChanged)
    val currentOnPosition by rememberUpdatedState(onPosition)
    val density = LocalDensity.current
    val spacingPx = with(density) { 8.dp.roundToPx() }
    val pageModeSpacingPx = with(density) { 24.dp.roundToPx() }
    val sidePx = with(density) { 6.dp.roundToPx() }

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
                clipToPadding = false
                // Una hoja más corta que la pantalla queda centrada, no pegada arriba.
                verticalAlignment = PdfView.VERTICAL_ALIGNMENT_CENTER
                hideFastScroller()
                setPadding(sidePx, contentPaddingTopPx, sidePx, contentPaddingBottomPx)
                appliedPadTop = contentPaddingTopPx
                appliedPadBottom = contentPaddingBottomPx
                // Invisible hasta que la primera página esté pintada y en su sitio: sin saltos.
                alpha = 0f
                controller.view = this
                controller.pageCount = doc.pageCount
                controller.mode = scrollMode

                var gestureStartPage = 0
                var gestureStartScrollY = 0
                var snapping = false
                var restored = initialPosition == null

                fun reveal() {
                    if (alpha < 1f) animate().alpha(1f).setDuration(160).start()
                }

                addOnViewportChangedListener(object : PdfView.OnViewportChangedListener {
                    override fun onViewportChanged(
                        firstVisiblePage: Int,
                        visiblePagesCount: Int,
                        pageLocations: SparseArray<RectF>,
                        zoomLevel: Float,
                    ) {
                        val slots = ArrayList<PageSlot>(pageLocations.size())
                        for (i in 0 until pageLocations.size()) {
                            val r = pageLocations.valueAt(i)
                            val page = pageLocations.keyAt(i)
                            slots += PageSlot(page, r.top, r.bottom)
                            val saved = controller.lastRects[page]
                            if (saved == null) controller.lastRects[page] = RectF(r) else saved.set(r)
                        }
                        // Solo guardamos las páginas visibles.
                        if (controller.lastRects.size > slots.size) {
                            controller.lastRects.keys.retainAll(slots.map { it.page }.toSet())
                        }
                        controller.lastSlots = slots
                        ViewportMath.currentPage(slots, visibleTop, visibleBottom)?.let { page ->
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
                                reveal()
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
                                    viewportHeightPx = visibleBottom - visibleTop,
                                    pageCount = doc.pageCount,
                                )
                                val rect = controller.lastRects[target]
                                val centered = rect != null && abs(rect.centerY() - visibleCenterY) < 2f
                                if (!centered) {
                                    snapping = true
                                    scrollToPage(target)
                                }
                            }
                        }
                    }
                })

                addOnFirstContentLoadListener {
                    val p = initialPosition
                    if (p != null && controller.currentPage != p.page) {
                        // La restauración temprana no llegó a tiempo: se repite una vez.
                        scrollTo(p)
                    } else if (p == null && controller.mode == ScrollMode.PAGE) {
                        controller.zoomFor(0, continuous = false)?.let { zoom = it.coerceIn(minZoom, maxZoom) }
                        scrollToPage(0)
                    }
                    restored = true
                    post { reveal() }
                    controller.snapshot()?.let { currentOnPosition(it) }
                }

                pdfDocument = androidxDoc.document
                if (controller.pendingMarks.isNotEmpty()) applyMarks(controller.pendingMarks)
                doOnLayout {
                    val p = initialPosition
                    if (p != null && p.page < doc.pageCount && restoreWidthPt > 0) {
                        val vw = (width - paddingLeft - paddingRight).toFloat()
                        zoom = (p.zoomRelative * vw / restoreWidthPt).coerceIn(minZoom, maxZoom)
                        scrollTo(p)
                    }
                    // Por si el documento tarda: que nunca se quede invisible.
                    postDelayed({ reveal() }, 1200)
                }
            }
        },
        update = { view ->
            controller.applyMode(scrollMode)
            val spacing = if (scrollMode == ScrollMode.PAGE) pageModeSpacingPx else spacingPx
            if (view.appliedSpacing != spacing) {
                view.appliedSpacing = spacing
                view.verticalPageSpacing = spacing
            }
            if (view.appliedPadTop != contentPaddingTopPx || view.appliedPadBottom != contentPaddingBottomPx) {
                view.appliedPadTop = contentPaddingTopPx
                view.appliedPadBottom = contentPaddingBottomPx
                view.setPadding(sidePx, contentPaddingTopPx, sidePx, contentPaddingBottomPx)
            }
            if (view.appliedColor != pageColor) {
                view.appliedColor = pageColor
                view.applyPageColor(pageColor)
            }
        },
        onRelease = { view ->
            view.animate().cancel()
            if (controller.view === view) controller.view = null
        },
    )
}

/** Un rectángulo marcado sobre una página, en puntos PDF. [current] = el resultado activo. */
data class PageMark(val page: Int, val left: Float, val top: Float, val right: Float, val bottom: Float, val current: Boolean)

private fun PdfView.applyMarks(marks: List<PageMark>) {
    setHighlights(
        marks.map {
            Highlight(PdfRect(it.page, it.left, it.top, it.right, it.bottom), if (it.current) 0x80FF8A00.toInt() else 0x55FFD400)
        },
    )
}

private fun PdfView.scrollTo(p: ReadingPosition) {
    if (p.hasPoint) scrollToPosition(PdfPoint(p.page, p.x, p.y)) else scrollToPage(p.page)
}

private fun View.applyPageColor(color: PageColor) {
    val matrix = PageColorMatrices.forColor(color)
    if (matrix == null) {
        setLayerType(View.LAYER_TYPE_NONE, null)
    } else {
        // Capa por hardware con filtro de color: el PDF se pinta normal y la GPU lo recolorea.
        setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) })
    }
}

/**
 * Quita el letrero flotante "1 / 2" y su asa: tapaban el texto y el número ya está en la barra inferior.
 * androidx.pdf 1.0.0-beta01 lo vuelve a encender solo (al engancharse a la ventana y al cargar), así que
 * se apaga de tres formas que no dependen entre sí:
 * 1. visibilidad ALWAYS_HIDE (se repite antes de cada dibujo, ver [LectorPdfView.onDraw]);
 * 2. el asa y el fondo del letrero son transparentes;
 * 3. se apaga el dibujo del desplazador (método interno, por reflexión; regla en proguard-rules.pro).
 * Todo queda aislado aquí, detrás de PdfEngine.
 */
@android.annotation.SuppressLint("RestrictedApi")
private fun PdfView.hideFastScroller() {
    fastScrollVisibility = PdfView.FastScrollVisibility.ALWAYS_HIDE
    fastScrollVerticalThumbDrawable = ColorDrawable(Color.TRANSPARENT)
    fastScrollPageIndicatorBackgroundDrawable = ColorDrawable(Color.TRANSPARENT)
    runCatching {
        PdfView::class.java
            .getMethod("setEnableDefaultFastScrollerRendering\$pdf_viewer", Boolean::class.javaPrimitiveType)
            .invoke(this, false)
    }
}
