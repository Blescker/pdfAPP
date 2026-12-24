package pe.blesscker.lector.data.signatures

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Entity(tableName = "signatures")
data class SignatureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Nombre del PNG dentro de la carpeta privada de firmas. */
    val file: String,
    val width: Int,
    val height: Int,
    val created: Long,
)

@Dao
interface SignatureDao {
    @Query("SELECT * FROM signatures ORDER BY created DESC")
    fun all(): Flow<List<SignatureEntity>>

    @Query("SELECT * FROM signatures WHERE id = :id")
    suspend fun get(id: Long): SignatureEntity?

    @Insert suspend fun insert(s: SignatureEntity): Long

    @Query("DELETE FROM signatures WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(entities = [SignatureEntity::class], version = 1, exportSchema = false)
abstract class SignatureDb : RoomDatabase() {
    abstract fun dao(): SignatureDao
}

/**
 * Firmas guardadas solo en este teléfono (regla 4): PNG con transparencia en la carpeta privada de
 * la app sin copia de seguridad (`noBackupFilesDir`) y la lista en Room. Nunca se exportan solas:
 * solo salen dibujadas dentro de un PDF que el usuario firma.
 */
class SignatureStore(context: Context, db: SignatureDb? = null) {
    private val app = context.applicationContext
    private val db = db ?: Room.databaseBuilder(app, SignatureDb::class.java, "firmas.db").build()
    private val dao = this.db.dao()
    private val dir: File get() = File(app.noBackupFilesDir, "firmas").apply { mkdirs() }

    val signatures: Flow<List<SignatureEntity>> = dao.all()

    suspend fun add(bitmap: Bitmap): Long = withContext(Dispatchers.IO) {
        val name = "${UUID.randomUUID()}.png"
        val f = File(dir, name)
        f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        dao.insert(SignatureEntity(file = name, width = bitmap.width, height = bitmap.height, created = System.currentTimeMillis()))
    }

    suspend fun load(s: SignatureEntity): Bitmap? = withContext(Dispatchers.IO) {
        val f = File(dir, s.file)
        if (!f.exists()) null else BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
    }

    suspend fun delete(s: SignatureEntity) = withContext(Dispatchers.IO) {
        dao.delete(s.id)
        File(dir, s.file).delete()
    }
}
