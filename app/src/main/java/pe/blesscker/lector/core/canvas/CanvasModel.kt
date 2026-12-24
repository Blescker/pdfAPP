package pe.blesscker.lector.core.canvas

import pe.blesscker.lector.core.annot.Pt
import pe.blesscker.lector.core.annot.PtRect
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Modelo del lienzo "Imagen a PDF". Todo en milímetros sobre la hoja, origen arriba a la izquierda,
 * ángulos en grados en sentido horario (como se ve en pantalla). Sin Android: se prueba en JVM.
 */
enum class Paper(val label: String, val shortMm: Float, val longMm: Float) {
    A4("A4", 210f, 297f),
    LETTER("Carta", 215.9f, 279.4f),
    /** La hoja toma la forma de la primera imagen de la página (lado largo de un A4). */
    FIT("Ajustar a imagen", 210f, 297f),
}

data class Sheet(val paper: Paper = Paper.A4, val landscape: Boolean = false, val marginMm: Float = 10f) {
    /** En "Ajustar a imagen" la imagen llega al borde: no hay margen. */
    val effectiveMargin: Float get() = if (paper == Paper.FIT) 0f else marginMm
}

/** Recorte normalizado (0..1) sobre la imagen original, sin girar. */
data class Crop(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    companion object {
        val FULL = Crop(0f, 0f, 1f, 1f)
        const val MIN = 0.05f
    }
}

/**
 * Una imagen en la hoja. [cx],[cy] es el centro; [width]×[height] el tamaño del marco sin girar;
 * [angle] el giro alrededor del centro. [pixelWidth]×[pixelHeight] es la imagen original ya
 * enderezada (EXIF aplicado).
 */
data class CanvasItem(
    val id: Long,
    val source: String,
    val pixelWidth: Int,
    val pixelHeight: Int,
    val cx: Float,
    val cy: Float,
    val width: Float,
    val height: Float,
    val angle: Float = 0f,
    val crop: Crop = Crop.FULL,
) {
    /** Ancho / alto de lo que se ve (con el recorte, sin el giro). */
    val aspect: Float get() = (pixelWidth * crop.width) / (pixelHeight * crop.height).coerceAtLeast(0.0001f)
}

/** [key] identifica la página en la tira aunque se reordene. */
data class CanvasPage(val items: List<CanvasItem> = emptyList(), val key: Long = 0)

data class SizeMm(val width: Float, val height: Float)

enum class Corner(val sx: Int, val sy: Int) { TOP_LEFT(-1, -1), TOP_RIGHT(1, -1), BOTTOM_RIGHT(1, 1), BOTTOM_LEFT(-1, 1) }

enum class Edge(val sx: Int, val sy: Int) { LEFT(-1, 0), RIGHT(1, 0), TOP(0, -1), BOTTOM(0, 1) }

/** Resultado de girar con el asa: el ángulo y si quedó pegado a 0/90/180/270. */
data class AngleSnap(val angle: Float, val snapped: Boolean)

object CanvasLayout {
    const val MM_PER_PT = 25.4f / 72f
    const val ANGLE_SNAP = 5f
    /** Lado mínimo de una imagen, para que no desaparezca al achicarla. */
    const val MIN_SIDE_MM = 5f

    fun normalizeAngle(a: Float): Float = ((a % 360f) + 360f) % 360f

    /** Si el ángulo está a ±[tolerance] de 0/90/180/270, se pega ahí. */
    fun snapAngle(angle: Float, tolerance: Float = ANGLE_SNAP): AngleSnap {
        val a = normalizeAngle(angle)
        val nearest = (a / 90f).roundToInt() * 90f
        return if (abs(a - nearest) <= tolerance) AngleSnap(normalizeAngle(nearest), true) else AngleSnap(a, false)
    }

    fun isRightAngle(angle: Float): Boolean = normalizeAngle(angle).let { abs(it - (it / 90f).roundToInt() * 90f) < 0.01f }

    /** Tamaño de la hoja para una página. */
    fun pageSize(sheet: Sheet, page: CanvasPage): SizeMm {
        if (sheet.paper == Paper.FIT) {
            val first = page.items.firstOrNull() ?: return SizeMm(Paper.A4.shortMm, Paper.A4.longMm)
            val b = rotatedSize(first.aspect, 1f, first.angle)
            val k = Paper.FIT.longMm / max(b.width, b.height)
            return SizeMm(b.width * k, b.height * k)
        }
        return if (sheet.landscape) SizeMm(sheet.paper.longMm, sheet.paper.shortMm) else SizeMm(sheet.paper.shortMm, sheet.paper.longMm)
    }

