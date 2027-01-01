package io.github.krrish1411.aerogallery.data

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
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val mediaId: Long,
    val addedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "virtual_albums")
data class VirtualAlbumEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "virtual_album_items", primaryKeys = ["albumId", "mediaId"])
data class VirtualAlbumItemEntity(
    val albumId: Long,
    val mediaId: Long,
    val addedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "recycle_bin")
data class RecycleBinEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val originalMediaId: Long,
    val displayName: String,
    val originalPath: String,
    val binFilePath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val trashedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "hidden_folders")
data class HiddenFolderEntity(
    @PrimaryKey val bucketId: String,
    val folderPath: String,
)

@Dao
interface AeroDao {
    @Query("SELECT mediaId FROM favorites")
    fun observeFavoriteIds(): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(entry: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE mediaId = :mediaId")
    suspend fun removeFavorite(mediaId: Long)

    @Query("SELECT * FROM virtual_albums ORDER BY createdAtMs DESC")
    fun observeVirtualAlbums(): Flow<List<VirtualAlbumEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVirtualAlbum(album: VirtualAlbumEntity): Long

    @Query("DELETE FROM virtual_albums WHERE id = :albumId")
    suspend fun deleteVirtualAlbumRow(albumId: Long)

    @Query("DELETE FROM virtual_album_items WHERE albumId = :albumId")
    suspend fun deleteVirtualAlbumItems(albumId: Long)

    @Transaction
    suspend fun deleteVirtualAlbum(albumId: Long) {
        deleteVirtualAlbumItems(albumId)
        deleteVirtualAlbumRow(albumId)
    }

    @Query("UPDATE virtual_albums SET name = :newName WHERE id = :albumId")
    suspend fun renameVirtualAlbum(albumId: Long, newName: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addItemToAlbum(item: VirtualAlbumItemEntity)

    @Query("DELETE FROM virtual_album_items WHERE albumId = :albumId AND mediaId = :mediaId")
    suspend fun removeItemFromAlbum(albumId: Long, mediaId: Long)

    @Query("SELECT mediaId FROM virtual_album_items WHERE albumId = :albumId")
    fun observeAlbumMediaIds(albumId: Long): Flow<List<Long>>

    @Query("SELECT * FROM recycle_bin ORDER BY trashedAtMs DESC")
    fun observeRecycleBin(): Flow<List<RecycleBinEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBinItem(item: RecycleBinEntity): Long

    @Query("DELETE FROM recycle_bin WHERE id = :id")
    suspend fun deleteBinItem(id: Long)

    @Query("DELETE FROM recycle_bin")
    suspend fun clearBinTable()

    @Query("SELECT bucketId FROM hidden_folders")
    fun observeHiddenFolderIds(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun hideFolder(entry: HiddenFolderEntity)

    @Query("DELETE FROM hidden_folders WHERE bucketId = :bucketId")
    suspend fun unhideFolder(bucketId: String)
}

@Database(
    entities = [
        FavoriteEntity::class,
        VirtualAlbumEntity::class,
        VirtualAlbumItemEntity::class,
        RecycleBinEntity::class,
        HiddenFolderEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AeroDatabase : RoomDatabase() {
    abstract fun dao(): AeroDao

    companion object {
        @Volatile
        private var INSTANCE: AeroDatabase? = null

        fun getInstance(context: Context): AeroDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AeroDatabase::class.java,
                    "aero_gallery.db",
                ).build().also { INSTANCE = it }
            }
        }
    }
}
