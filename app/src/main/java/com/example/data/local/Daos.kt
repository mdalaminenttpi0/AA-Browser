package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TabDao {
    @Query("SELECT * FROM tabs ORDER BY sortOrder ASC")
    suspend fun getAllTabsOnce(): List<TabEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTab(tab: TabEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTabs(tabs: List<TabEntity>)

    @Query("DELETE FROM tabs WHERE id = :id")
    suspend fun deleteTabById(id: String)

    @Query("DELETE FROM tabs")
    suspend fun clearAllTabs()
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: BookmarkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(bookmarks: List<BookmarkEntity>)

    @Query("DELETE FROM bookmarks WHERE url = :url")
    suspend fun deleteByUrl(url: String)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY visitedAt DESC LIMIT 300")
    fun observeRecent(): Flow<List<HistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: HistoryEntity)

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM history")
    suspend fun clearAll()
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status IN ('PENDING', 'RUNNING', 'PAUSED')")
    suspend fun getActiveDownloadsOnce(): List<DownloadEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(download: DownloadEntity): Long

    @Query(
        "UPDATE downloads SET downloadedBytes = :downloadedBytes, totalBytes = :totalBytes, status = :status, localUri = :localUri WHERE id = :id"
    )
    suspend fun updateProgress(
        id: Long,
        downloadedBytes: Long,
        totalBytes: Long,
        status: String,
        localUri: String?
    )

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun getByIdOnce(id: Long): DownloadEntity?

    @Query("UPDATE downloads SET fileName = :fileName, localUri = :localUri WHERE id = :id")
    suspend fun updateFileNameAndUri(id: Long, fileName: String, localUri: String?)

    @Query("UPDATE downloads SET status = 'PAUSED' WHERE systemDownloadId <= 0 AND status IN ('PENDING', 'RUNNING')")
    suspend fun pauseInterruptedInAppDownloads()

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM downloads WHERE status IN ('SUCCESSFUL', 'FAILED')")
    suspend fun clearCompleted()
}

@Dao
interface ShortcutDao {
    @Query("SELECT * FROM shortcuts ORDER BY sortOrder ASC, createdAt ASC, id ASC")
    fun observeAll(): Flow<List<ShortcutEntity>>

    @Query("SELECT * FROM shortcuts ORDER BY sortOrder ASC, createdAt ASC, id ASC")
    suspend fun getAllOnce(): List<ShortcutEntity>

    @Query("SELECT COUNT(*) FROM shortcuts")
    suspend fun countOnce(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(shortcut: ShortcutEntity): Long

    @Update
    suspend fun update(shortcut: ShortcutEntity)

    @Update
    suspend fun updateAll(shortcuts: List<ShortcutEntity>)

    @Query("DELETE FROM shortcuts WHERE id = :id OR parentFolderId = :id")
    suspend fun deleteByIdOrChildren(id: Long)

    @Query("DELETE FROM shortcuts")
    suspend fun clearAll()
}

@Dao
interface SavedPageDao {
    @Query("SELECT * FROM saved_pages ORDER BY savedAt DESC")
    fun observeAll(): Flow<List<SavedPageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(page: SavedPageEntity)

    @Query("DELETE FROM saved_pages WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface UserscriptDao {
    @Query("SELECT * FROM userscripts ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<UserscriptEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(script: UserscriptEntity)

    @Update
    suspend fun update(script: UserscriptEntity)

    @Query("DELETE FROM userscripts WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface SavedCredentialDao {
    @Query("SELECT * FROM saved_credentials ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<SavedCredentialEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(credential: SavedCredentialEntity)

    @Update
    suspend fun update(credential: SavedCredentialEntity)

    @Query("DELETE FROM saved_credentials WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface CustomAdRuleDao {
    @Query("SELECT * FROM custom_ad_rules ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<CustomAdRuleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rule: CustomAdRuleEntity)

    @Query("DELETE FROM custom_ad_rules WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface SiteSettingDao {
    @Query("SELECT * FROM site_settings ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<SiteSettingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(setting: SiteSettingEntity)

    @Query("DELETE FROM site_settings WHERE host = :host")
    suspend fun deleteByHost(host: String)
}

@Dao
interface CosmeticRuleDao {
    @Query("SELECT * FROM cosmetic_rules ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<CosmeticRuleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rule: CosmeticRuleEntity)

    @Query("DELETE FROM cosmetic_rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM cosmetic_rules WHERE host = :host")
    suspend fun deleteByHost(host: String)
}

@Dao
interface ExtensionDao {
    @Query("SELECT * FROM extensions ORDER BY installedAt DESC")
    fun observeAll(): Flow<List<ExtensionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(extension: ExtensionEntity)

    @Query("UPDATE extensions SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM extensions WHERE id = :id")
    suspend fun deleteById(id: String)
}