    /** Ancho y alto de la caja que ocupa un rectángulo [w]×[h] girado [angle]. */
    fun rotatedSize(w: Float, h: Float, angle: Float): SizeMm {
        val r = Math.toRadians(angle.toDouble())
        val c = abs(cos(r)).toFloat(); val s = abs(sin(r)).toFloat()
        return SizeMm(w * c + h * s, w * s + h * c)
    }

    /** Caja (sin girar) que contiene a la imagen girada. Es lo que usan las guías. */
    fun bounds(item: CanvasItem): PtRect {
        val b = rotatedSize(item.width, item.height, item.angle)
        return PtRect(item.cx - b.width / 2f, item.cy - b.height / 2f, item.cx + b.width / 2f, item.cy + b.height / 2f)
    }

    /** Una imagen nueva: lo más grande posible dentro de los márgenes, centrada, sin deformar. */
    fun place(id: Long, source: String, pixelWidth: Int, pixelHeight: Int, page: SizeMm, sheet: Sheet): CanvasItem {
        val base = CanvasItem(id, source, pixelWidth.coerceAtLeast(1), pixelHeight.coerceAtLeast(1), page.width / 2f, page.height / 2f, 1f, 1f)
        return fitInside(base, page, sheet.effectiveMargin)
    }

    /** Cabe entera dentro de la hoja menos el margen; conserva el giro. */
    fun fitInside(item: CanvasItem, page: SizeMm, margin: Float): CanvasItem {
        val boxW = (page.width - 2 * margin).coerceAtLeast(MIN_SIDE_MM)
        val boxH = (page.height - 2 * margin).coerceAtLeast(MIN_SIDE_MM)
        val unit = rotatedSize(item.aspect, 1f, item.angle)
        val k = min(boxW / unit.width, boxH / unit.height)
        return item.copy(cx = page.width / 2f, cy = page.height / 2f, width = item.aspect * k, height = k)
    }

    /** "Llenar hoja": cubre la hoja entera sin deformar; lo que sobra queda fuera y no se imprime. */
    fun fillSheet(item: CanvasItem, page: SizeMm): CanvasItem {
        val unit = rotatedSize(item.aspect, 1f, item.angle)
        val k = max(page.width / unit.width, page.height / unit.height)
        return item.copy(cx = page.width / 2f, cy = page.height / 2f, width = item.aspect * k, height = k)
    }

    fun center(item: CanvasItem, page: SizeMm): CanvasItem = item.copy(cx = page.width / 2f, cy = page.height / 2f)

    /** Gira 90° a la derecha desde el ángulo recto más cercano. */
    fun rotate90(item: CanvasItem): CanvasItem =
        item.copy(angle = normalizeAngle((normalizeAngle(item.angle) / 90f).roundToInt() * 90f + 90f))

    /** ¿El punto cae dentro de la imagen girada? */
    fun hit(item: CanvasItem, x: Float, y: Float, slop: Float = 0f): Boolean {
        val (u, v) = toLocal(item, x, y)
        return abs(u) <= item.width / 2f + slop && abs(v) <= item.height / 2f + slop
    }

    /** Posición en la hoja de un punto del marco: (u, v) desde el centro, en los ejes de la imagen. */
    fun toWorld(item: CanvasItem, u: Float, v: Float): Pt {
        val r = Math.toRadians(item.angle.toDouble())
        val c = cos(r).toFloat(); val s = sin(r).toFloat()
        return Pt(item.cx + u * c - v * s, item.cy + u * s + v * c)
    }

    fun toLocal(item: CanvasItem, x: Float, y: Float): Pair<Float, Float> {
        val r = Math.toRadians(item.angle.toDouble())
        val c = cos(r).toFloat(); val s = sin(r).toFloat()
        val dx = x - item.cx; val dy = y - item.cy
        return (dx * c + dy * s) to (-dx * s + dy * c)
    }

    fun corner(item: CanvasItem, c: Corner): Pt = toWorld(item, c.sx * item.width / 2f, c.sy * item.height / 2f)
    fun edge(item: CanvasItem, e: Edge): Pt = toWorld(item, e.sx * item.width / 2f, e.sy * item.height / 2f)

    /** Dónde va el asa de girar: sobre el borde de arriba, a [distance] mm. */
    fun rotateHandle(item: CanvasItem, distance: Float): Pt = toWorld(item, 0f, -item.height / 2f - distance)

