package pe.blesscker.lector.core.sign

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import pe.blesscker.lector.core.annot.Pt
import pe.blesscker.lector.core.annot.PtRect
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Colores de tinta de la firma (mockup: azul y negro). */
enum class InkColor(val argb: Int, val label: String) {
    BLUE(0xFF1F3A93.toInt(), "Azul"),
    BLACK(0xFF1B1C1E.toInt(), "Negro"),
}

/**
 * Pasa los trazos del panel de firma a un PNG transparente recortado a la firma.
 * Las coordenadas de los trazos son píxeles del panel; [strokeWidth] también.
 */
object SignatureInk {
    /** Máximo del lado largo del PNG: suficiente para imprimir la firma nítida a unos 6 cm. */
    const val MAX_SIDE = 1400

    data class Layout(val crop: PtRect, val scale: Float, val widthPx: Int, val heightPx: Int)

    /** true si hay algo que se pueda guardar (no un toque suelto). */
    fun hasInk(strokes: List<List<Pt>>, minSize: Float): Boolean {
        val b = PtRect.bounds(strokes.flatten()) ?: return false
        return max(b.width, b.height) >= minSize
    }

    /** Recorte (bordes de la tinta + medio trazo + un respiro) y escala para que quepa en [MAX_SIDE]. */
    fun layout(strokes: List<List<Pt>>, strokeWidth: Float, upscale: Float = 2f): Layout? {
        val b = PtRect.bounds(strokes.flatten()) ?: return null
        val pad = strokeWidth * 1.5f
        val crop = PtRect(b.left - pad, b.top - pad, b.right + pad, b.bottom + pad)
        val longSide = max(crop.width, crop.height).coerceAtLeast(1f)
        val scale = min(upscale, MAX_SIDE / longSide)
        return Layout(crop, scale, ceil(crop.width * scale).roundToInt().coerceAtLeast(1), ceil(crop.height * scale).roundToInt().coerceAtLeast(1))
    }

    /** Trazo suavizado: curvas por los puntos medios, como se ve mientras se dibuja. */
    fun path(points: List<Pt>, dx: Float = 0f, dy: Float = 0f, s: Float = 1f): Path = Path().apply {
        if (points.isEmpty()) return@apply
        fun x(p: Pt) = (p.x + dx) * s
        fun y(p: Pt) = (p.y + dy) * s
        moveTo(x(points[0]), y(points[0]))
        if (points.size == 1) { lineTo(x(points[0]) + 0.1f, y(points[0])); return@apply }
        for (i in 1 until points.size - 1) {
            val a = points[i]; val b = points[i + 1]
            quadTo(x(a), y(a), (x(a) + x(b)) / 2f, (y(a) + y(b)) / 2f)
        }
        lineTo(x(points.last()), y(points.last()))
    }

    fun render(strokes: List<List<Pt>>, strokeWidth: Float, color: Int): Bitmap? {
        val l = layout(strokes, strokeWidth) ?: return null
        val bmp = Bitmap.createBitmap(l.widthPx, l.heightPx, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth * l.scale
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val canvas = Canvas(bmp)
        strokes.forEach { canvas.drawPath(path(it, -l.crop.left, -l.crop.top, l.scale), paint) }
        return bmp
    }
}
