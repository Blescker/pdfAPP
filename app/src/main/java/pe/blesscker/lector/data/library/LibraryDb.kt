package pe.blesscker.lector.data.library

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey val uri: String,
    val name: String,
    val kind: String,
    val mimeType: String?,
    val sizeBytes: Long?,
    val pageCount: Int = 0,
    val lastPage: Int = 0,
    val lastOpened: Long,
    val favorite: Boolean = false,
    /** false = quitado de Recientes (se conserva si es favorito). */
    val inRecents: Boolean = true,
)

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey val treeUri: String,
    val name: String,
    val added: Long,
)

@Entity(tableName = "bookmarks", indices = [Index("uri")])
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    val page: Int,
    val name: String,
    val created: Long,
)

@Dao
interface LibraryDao {
    @Query("SELECT * FROM documents WHERE inRecents = 1 ORDER BY lastOpened DESC LIMIT 200")
    fun recents(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE favorite = 1 ORDER BY name COLLATE NOCASE")
    fun favorites(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE uri = :uri")
    suspend fun get(uri: String): DocumentEntity?

    @Upsert suspend fun upsert(doc: DocumentEntity)

    @Query("UPDATE documents SET lastPage = :page, pageCount = :pageCount WHERE uri = :uri")
    suspend fun updateProgress(uri: String, page: Int, pageCount: Int)

    @Query("UPDATE documents SET favorite = :favorite WHERE uri = :uri")
    suspend fun setFavorite(uri: String, favorite: Boolean)

    @Query("UPDATE documents SET inRecents = 0 WHERE uri = :uri")
    suspend fun hideFromRecents(uri: String)

    @Query("DELETE FROM documents WHERE uri = :uri")
    suspend fun delete(uri: String)

    @Query("DELETE FROM documents WHERE inRecents = 0 AND favorite = 0")
    suspend fun purgeHidden()

    @Query("UPDATE documents SET inRecents = 0")
    suspend fun clearRecents()

    @Query("SELECT * FROM folders ORDER BY name COLLATE NOCASE")
    fun folders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM bookmarks WHERE uri = :uri ORDER BY page, created")
    fun bookmarks(uri: String): Flow<List<BookmarkEntity>>

    @Insert suspend fun insertBookmark(b: BookmarkEntity): Long

    @Query("UPDATE bookmarks SET name = :name WHERE id = :id")
    suspend fun renameBookmark(id: Long, name: String)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmark(id: Long)

    @Query("DELETE FROM bookmarks WHERE uri = :uri")
    suspend fun deleteBookmarksOf(uri: String)

    @Upsert suspend fun upsertFolder(folder: FolderEntity)

    @Query("DELETE FROM folders WHERE treeUri = :treeUri")
    suspend fun deleteFolder(treeUri: String)
}

@Database(entities = [DocumentEntity::class, FolderEntity::class, BookmarkEntity::class], version = 1, exportSchema = false)
abstract class LibraryDb : RoomDatabase() {
    abstract fun dao(): LibraryDao

    companion object {
        fun create(context: Context): LibraryDb =
            Room.databaseBuilder(context, LibraryDb::class.java, "biblioteca.db").build()
    }
}
