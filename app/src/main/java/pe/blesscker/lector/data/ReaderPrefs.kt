package pe.blesscker.lector.data

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import pe.blesscker.lector.core.pdf.PageColor
import pe.blesscker.lector.core.pdf.ReadingPosition
import pe.blesscker.lector.core.pdf.ScrollMode
import java.security.MessageDigest

/** Tema de la app (no del PDF). */
enum class AppTheme { SYSTEM, LIGHT, DARK }

private val Context.readerStore: DataStore<Preferences> by preferencesDataStore(name = "lector")

/**
 * Preferencias del lector y última posición de cada documento. Todo queda en el teléfono
 * (regla 4). La clave del documento es un hash del URI, no el nombre del archivo.
 */
class ReaderPrefs(private val context: Context) {
    private val store get() = context.readerStore

    val pageColor: Flow<PageColor> = store.data.map { prefs ->
        prefs[PAGE_COLOR]?.let { runCatching { PageColor.valueOf(it) }.getOrNull() } ?: PageColor.NORMAL
    }

    val scrollMode: Flow<ScrollMode> = store.data.map { prefs ->
        prefs[SCROLL_MODE]?.let { runCatching { ScrollMode.valueOf(it) }.getOrNull() } ?: ScrollMode.CONTINUOUS
    }

    val appTheme: Flow<AppTheme> = store.data.map { prefs ->
        prefs[APP_THEME]?.let { runCatching { AppTheme.valueOf(it) }.getOrNull() } ?: AppTheme.SYSTEM
    }

    val keepScreenOn: Flow<Boolean> = store.data.map { it[KEEP_SCREEN_ON] ?: false }

    suspend fun setKeepScreenOn(on: Boolean) = store.edit { it[KEEP_SCREEN_ON] = on }

    suspend fun setAppTheme(theme: AppTheme) = store.edit { it[APP_THEME] = theme.name }

    suspend fun setPageColor(color: PageColor) = store.edit { it[PAGE_COLOR] = color.name }

    suspend fun setScrollMode(mode: ScrollMode) = store.edit { it[SCROLL_MODE] = mode.name }

    suspend fun position(uri: Uri): ReadingPosition? =
        ReadingPosition.decode(store.data.first()[positionKey(uri)])

    suspend fun savePosition(uri: Uri, position: ReadingPosition) =
        store.edit { it[positionKey(uri)] = position.encode() }

    private fun positionKey(uri: Uri) = stringPreferencesKey("pos_" + documentKey(uri.toString()))

    companion object {
        private val PAGE_COLOR = stringPreferencesKey("page_color")
        private val SCROLL_MODE = stringPreferencesKey("scroll_mode")
        private val APP_THEME = stringPreferencesKey("app_theme")
        private val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")

        fun documentKey(uri: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray())
            return digest.take(12).joinToString("") { "%02x".format(it) }
        }
    }
}
