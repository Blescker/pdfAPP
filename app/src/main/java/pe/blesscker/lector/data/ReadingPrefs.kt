package pe.blesscker.lector.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ReadingFont(val label: String) { SERIF("Serif"), SANS("Sans") }

/** Fondo del modo lectura. AUTO = blanco con tema claro, negro con tema oscuro. */
enum class ReadingBackground(val label: String) { AUTO("Auto"), WHITE("Blanco"), SEPIA("Sepia"), BLACK("Negro") }

data class ReadingStyle(
    val size: Int = 18,
    val font: ReadingFont = ReadingFont.SERIF,
    val lineHeight: Float = 1.7f,
    val background: ReadingBackground = ReadingBackground.AUTO,
) {
    companion object {
        const val MIN_SIZE = 12
        const val MAX_SIZE = 28
        val LINE_HEIGHTS = listOf(1.4f, 1.7f, 2.0f)
    }
}

data class VoiceSettings(val speed: Float = 1.0f, val voice: String? = null) {
    companion object {
        val SPEEDS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
    }
}

private val Context.readingStore: DataStore<Preferences> by preferencesDataStore(name = "lectura")

/** Preferencias del modo lectura y de la voz. Quedan en el teléfono. */
class ReadingPrefs(private val context: Context) {
    private val store get() = context.readingStore

    val style: Flow<ReadingStyle> = store.data.map { p ->
        ReadingStyle(
            size = (p[SIZE] ?: 18).coerceIn(ReadingStyle.MIN_SIZE, ReadingStyle.MAX_SIZE),
            font = p[FONT]?.let { runCatching { ReadingFont.valueOf(it) }.getOrNull() } ?: ReadingFont.SERIF,
            lineHeight = p[LINE] ?: 1.7f,
            background = p[BG]?.let { runCatching { ReadingBackground.valueOf(it) }.getOrNull() } ?: ReadingBackground.AUTO,
        )
    }

    suspend fun setStyle(s: ReadingStyle) = store.edit {
        it[SIZE] = s.size
        it[FONT] = s.font.name
        it[LINE] = s.lineHeight
        it[BG] = s.background.name
    }

    suspend fun voice(): VoiceSettings = store.data.first().let { p -> VoiceSettings(p[SPEED] ?: 1f, p[VOICE]) }

    suspend fun setVoice(v: VoiceSettings) = store.edit {
        it[SPEED] = v.speed
        if (v.voice == null) it.remove(VOICE) else it[VOICE] = v.voice
    }

    private companion object {
        val SIZE = intPreferencesKey("size")
        val FONT = stringPreferencesKey("font")
        val LINE = floatPreferencesKey("line")
        val BG = stringPreferencesKey("bg")
        val SPEED = floatPreferencesKey("speed")
        val VOICE = stringPreferencesKey("voice")
    }
}