    /** Guías de la hoja y de las demás imágenes de la página. */
    fun guides(page: SizeMm, sheet: Sheet, others: List<CanvasItem>): List<SnapGuides.Guide> =
        SnapGuides.sheet(page.width, page.height, sheet.effectiveMargin) + SnapGuides.objects(others.map(::bounds))

    /** Mover: [cx],[cy] es donde el dedo quiere el centro. La caja girada se pega a las guías. */
    fun move(item: CanvasItem, cx: Float, cy: Float, guides: List<SnapGuides.Guide>, threshold: Float): Pair<CanvasItem, SnapGuides.Result> {
        val wanted = item.copy(cx = cx, cy = cy)
        val b = bounds(wanted)
        val r = SnapGuides.snapMove(b, guides, threshold)
        return wanted.copy(cx = cx + (r.rect.left - b.left), cy = cy + (r.rect.top - b.top)) to r
    }

    /**
     * Escalar desde una esquina manteniendo la proporción; la esquina opuesta queda quieta. Con
     * la imagen derecha (0/90/180/270) el borde que se mueve se pega a las guías.
     */
    fun resizeCorner(item: CanvasItem, c: Corner, finger: Pt, guides: List<SnapGuides.Guide>, threshold: Float): Pair<CanvasItem, SnapGuides.Result?> {
        val aspect = item.width / item.height.coerceAtLeast(0.0001f)
        val anchor = toWorld(item, -c.sx * item.width / 2f, -c.sy * item.height / 2f)
        if (isRightAngle(item.angle)) {
            val sideways = (normalizeAngle(item.angle) / 90f).roundToInt() % 2 == 1
            val worldAspect = if (sideways) 1f / aspect else aspect
            val minW = if (sideways) MIN_SIDE_MM else MIN_SIDE_MM * max(1f, aspect)
            val r = SnapGuides.snapResize(anchor, finger, worldAspect, guides, threshold, minW)
            val w = if (sideways) r.rect.height else r.rect.width
            val h = if (sideways) r.rect.width else r.rect.height
            val cx = (r.rect.left + r.rect.right) / 2f
            return item.copy(cx = cx, cy = r.rect.centerY, width = w, height = h) to r
        }
        val (u, v) = toLocalFrom(item, anchor, finger)
        val wantW = u * c.sx
        val wantH = v * c.sy
        val w = maxOf(wantW, wantH * aspect, MIN_SIDE_MM * max(1f, aspect))
        val h = w / aspect
        val mid = toWorldFrom(item, anchor, c.sx * w / 2f, c.sy * h / 2f)
        return item.copy(cx = mid.x, cy = mid.y, width = w, height = h) to null
    }

    /** Estirar desde un lado, sin mantener la proporción (el lado opuesto queda quieto). */
    fun resizeEdge(item: CanvasItem, e: Edge, finger: Pt): CanvasItem {
        val anchor = toWorld(item, -e.sx * item.width / 2f, -e.sy * item.height / 2f)
        val (u, v) = toLocalFrom(item, anchor, finger)
        return if (e.sx != 0) {
            val w = (u * e.sx).coerceAtLeast(MIN_SIDE_MM)
            val mid = toWorldFrom(item, anchor, e.sx * w / 2f, 0f)
            item.copy(cx = mid.x, cy = mid.y, width = w)
        } else {
            val h = (v * e.sy).coerceAtLeast(MIN_SIDE_MM)
            val mid = toWorldFrom(item, anchor, 0f, e.sy * h / 2f)
            item.copy(cx = mid.x, cy = mid.y, height = h)
        }
    }

    /** Ángulo (horario, 0 = arriba) del dedo visto desde el centro de la imagen. */
    fun fingerAngle(item: CanvasItem, finger: Pt): Float =
        Math.toDegrees(atan2((finger.x - item.cx).toDouble(), -(finger.y - item.cy).toDouble())).toFloat()

