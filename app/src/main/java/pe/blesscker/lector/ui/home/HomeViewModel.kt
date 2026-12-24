package pe.blesscker.lector.ui.home

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pe.blesscker.lector.core.files.FolderBrowser
import pe.blesscker.lector.data.library.DocumentEntity
import pe.blesscker.lector.data.library.FolderEntity
import pe.blesscker.lector.data.library.LibraryRepository

enum class HomeTab(val label: String) { RECENTS("Recientes"), FAVORITES("Favoritos"), FOLDERS("Carpetas") }

class HomeViewModel(private val library: LibraryRepository, private val folders: FolderBrowser) : ViewModel() {
    val recents: StateFlow<List<DocumentEntity>?> = library.recents.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val favorites: StateFlow<List<DocumentEntity>?> = library.favorites.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val folderList: StateFlow<List<FolderEntity>?> = library.folders.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _tab = MutableStateFlow(HomeTab.RECENTS)
    val tab: StateFlow<HomeTab> = _tab.asStateFlow()
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    fun setTab(t: HomeTab) { _tab.value = t }
    fun setQuery(q: String) { _query.value = q }

    fun toggleFavorite(doc: DocumentEntity) { viewModelScope.launch { library.setFavorite(doc.uri, !doc.favorite) } }
    fun removeFromRecents(doc: DocumentEntity) { viewModelScope.launch { library.removeFromRecents(doc.uri) } }

    fun addFolder(tree: Uri) {
        viewModelScope.launch {
            library.addFolder(tree, folders.displayName(tree))
            _tab.value = HomeTab.FOLDERS
        }
    }

    fun removeFolder(f: FolderEntity) { viewModelScope.launch { library.removeFolder(f.treeUri) } }

    suspend fun thumb(uri: String) = library.loadThumb(uri)
}
