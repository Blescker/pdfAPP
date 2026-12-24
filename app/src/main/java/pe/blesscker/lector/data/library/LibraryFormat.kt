package pe.blesscker.lector.data.library

import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/** Textos de la biblioteca: "18 págs · 2,1 MB · hoy". Sin Android, para probarlo. */
object LibraryFormat {
    private val es = Locale.forLanguageTag("es")
    private val months = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sept", "oct", "nov", "dic")

    fun relativeDay(timestamp: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val day = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val diff = ChronoUnit.DAYS.between(day, today)
        return when {
            diff <= 0L -> "hoy"
            diff == 1L -> "ayer"
            diff < 7L -> day.dayOfWeek.getDisplayName(TextStyle.FULL, es)
            day.year == today.year -> "${day.dayOfMonth} ${months[day.monthValue - 1]}"
            else -> "${day.dayOfMonth} ${months[day.monthValue - 1]} ${day.year}"
        }
    }

    fun size(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024L * 1024 -> "${(bytes / 1024.0).roundToInt()} KB"
        bytes < 1024L * 1024 * 1024 -> oneDecimal(bytes / (1024.0 * 1024)) + " MB"
        else -> oneDecimal(bytes / (1024.0 * 1024 * 1024)) + " GB"
    }

    private fun oneDecimal(v: Double): String {
        val r = (v * 10).roundToInt() / 10.0
        return if (r >= 100 || r == r.toInt().toDouble()) r.toInt().toString() else r.toString().replace('.', ',')
    }

    fun pages(count: Int): String = if (count == 1) "1 pág" else "$count págs"

    /** Línea de detalles de una fila. */
    fun meta(pageCount: Int, sizeBytes: Long?, lastOpened: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        listOfNotNull(
            pageCount.takeIf { it > 0 }?.let(::pages),
            sizeBytes?.takeIf { it > 0 }?.let(::size),
            relativeDay(lastOpened, now, zone),
        ).joinToString(" · ")

    /** 0..1: página 34 de 120 → 34/120. */
    fun progress(lastPage: Int, pageCount: Int): Float =
        if (pageCount <= 1) 0f else ((lastPage + 1).toFloat() / pageCount).coerceIn(0f, 1f)

    /** "Seguir leyendo": el PDF más reciente que quedó a medias. */
    fun continueReading(recents: List<DocumentEntity>): DocumentEntity? =
        recents.firstOrNull { it.kind == LibraryRepository.KIND_PDF && it.pageCount > 1 && it.lastPage in 1 until it.pageCount - 1 }

    fun matches(name: String, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return fold(name).contains(fold(q))
    }

    /** Sin tildes ni mayúsculas: "resolucion" encuentra "Resolución". */
    private fun fold(s: String): String =
        java.text.Normalizer.normalize(s.lowercase(es), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

}