    /**
     * Recortar sin que lo que queda se mueva en la hoja: la escala (mm por píxel) se mantiene y el
     * centro se corre lo que se corrió el centro del recorte.
     */
    fun applyCrop(item: CanvasItem, crop: Crop): CanvasItem {
        val c = Crop(
            crop.left.coerceIn(0f, 1f - Crop.MIN), crop.top.coerceIn(0f, 1f - Crop.MIN),
            crop.right.coerceIn(Crop.MIN, 1f), crop.bottom.coerceIn(Crop.MIN, 1f),
        ).let { if (it.width < Crop.MIN || it.height < Crop.MIN) item.crop else it }
        val mmPerPxX = item.width / (item.pixelWidth * item.crop.width)
        val mmPerPxY = item.height / (item.pixelHeight * item.crop.height)
        val du = ((c.left + c.right) / 2f - (item.crop.left + item.crop.right) / 2f) * item.pixelWidth * mmPerPxX
        val dv = ((c.top + c.bottom) / 2f - (item.crop.top + item.crop.bottom) / 2f) * item.pixelHeight * mmPerPxY
        val mid = toWorld(item, du, dv)
        return item.copy(
            cx = mid.x, cy = mid.y,
            width = c.width * item.pixelWidth * mmPerPxX,
            height = c.height * item.pixelHeight * mmPerPxY,
            crop = c,
        )
    }

    /** Cambió el tamaño de la hoja: las imágenes conservan su lugar relativo y se achican si no caben. */
    fun resheet(page: CanvasPage, old: SizeMm, new: SizeMm): CanvasPage {
        if (old == new) return page
        val k = min(new.width / old.width, new.height / old.height).coerceAtMost(1f)
        return page.copy(items = page.items.map {
            it.copy(cx = it.cx / old.width * new.width, cy = it.cy / old.height * new.height, width = it.width * k, height = it.height * k)
        })
    }

    /** En "Ajustar a imagen" la primera imagen ocupa la hoja entera. */
    fun normalizeFit(sheet: Sheet, page: CanvasPage): CanvasPage {
        if (sheet.paper != Paper.FIT || page.items.isEmpty()) return page
        val size = pageSize(sheet, page)
        val first = fitInside(page.items.first(), size, 0f)
        return page.copy(items = listOf(first) + page.items.drop(1))
    }

    /**
     * Matriz PDF (a b c d e f) que lleva el cuadrado unidad de la imagen a su lugar en una hoja de
     * [pageHeightMm] de alto, en puntos. En PDF el eje y va hacia arriba y el giro es antihorario.
     */
    fun pdfMatrix(item: CanvasItem, pageHeightMm: Float): FloatArray {
        val w = item.width / MM_PER_PT
        val h = item.height / MM_PER_PT
        val tx = item.cx / MM_PER_PT
        val ty = (pageHeightMm - item.cy) / MM_PER_PT
        val phi = Math.toRadians(-item.angle.toDouble())
        val c = cos(phi).toFloat(); val s = sin(phi).toFloat()
        val a = w * c; val b = w * s
        val cc = -h * s; val d = h * c
        return floatArrayOf(a, b, cc, d, tx - 0.5f * (a + cc), ty - 0.5f * (b + d))
    }

    private fun toLocalFrom(item: CanvasItem, origin: Pt, p: Pt): Pair<Float, Float> {
        val r = Math.toRadians(item.angle.toDouble())
        val c = cos(r).toFloat(); val s = sin(r).toFloat()
        val dx = p.x - origin.x; val dy = p.y - origin.y
        return (dx * c + dy * s) to (-dx * s + dy * c)
    }

    private fun toWorldFrom(item: CanvasItem, origin: Pt, u: Float, v: Float): Pt {
        val r = Math.toRadians(item.angle.toDouble())
        val c = cos(r).toFloat(); val s = sin(r).toFloat()
        return Pt(origin.x + u * c - v * s, origin.y + u * s + v * c)
    }
}

/** Calidad de las imágenes dentro del PDF: puntos por pulgada al tamaño en que quedan en la hoja. */
enum class CanvasQuality(val label: String, val detail: String, val dpi: Int, val jpeg: Int) {
    HIGH("Alta", "300 ppp, para imprimir", 300, 90),
    MEDIUM("Media", "200 ppp, buen equilibrio", 200, 85),
    LOW("Baja", "120 ppp, archivo pequeño", 120, 75),
}

object CanvasExport {
    /**
     * Escala (0..1] a la que decodificar la imagen original para que la parte recortada tenga los
     * píxeles justos para [quality] al tamaño que ocupa en la hoja. Nunca agranda.
     */
    fun decodeScale(item: CanvasItem, quality: CanvasQuality): Float {
        val cropPxW = item.pixelWidth * item.crop.width
        val cropPxH = item.pixelHeight * item.crop.height
        val needW = item.width / 25.4f * quality.dpi
        val needH = item.height / 25.4f * quality.dpi
        return maxOf(needW / cropPxW, needH / cropPxH).coerceIn(0.01f, 1f)
    }
}
