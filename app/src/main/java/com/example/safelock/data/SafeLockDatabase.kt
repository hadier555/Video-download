package com.example.safelock.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

enum class VaultFileCategory(val label: String) {
    PHOTO("Photos"),
    VIDEO("Videos"),
    DOCUMENT("Documents"),
    OTHER("Other Files")
}

enum class VaultFileSort(val label: String) {
    DATE("Date"),
    NAME("Name"),
    SIZE("Size")
}

@Entity(tableName = "vault_files")
data class VaultFileEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val mimeType: String,
    val category: String,
    val encryptedFileName: String,
    val thumbnailFileName: String? = null,
    val sizeBytes: Long,
    val encryptedSizeBytes: Long,
    val durationMs: Long = 0L,
    val sha256Hash: String,
    val createdAt: Long = System.currentTimeMillis()
) {
    val fileCategory: VaultFileCategory
        get() = VaultFileCategory.entries.firstOrNull { it.name == category } ?: VaultFileCategory.OTHER

    val extensionBadge: String
        get() = displayName.substringAfterLast('.', "").uppercase().take(5).ifBlank {
            mimeType.substringAfter('/', "FILE").uppercase().take(5)
        }
}

@Dao
interface VaultFileDao {
    @Query("SELECT * FROM vault_files ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<VaultFileEntity>>

    @Query("SELECT * FROM vault_files ORDER BY createdAt DESC")
    suspend fun getAllOnce(): List<VaultFileEntity>

    @Query("SELECT * FROM vault_files WHERE sha256Hash = :hash LIMIT 1")
    suspend fun findByHash(hash: String): VaultFileEntity?

    @Query("SELECT * FROM vault_files WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): VaultFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: VaultFileEntity)

    @Query("UPDATE vault_files SET displayName = :newName WHERE id = :id")
    suspend fun rename(id: String, newName: String)

    @Query("DELETE FROM vault_files WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM vault_files")
    suspend fun deleteAll()
}

@Database(
    entities = [VaultFileEntity::class],
    version = 1,
    exportSchema = false
)
abstract class SafeLockDatabase : RoomDatabase() {
    abstract fun vaultFileDao(): VaultFileDao

    companion object {
        const val DB_NAME = "safelock_meta.db"

        @Volatile
        private var INSTANCE: SafeLockDatabase? = null

        fun getInstance(context: Context): SafeLockDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SafeLockDatabase::class.java,
                    DB_NAME
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
