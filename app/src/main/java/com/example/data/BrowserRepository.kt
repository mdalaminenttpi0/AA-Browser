package com.example.data

import com.example.data.local.BookmarkDao
import com.example.data.local.BookmarkEntity
import com.example.data.local.CosmeticRuleDao
import com.example.data.local.CosmeticRuleEntity
import com.example.data.local.CustomAdRuleDao
import com.example.data.local.CustomAdRuleEntity
import com.example.data.local.DownloadDao
import com.example.data.local.DownloadEntity
import com.example.data.local.ExtensionDao
import com.example.data.local.ExtensionEntity
import com.example.data.local.HistoryDao
import com.example.data.local.HistoryEntity
import com.example.data.local.SavedCredentialDao
import com.example.data.local.SavedCredentialEntity
import com.example.data.local.SavedPageDao
import com.example.data.local.SavedPageEntity
import com.example.data.local.ShortcutDao
import com.example.data.local.ShortcutEntity
import com.example.data.local.SiteSettingDao
import com.example.data.local.SiteSettingEntity
import com.example.data.local.TabDao
import com.example.data.local.TabEntity
import com.example.data.local.UserscriptDao
import com.example.data.local.UserscriptEntity
import kotlinx.coroutines.flow.Flow

class BrowserRepository(
    private val tabDao: TabDao,
    private val bookmarkDao: BookmarkDao,
    private val historyDao: HistoryDao,
    private val downloadDao: DownloadDao,
    private val shortcutDao: ShortcutDao,
    private val savedPageDao: SavedPageDao,
    private val userscriptDao: UserscriptDao,
    private val savedCredentialDao: SavedCredentialDao,
    private val customAdRuleDao: CustomAdRuleDao,
    private val siteSettingDao: SiteSettingDao,
    private val cosmeticRuleDao: CosmeticRuleDao,
    private val extensionDao: ExtensionDao
) {
    val bookmarksFlow: Flow<List<BookmarkEntity>> = bookmarkDao.observeAll()
    val historyFlow: Flow<List<HistoryEntity>> = historyDao.observeRecent()
    val downloadsFlow: Flow<List<DownloadEntity>> = downloadDao.observeAll()
    val shortcutsFlow: Flow<List<ShortcutEntity>> = shortcutDao.observeAll()
    val savedPagesFlow: Flow<List<SavedPageEntity>> = savedPageDao.observeAll()
    val userscriptsFlow: Flow<List<UserscriptEntity>> = userscriptDao.observeAll()
    val credentialsFlow: Flow<List<SavedCredentialEntity>> = savedCredentialDao.observeAll()
    val customAdRulesFlow: Flow<List<CustomAdRuleEntity>> = customAdRuleDao.observeAll()
    val siteSettingsFlow: Flow<List<SiteSettingEntity>> = siteSettingDao.observeAll()
    val cosmeticRulesFlow: Flow<List<CosmeticRuleEntity>> = cosmeticRuleDao.observeAll()
    val extensionsFlow: Flow<List<ExtensionEntity>> = extensionDao.observeAll()

    suspend fun loadSavedTabs(): List<TabEntity> = tabDao.getAllTabsOnce()

    suspend fun saveTabs(tabs: List<TabEntity>) {
        tabDao.clearAllTabs()
        if (tabs.isNotEmpty()) {
            tabDao.upsertTabs(tabs)
        }
    }

    suspend fun clearSavedTabs() {
        tabDao.clearAllTabs()
    }

    suspend fun addBookmark(url: String, title: String) {
        bookmarkDao.insert(BookmarkEntity(url = url, title = title.ifBlank { url }))
    }

    suspend fun addBookmarks(items: List<Pair<String, String>>) {
        val entities = items.map { (url, title) ->
            BookmarkEntity(url = url, title = title.ifBlank { url })
        }
        bookmarkDao.insertAll(entities)
    }

    suspend fun removeBookmarkByUrl(url: String) = bookmarkDao.deleteByUrl(url)
    suspend fun removeBookmarkById(id: Long) = bookmarkDao.deleteById(id)

    suspend fun recordHistory(url: String, title: String) {
        if (url.isBlank() || url.startsWith("aa://") || url.startsWith("file://")) return
        historyDao.insert(HistoryEntity(url = url, title = title.ifBlank { url }))
    }

    suspend fun deleteHistoryItem(id: Long) = historyDao.deleteById(id)
    suspend fun clearHistory() = historyDao.clearAll()

    suspend fun insertDownload(entity: DownloadEntity): Long = downloadDao.insert(entity)
    suspend fun getActiveDownloadsOnce(): List<DownloadEntity> = downloadDao.getActiveDownloadsOnce()
    suspend fun updateDownloadProgress(
        id: Long,
        downloadedBytes: Long,
        totalBytes: Long,
        status: String,
        localUri: String?
    ) = downloadDao.updateProgress(id, downloadedBytes, totalBytes, status, localUri)

    suspend fun getDownloadByIdOnce(id: Long): DownloadEntity? = downloadDao.getByIdOnce(id)
    suspend fun updateDownloadFileNameAndUri(id: Long, fileName: String, localUri: String?) =
        downloadDao.updateFileNameAndUri(id, fileName, localUri)
    suspend fun pauseInterruptedInAppDownloads() = downloadDao.pauseInterruptedInAppDownloads()

    suspend fun deleteDownload(id: Long) = downloadDao.deleteById(id)
    suspend fun clearCompletedDownloads() = downloadDao.clearCompleted()

    suspend fun addShortcut(
        title: String,
        url: String,
        parentFolderId: Long? = null,
        colorArgb: Long = 0L
    ) {
        val nextOrder = (shortcutDao.getAllOnce().maxOfOrNull { it.sortOrder } ?: -1) + 1
        shortcutDao.insert(
            ShortcutEntity(
                title = title.ifBlank { url },
                url = url,
                isFolder = false,
                parentFolderId = parentFolderId,
                colorArgb = colorArgb,
                sortOrder = nextOrder
            )
        )
    }

    suspend fun createSpeedDialFolder(title: String, colorArgb: Long = 0L): Long {
        val nextOrder = (shortcutDao.getAllOnce().maxOfOrNull { it.sortOrder } ?: -1) + 1
        return shortcutDao.insert(
            ShortcutEntity(
                title = title.ifBlank { "Folder" },
                url = "",
                isFolder = true,
                parentFolderId = null,
                colorArgb = colorArgb,
                sortOrder = nextOrder
            )
        )
    }

    suspend fun updateShortcut(entity: ShortcutEntity) {
        shortcutDao.update(entity)
    }

    suspend fun deleteShortcut(id: Long) = shortcutDao.deleteByIdOrChildren(id)

    suspend fun moveShortcutOrder(itemId: Long, delta: Int) {
        val all = shortcutDao.getAllOnce()
        val target = all.firstOrNull { it.id == itemId } ?: return
        val siblings = all.filter { it.parentFolderId == target.parentFolderId }.toMutableList()
        val idx = siblings.indexOfFirst { it.id == itemId }
        val newIdx = (idx + delta).coerceIn(0, siblings.lastIndex)
        if (idx == -1 || idx == newIdx) return
        val moved = siblings.removeAt(idx)
        siblings.add(newIdx, moved)
        val updated = siblings.mapIndexed { order, item -> item.copy(sortOrder = order) }
        shortcutDao.updateAll(updated)
    }

    suspend fun reorderShortcuts(parentFolderId: Long?, orderedIds: List<Long>) {
        if (orderedIds.isEmpty()) return
        val all = shortcutDao.getAllOnce()
        val siblingsById = all.filter { it.parentFolderId == parentFolderId }.associateBy { it.id }
        if (siblingsById.isEmpty()) return
        val orderedSet = orderedIds.toHashSet()
        val reordered = buildList {
            orderedIds.forEach { id ->
                siblingsById[id]?.let { add(it) }
            }
            siblingsById.values.filterNot { orderedSet.contains(it.id) }.forEach { add(it) }
        }.mapIndexed { index, entity -> entity.copy(sortOrder = index) }
        shortcutDao.updateAll(reordered)
    }

    suspend fun seedDefaultSpeedDialsIfEmpty() {
        if (shortcutDao.countOnce() > 0) return
        insertDefaultSpeedDials()
    }

    suspend fun resetDefaultSpeedDials() {
        shortcutDao.clearAll()
        insertDefaultSpeedDials()
    }

    private suspend fun insertDefaultSpeedDials() {
        var order = 0
        com.example.browser.DEFAULT_SPEED_DIAL_FOLDERS.forEach { folderSeed ->
            val folderId = shortcutDao.insert(
                ShortcutEntity(
                    title = folderSeed.title,
                    url = "",
                    isFolder = true,
                    parentFolderId = null,
                    sortOrder = order++
                )
            )
            folderSeed.items.forEachIndexed { childIdx, item ->
                shortcutDao.insert(
                    ShortcutEntity(
                        title = item.title,
                        url = item.url,
                        isFolder = false,
                        parentFolderId = folderId,
                        colorArgb = item.colorArgb,
                        sortOrder = childIdx
                    )
                )
            }
        }
        com.example.browser.DEFAULT_SPEED_DIALS.forEach { item ->
            shortcutDao.insert(
                ShortcutEntity(
                    title = item.title,
                    url = item.url,
                    isFolder = false,
                    parentFolderId = null,
                    colorArgb = item.colorArgb,
                    sortOrder = order++
                )
            )
        }
    }

    suspend fun addSavedPage(page: SavedPageEntity) = savedPageDao.insert(page)
    suspend fun deleteSavedPage(id: Long) = savedPageDao.deleteById(id)

    suspend fun saveUserscript(script: UserscriptEntity) {
        if (script.id == 0L) userscriptDao.insert(script) else userscriptDao.update(script)
    }

    suspend fun deleteUserscript(id: Long) = userscriptDao.deleteById(id)

    suspend fun saveCredential(credential: SavedCredentialEntity) {
        if (credential.id == 0L) savedCredentialDao.insert(credential)
        else savedCredentialDao.update(credential)
    }

    suspend fun deleteCredential(id: Long) = savedCredentialDao.deleteById(id)

    suspend fun addCustomAdRule(pattern: String, isWhitelist: Boolean) {
        customAdRuleDao.insert(
            CustomAdRuleEntity(pattern = pattern.trim().lowercase(), isWhitelist = isWhitelist)
        )
    }

    suspend fun deleteCustomAdRule(id: Long) = customAdRuleDao.deleteById(id)

    suspend fun upsertSiteSetting(setting: SiteSettingEntity) = siteSettingDao.upsert(setting)
    suspend fun deleteSiteSetting(host: String) = siteSettingDao.deleteByHost(host)

    suspend fun addCosmeticRule(host: String, selector: String) {
        cosmeticRuleDao.insert(CosmeticRuleEntity(host = host, cssSelector = selector))
    }

    suspend fun deleteCosmeticRule(id: Long) = cosmeticRuleDao.deleteById(id)
    suspend fun deleteCosmeticRulesForHost(host: String) = cosmeticRuleDao.deleteByHost(host)

    suspend fun upsertExtension(extension: ExtensionEntity) = extensionDao.upsert(extension)
    suspend fun setExtensionEnabled(id: String, enabled: Boolean) = extensionDao.setEnabled(id, enabled)
    suspend fun deleteExtension(id: String) = extensionDao.deleteById(id)
}
