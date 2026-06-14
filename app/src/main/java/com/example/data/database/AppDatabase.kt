package com.example.data.database

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

// Entities
@Entity(tableName = "zones")
data class ZoneEntity(
    @PrimaryKey val id: String,
    val name: String,
    val isSelected: Boolean = false
)

@Entity(tableName = "smb_paths")
data class SMBPathEntity(
    @PrimaryKey val path: String,
    val nickname: String,
    val timestamp: Long = System.currentTimeMillis()
)

// Daos
@Dao
interface ZoneDao {
    @Query("SELECT * FROM zones")
    fun getAllZonesFlow(): Flow<List<ZoneEntity>>

    @Query("SELECT * FROM zones")
    suspend fun getAllZones(): List<ZoneEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertZones(zones: List<ZoneEntity>)

    @Query("UPDATE zones SET isSelected = (id = :selectedId)")
    suspend fun selectZone(selectedId: String)
}

@Dao
interface SMBPathDao {
    @Query("SELECT * FROM smb_paths ORDER BY timestamp DESC")
    fun getAllSMBPathsFlow(): Flow<List<SMBPathEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSMBPath(path: SMBPathEntity)

    @Query("DELETE FROM smb_paths WHERE path = :path")
    suspend fun deleteSMBPath(path: String)
}

// Database
@Database(entities = [ZoneEntity::class, SMBPathEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun zoneDao(): ZoneDao
    abstract fun smbPathDao(): SMBPathDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "office_jukebox_db"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
