package com.example.browser

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebViewClient
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AABrowseApplication
import com.example.adblock.BlockedRequestLog
import com.example.audio.AudioDspMath
import com.example.audio.AudioDspStatus
import com.example.audio.AudioEffectConfig
import com.example.audio.AudioPreviewPlayer
import com.example.audio.BUILT_IN_EQ_PRESETS
import com.example.audio.EqBandCount
import com.example.audio.EqDspEngine
import com.example.audio.EqPreset
import com.example.audio.ReverbRoom
import com.example.audio.SurroundSpeaker
import com.example.audio.clampEffectUnit
import com.example.data.local.BookmarkEntity
import com.example.data.local.CosmeticRuleEntity
import com.example.data.local.CustomAdRuleEntity
import com.example.data.local.DownloadEntity
import com.example.data.local.DownloadStatus
import com.example.data.local.ExtensionEntity
import com.example.data.local.HistoryEntity
import com.example.data.local.SavedCredentialEntity
import com.example.data.local.SavedPageEntity
import com.example.data.local.ShortcutEntity
import com.example.data.local.SiteSettingEntity
import com.example.data.local.TabEntity
import com.example.data.local.UserscriptEntity
import com.example.extensions.ChromeExtensionManager
import com.example.extensions.ExtensionRuntimeBus
import com.example.data.prefs.AnimationStyle
import com.example.data.prefs.BrowserIconEffect
import com.example.data.prefs.BrowserSettings
import com.example.data.prefs.CornerStyle
import com.example.data.prefs.DnsProvider
import com.example.data.prefs.SearchEngine
import com.example.data.prefs.TextStyleOption
import com.example.data.prefs.ThemeAccent
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.WallpaperStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

sealed interface WebViewCommand {
    data class LoadUrl(val tabId: String, val url: String) : WebViewCommand
    data class LoadUrlBypassHiddenGuard(val tabId: String, val url: String) : WebViewCommand
    data class GoBack(val tabId: String) : WebViewCommand
    data class GoForward(val tabId: String) : WebViewCommand
    data class Reload(val tabId: String) : WebViewCommand
    data class StopLoading(val tabId: String) : WebViewCommand
    data class DestroyTab(val tabId: String) : WebViewCommand
    data class FindInPage(val tabId: String, val query: String) : WebViewCommand
    data class FindNext(val tabId: String, val forward: Boolean) : WebViewCommand
    data class ClearFind(val tabId: String) : WebViewCommand
    data class ExtractPageSource(val tabId: String) : WebViewCommand
    data class ExtractReaderMode(val tabId: String) : WebViewCommand
    data class ExtractTextForTts(val tabId: String) : WebViewCommand
    data class SaveWebArchive(val tabId: String, val targetPath: String) : WebViewCommand
    data class PrintPage(val tabId: String, val jobName: String) : WebViewCommand
    data class ForceVideoFullscreen(val tabId: String) : WebViewCommand
    data class ToggleElementPicker(val tabId: String, val active: Boolean) : WebViewCommand
    data class SetTabMuted(val tabId: String, val muted: Boolean) : WebViewCommand
    data class SetBackgroundPlay(val activeTabId: String, val enabled: Boolean) : WebViewCommand
    data class AutofillLogin(val tabId: String, val username: String, val password: String) : WebViewCommand
    data class DispatchExtensionMessage(val tabId: String, val extId: String, val messageJson: String) : WebViewCommand
    data class EvaluateExtensionJs(val tabId: String, val jsCode: String) : WebViewCommand
    data class ApplyDesktopModeAndReload(
        val tabId: String,
        val desktopMode: Boolean,
        val targetUrl: String
    ) : WebViewCommand
    data object ClearAllWebData : WebViewCommand
}

data class PageSourceData(
    val title: String,
    val url: String,
    val html: String
)

data class PendingCredentialPrompt(
    val host: String,
    val url: String,
    val username: String,
    val password: String,
    val existingCredentialId: Long? = null
)

data class PendingImportReview(
    val fileName: String,
    val parsed: ParsedBackupData
)

class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AABrowseApplication
    private val repository = app.browserRepository
    private val prefsRepo = app.preferencesRepository
    val adBlockEngine = app.adBlockEngine
    val ttsManager = BrowserTtsManager(application)
    private val audioPreviewPlayer = AudioPreviewPlayer(app.audioEffectManager)
    val isAudioPreviewPlaying: StateFlow<Boolean> = audioPreviewPlayer.isPlaying
    val audioDspStatus: StateFlow<AudioDspStatus> = app.audioEffectManager.status

    val settings: StateFlow<BrowserSettings> = prefsRepo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BrowserSettings()
    )

    private val _liveEqOverlay = MutableStateFlow<AudioEffectConfig?>(null)
    private var eqPersistJob: Job? = null

    val audioEffectConfig: StateFlow<AudioEffectConfig> = combine(
        settings,
        _liveEqOverlay
    ) { currentSettings, overlay ->
        overlay ?: currentSettings.audioEffectConfig
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AudioEffectConfig(enabled = true)
    )

    val bookmarks: StateFlow<List<BookmarkEntity>> = repository.bookmarksFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val history: StateFlow<List<HistoryEntity>> = repository.historyFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val downloads: StateFlow<List<DownloadEntity>> = repository.downloadsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val shortcuts: StateFlow<List<ShortcutEntity>> = repository.shortcutsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val savedPages: StateFlow<List<SavedPageEntity>> = repository.savedPagesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val userscripts: StateFlow<List<UserscriptEntity>> = repository.userscriptsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val credentials: StateFlow<List<SavedCredentialEntity>> = repository.credentialsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val customAdRules: StateFlow<List<CustomAdRuleEntity>> = repository.customAdRulesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val siteSettings: StateFlow<List<SiteSettingEntity>> = repository.siteSettingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val cosmeticRules: StateFlow<List<CosmeticRuleEntity>> = repository.cosmeticRulesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val extensions: StateFlow<List<ExtensionEntity>> = repository.extensionsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    private val _installingExtensionId = MutableStateFlow<String?>(null)
    val installingExtensionId: StateFlow<String?> = _installingExtensionId.asStateFlow()

    private val _tabs = MutableStateFlow(listOf(BrowserTab()))
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow(_tabs.value.first().id)
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    private val _destination = MutableStateFlow(BrowserDestination.BROWSER)
    val destination: StateFlow<BrowserDestination> = _destination.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private val _tabClosedEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val tabClosedEvents: SharedFlow<String> = _tabClosedEvents.asSharedFlow()

    private val recentlyClosedTabs = ArrayDeque<BrowserTab>()
    private val _canReopenClosedTab = MutableStateFlow(false)
    val canReopenClosedTab: StateFlow<Boolean> = _canReopenClosedTab.asStateFlow()

    private val _webViewCommands = MutableSharedFlow<WebViewCommand>(extraBufferCapacity = 32)
    val webViewCommands: SharedFlow<WebViewCommand> = _webViewCommands.asSharedFlow()
    private var lastOmniboxSubmission: Triple<String, String, Long>? = null

    private val _findMatchCounts = MutableStateFlow(0 to 0)
    val findMatchCounts: StateFlow<Pair<Int, Int>> = _findMatchCounts.asStateFlow()

    private val _pageSource = MutableStateFlow<PageSourceData?>(null)
    val pageSource: StateFlow<PageSourceData?> = _pageSource.asStateFlow()

    private val _readerArticle = MutableStateFlow<ReaderArticle?>(null)
    val readerArticle: StateFlow<ReaderArticle?> = _readerArticle.asStateFlow()

    private val _documentReaderState = MutableStateFlow<DocumentReaderState>(DocumentReaderState.Idle)
    val documentReaderState: StateFlow<DocumentReaderState> = _documentReaderState.asStateFlow()

    private val _htmlPreviewState = MutableStateFlow(HtmlPreviewState())
    val htmlPreviewState: StateFlow<HtmlPreviewState> = _htmlPreviewState.asStateFlow()

    private val _pendingCredentialPrompt = MutableStateFlow<PendingCredentialPrompt?>(null)
    val pendingCredentialPrompt: StateFlow<PendingCredentialPrompt?> = _pendingCredentialPrompt.asStateFlow()

    private val _loginFormTabIds = MutableStateFlow<Set<String>>(emptySet())
    val loginFormTabIds: StateFlow<Set<String>> = _loginFormTabIds.asStateFlow()

    private val _pendingImportReview = MutableStateFlow<PendingImportReview?>(null)
    val pendingImportReview: StateFlow<PendingImportReview?> = _pendingImportReview.asStateFlow()

    private val _isBackupBusy = MutableStateFlow(false)
    val isBackupBusy: StateFlow<Boolean> = _isBackupBusy.asStateFlow()

    private val initialBlankTabId = _tabs.value.first().id
    @Volatile
    private var preferHomeOnColdLaunch = false
    private var downloadPollerJob: Job? = null
    private val activeDownloadJobs = ConcurrentHashMap<Long, Job>()
    private val autoUpgradedTabUrls = ConcurrentHashMap<String, String>()
    private val autoDohFallbackAttempted = ConcurrentHashMap.newKeySet<String>()
    private var lastRecordedHistoryUrl: Pair<String, String>? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            repository.pauseInterruptedInAppDownloads()
        }
        restoreTabs()
        ensureDefaultSpeedDialsSeeded()
        startDownloadPollingIfNeeded()
        observeDownloadsForPolling()
    }

    fun openHomeTabOnLaunch() {
        preferHomeOnColdLaunch = true
        _destination.value = BrowserDestination.BROWSER
        val current = _tabs.value
        val existingHome = current.firstOrNull { it.isHome && !it.isIncognito }
            ?: current.firstOrNull { it.isHome }
        if (existingHome != null) {
            _activeTabId.value = existingHome.id
        } else {
            val freshHome = BrowserTab(isDesktopMode = settings.value.desktopModeDefault)
            _tabs.update { it + freshHome }
            _activeTabId.value = freshHome.id
        }
    }

    private fun ensureDefaultSpeedDialsSeeded() {
        viewModelScope.launch(Dispatchers.IO) {
            val currentSettings = prefsRepo.settingsFlow.first()
            if (!currentSettings.speedDialSeeded) {
                repository.seedDefaultSpeedDialsIfEmpty()
                prefsRepo.setSpeedDialSeeded(true)
            }
            if (!prefsRepo.isAccountWeatherFoldersSeededOnce()) {
                repository.ensureSeededFoldersByTitle(setOf("Account", "Weather"))
                prefsRepo.markAccountWeatherFoldersSeeded()
            }
        }
    }

    override fun onCleared() {
        eqPersistJob?.cancel()
        eqPersistJob = null
        audioPreviewPlayer.stop()
        _liveEqOverlay.value?.let { pending ->
            app.persistAudioEffectConfigAsync(pending)
            _liveEqOverlay.value = null
        }
        ttsManager.shutdown()
        super.onCleared()
    }

    private fun restoreTabs() {
        viewModelScope.launch(Dispatchers.IO) {
            val loadedSettings = prefsRepo.settingsFlow.first()
            DohTunnelProxy.syncWithWebView(loadedSettings.dnsProvider, loadedSettings.customDnsUrl)
            updateTab(initialBlankTabId) { tab ->
                if (tab.isHome && !tab.isLoading) {
                    tab.copy(isDesktopMode = loadedSettings.desktopModeDefault)
                } else {
                    tab
                }
            }

            val saved = repository.loadSavedTabs()
            if (saved.isNotEmpty()) {
                val restored = saved.map {
                    val isHomeTab = it.url == HOME_URL || it.url.isBlank()
                    BrowserTab(
                        id = it.id,
                        url = it.url,
                        title = it.title,
                        isDesktopMode = if (isHomeTab) loadedSettings.desktopModeDefault else it.isDesktopMode,
                        lastAccessedAt = it.lastAccessedAt
                    )
                }
                val current = _tabs.value
                val startupAddedTabs = current.filter { tab ->
                    tab.id != initialBlankTabId || !tab.isHome || tab.isLoading
                }
                if (preferHomeOnColdLaunch && startupAddedTabs.isEmpty()) {
                    val savedHome = restored
                        .filter { it.isHome }
                        .maxByOrNull { it.lastAccessedAt }
                    if (savedHome != null) {
                        _tabs.value = restored
                        _activeTabId.value = savedHome.id
                    } else {
                        val initialHome = current.firstOrNull { it.id == initialBlankTabId && it.isHome }
                            ?: BrowserTab(isDesktopMode = loadedSettings.desktopModeDefault)
                        _tabs.value = (restored + initialHome).distinctBy { it.id }
                        _activeTabId.value = initialHome.id
                    }
                } else {
                    val merged = (restored + startupAddedTabs).distinctBy { it.id }
                    _tabs.value = merged
                    if (startupAddedTabs.isEmpty()) {
                        _activeTabId.value = restored.maxByOrNull { it.lastAccessedAt }?.id
                            ?: restored.first().id
                    }
                }
            }
        }
    }

    private fun persistTabs() {
        val snapshot = _tabs.value
            .filterNot { it.isIncognito }
            .mapIndexed { idx, tab ->
                TabEntity(
                    id = tab.id,
                    url = tab.url,
                    title = tab.title,
                    sortOrder = idx,
                    isDesktopMode = tab.isDesktopMode,
                    lastAccessedAt = tab.lastAccessedAt
                )
            }
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveTabs(snapshot)
        }
    }

    fun currentTab(): BrowserTab {
        val list = _tabs.value
        return list.firstOrNull { it.id == _activeTabId.value }
            ?: list.firstOrNull()
            ?: BrowserTab(isDesktopMode = settings.value.desktopModeDefault)
    }

    fun navigateTo(destination: BrowserDestination) {
        _destination.value = destination
    }

    private fun upgradeUrlIfHttpsFirst(tabId: String, url: String): String {
        val upgraded = WebSecurityPolicy.computeHttpsUpgradeUrl(
            rawUrl = url,
            httpsFirstEnabled = settings.value.httpsFirstEnabled,
            httpFallbackHosts = WebSecurityPolicy.getHttpFallbackHostsSnapshot()
        )
        if (upgraded != null) {
            autoUpgradedTabUrls[tabId] = upgraded
            WebSecurityPolicy.markAutoUpgradedUrl(upgraded)
            return upgraded
        }
        autoUpgradedTabUrls.remove(tabId)
        return url
    }

    fun submitOmniboxInput(rawInput: String) {
        val rawResolved = resolveInputToUrl(rawInput, settings.value.searchEngine)
        val tab = currentTab()
        val effectiveDesktop = effectiveDesktopModeFor(rawResolved, tab.isDesktopMode)
        val resolved = upgradeUrlIfHttpsFirst(tab.id, rewriteUrlForDesktopMode(rawResolved, effectiveDesktop))
        val now = System.currentTimeMillis()
        val prevSubmit = lastOmniboxSubmission
        if (prevSubmit != null &&
            prevSubmit.first == tab.id &&
            prevSubmit.second == resolved &&
            (now - prevSubmit.third) in 0L..350L
        ) {
            return
        }
        lastOmniboxSubmission = Triple(tab.id, resolved, now)
        clearAutoDohAttemptsForTab(tab.id)
        updateTab(tab.id) {
            it.copy(
                url = resolved,
                title = if (resolved == HOME_URL) "New Tab" else it.title,
                isDesktopMode = effectiveDesktop,
                isLoading = resolved != HOME_URL,
                progress = if (resolved == HOME_URL) 0 else 10,
                hasRenderCrash = false,
                webError = null,
                isElementPickerActive = false,
                blockedCount = 0,
                blockedLogs = emptyList(),
                capturedResources = emptyList(),
                lastAccessedAt = System.currentTimeMillis()
            )
        }
        if (resolved != HOME_URL) {
            _webViewCommands.tryEmit(WebViewCommand.ApplyDesktopModeAndReload(tab.id, effectiveDesktop, resolved))
        }
        persistTabs()
    }

    fun openUrlInNewTab(
        url: String,
        incognito: Boolean = false,
        switchToTab: Boolean = true,
        parentTabId: String? = null
    ) {
        val rawResolved = if (url == HOME_URL) HOME_URL else resolveInputToUrl(url, settings.value.searchEngine)
        val effectiveDesktop = effectiveDesktopModeFor(rawResolved, settings.value.desktopModeDefault)
        val newTabId = java.util.UUID.randomUUID().toString()
        val resolved = upgradeUrlIfHttpsFirst(newTabId, rewriteUrlForDesktopMode(rawResolved, effectiveDesktop))
        val newTab = BrowserTab(
            id = newTabId,
            url = resolved,
            title = if (resolved == HOME_URL) if (incognito) "Private Tab" else "New Tab" else resolved,
            isIncognito = incognito,
            isDesktopMode = effectiveDesktop,
            isLoading = resolved != HOME_URL,
            progress = if (resolved == HOME_URL) 0 else 10,
            parentTabId = parentTabId
        )
        _tabs.update { it + newTab }
        if (switchToTab) {
            _activeTabId.value = newTab.id
            _destination.value = BrowserDestination.BROWSER
        }
        if (resolved != HOME_URL) {
            _webViewCommands.tryEmit(WebViewCommand.LoadUrl(newTab.id, resolved))
        }
        persistTabs()
    }

    fun openBypassedUrlInTab(tabId: String, url: String) {
        val rawResolved = resolveInputToUrl(url, settings.value.searchEngine)
        val existingTab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        val effectiveDesktop = effectiveDesktopModeFor(rawResolved, existingTab.isDesktopMode)
        val resolved = upgradeUrlIfHttpsFirst(tabId, rewriteUrlForDesktopMode(rawResolved, effectiveDesktop))
        updateTab(tabId) {
            it.copy(
                url = resolved,
                title = if (resolved == HOME_URL) "New Tab" else it.title,
                isDesktopMode = effectiveDesktop,
                isLoading = resolved != HOME_URL,
                progress = if (resolved == HOME_URL) 0 else 10,
                hasRenderCrash = false,
                webError = null,
                isElementPickerActive = false,
                lastAccessedAt = System.currentTimeMillis()
            )
        }
        if (resolved != HOME_URL) {
            _webViewCommands.tryEmit(WebViewCommand.LoadUrlBypassHiddenGuard(tabId, resolved))
        }
        persistTabs()
    }

    fun openHttpFallbackInTab(tabId: String, httpUrl: String) {
        val normalizedHttp = when {
            httpUrl.startsWith("http://", ignoreCase = true) -> httpUrl
            httpUrl.startsWith("https://", ignoreCase = true) -> WebSecurityPolicy.downgradeHttpsToHttp(httpUrl)
            else -> null
        } ?: return
        WebSecurityPolicy.allowHttpFallbackForUrl(normalizedHttp)
        autoUpgradedTabUrls.remove(tabId)
        updateTab(tabId) {
            it.copy(
                url = normalizedHttp,
                hasRenderCrash = false,
                webError = null,
                isLoading = true,
                progress = 15,
                lastAccessedAt = System.currentTimeMillis()
            )
        }
        _webViewCommands.tryEmit(WebViewCommand.LoadUrlBypassHiddenGuard(tabId, normalizedHttp))
        persistTabs()
        _snackbarMessages.tryEmit("Loading unencrypted HTTP for this session")
    }

    fun cloneCurrentTab() {
        val cur = currentTab()
        val cloned = BrowserTab(
            url = cur.url,
            title = cur.title,
            isIncognito = cur.isIncognito,
            isDesktopMode = cur.isDesktopMode,
            isLoading = !cur.isHome,
            progress = if (cur.isHome) 0 else 10
        )
        _tabs.update { it + cloned }
        _activeTabId.value = cloned.id
        if (!cloned.isHome) {
            _webViewCommands.tryEmit(WebViewCommand.LoadUrl(cloned.id, cloned.url))
        }
        persistTabs()
        _snackbarMessages.tryEmit("Cloned tab")
    }

    fun openLinksInNewTabs(urls: List<String>) {
        if (urls.isEmpty()) {
            _snackbarMessages.tryEmit("No HTTP/HTTPS links found in clipboard")
            return
        }
        val capped = urls.distinct().take(10)
        val newTabs = capped.map { rawUrl ->
            val newTabId = java.util.UUID.randomUUID().toString()
            val effectiveDesktop = effectiveDesktopModeFor(rawUrl, settings.value.desktopModeDefault)
            val resolved = upgradeUrlIfHttpsFirst(newTabId, rewriteUrlForDesktopMode(rawUrl, effectiveDesktop))
            BrowserTab(
                id = newTabId,
                url = resolved,
                title = resolved,
                isDesktopMode = effectiveDesktop,
                isLoading = true,
                progress = 10
            )
        }
        _tabs.update { it + newTabs }
        _activeTabId.value = newTabs.last().id
        newTabs.forEach { _webViewCommands.tryEmit(WebViewCommand.LoadUrl(it.id, it.url)) }
        persistTabs()
        _snackbarMessages.tryEmit("Opened ${newTabs.size} tab(s) from clipboard")
    }

    private fun effectiveDesktopModeFor(url: String, fallbackDesktopMode: Boolean): Boolean {
        if (url == HOME_URL || url.isBlank()) return fallbackDesktopMode
        val host = runCatching { Uri.parse(url).host?.lowercase()?.removePrefix("www.") }.getOrNull()
        val override = host?.let { h ->
            siteSettings.value.firstOrNull { it.host.equals(h, ignoreCase = true) }
        }
        return override?.desktopMode ?: fallbackDesktopMode
    }

    fun selectTab(tabId: String) {
        if (_tabs.value.any { it.id == tabId }) {
            _activeTabId.value = tabId
            updateTab(tabId) { it.copy(lastAccessedAt = System.currentTimeMillis()) }
            _destination.value = BrowserDestination.BROWSER
            persistTabs()
        }
    }

    fun moveTab(tabId: String, targetIndex: Int) {
        val current = _tabs.value
        val updated = moveTabInList(current, tabId, targetIndex)
        if (updated !== current && updated != current) {
            _tabs.value = updated
            persistTabs()
        }
    }

    fun closeTab(tabId: String) {
        val currentList = _tabs.value
        val targetIndex = currentList.indexOfFirst { it.id == tabId }
        if (targetIndex == -1) return

        val closedTab = currentList[targetIndex]
        if (!closedTab.isHome && !closedTab.isIncognito) {
            if (recentlyClosedTabs.size >= 10) {
                recentlyClosedTabs.removeFirst()
            }
            recentlyClosedTabs.addLast(closedTab.copy(favicon = null, isLoading = false, progress = 0))
            _canReopenClosedTab.value = true
            _tabClosedEvents.tryEmit(closedTab.title.ifBlank { closedTab.displayHost })
        }

        _loginFormTabIds.update { it - tabId }
        clearAutoDohAttemptsForTab(tabId)
        _webViewCommands.tryEmit(WebViewCommand.DestroyTab(tabId))
        val remaining = currentList.filterNot { it.id == tabId }
        if (remaining.isEmpty()) {
            val fresh = BrowserTab(isDesktopMode = settings.value.desktopModeDefault)
            _tabs.value = listOf(fresh)
            _activeTabId.value = fresh.id
        } else {
            _tabs.value = remaining
            if (_activeTabId.value == tabId) {
                val nextIndex = (targetIndex - 1).coerceIn(0, remaining.lastIndex)
                _activeTabId.value = remaining[nextIndex].id
            }
        }
        persistTabs()
    }

    fun reopenLastClosedTab() {
        val restored = recentlyClosedTabs.removeLastOrNull() ?: run {
            _canReopenClosedTab.value = false
            return
        }
        _canReopenClosedTab.value = recentlyClosedTabs.isNotEmpty()
        val reopened = restored.copy(
            isLoading = !restored.isHome,
            progress = if (restored.isHome) 0 else 10,
            lastAccessedAt = System.currentTimeMillis()
        )
        _tabs.update { it + reopened }
        _activeTabId.value = reopened.id
        _destination.value = BrowserDestination.BROWSER
        if (!reopened.isHome) {
            _webViewCommands.tryEmit(WebViewCommand.LoadUrl(reopened.id, reopened.url))
        }
        persistTabs()
    }

    fun closeAllTabs(incognitoOnly: Boolean = false) {
        val toDestroy = if (incognitoOnly) _tabs.value.filter { it.isIncognito } else _tabs.value
        _loginFormTabIds.update { it - toDestroy.map { tab -> tab.id }.toSet() }
        toDestroy.forEach {
            clearAutoDohAttemptsForTab(it.id)
            _webViewCommands.tryEmit(WebViewCommand.DestroyTab(it.id))
        }

        val remaining = if (incognitoOnly) _tabs.value.filterNot { it.isIncognito } else emptyList()
        if (remaining.isEmpty()) {
            val fresh = BrowserTab(isDesktopMode = settings.value.desktopModeDefault)
            _tabs.value = listOf(fresh)
            _activeTabId.value = fresh.id
        } else {
            _tabs.value = remaining
            if (remaining.none { it.id == _activeTabId.value }) {
                _activeTabId.value = remaining.last().id
            }
        }
        persistTabs()
    }

    fun goHome() {
        val tab = currentTab()
        _loginFormTabIds.update { it - tab.id }
        clearAutoDohAttemptsForTab(tab.id)
        _webViewCommands.tryEmit(WebViewCommand.DestroyTab(tab.id))
        updateTab(tab.id) {
            it.copy(
                url = HOME_URL,
                title = if (it.isIncognito) "Private Tab" else "New Tab",
                isDesktopMode = settings.value.desktopModeDefault,
                isLoading = false,
                progress = 0,
                canGoBack = false,
                canGoForward = false,
                hasRenderCrash = false,
                webError = null,
                isElementPickerActive = false,
                blockedCount = 0,
                blockedLogs = emptyList(),
                capturedResources = emptyList()
            )
        }
        persistTabs()
    }

    fun goBack() {
        val tab = currentTab()
        if (tab.canGoBack) _webViewCommands.tryEmit(WebViewCommand.GoBack(tab.id))
    }

    fun handleBrowserBack() {
        val tab = currentTab()
        val currentList = _tabs.value
        val hasParent = tab.parentTabId != null && currentList.any { it.id == tab.parentTabId }
        when (resolveBackAction(tab = tab, hasParentTab = hasParent)) {
            BackNavigationAction.WEB_GO_BACK -> {
                _webViewCommands.tryEmit(WebViewCommand.GoBack(tab.id))
            }
            BackNavigationAction.CLOSE_CHILD_TO_PARENT -> {
                val parentId = tab.parentTabId ?: return
                _loginFormTabIds.update { it - tab.id }
                clearAutoDohAttemptsForTab(tab.id)
                _webViewCommands.tryEmit(WebViewCommand.DestroyTab(tab.id))
                val remaining = currentList.filterNot { it.id == tab.id }
                if (remaining.isEmpty()) {
                    val freshHome = BrowserTab(isDesktopMode = settings.value.desktopModeDefault)
                    _tabs.value = listOf(freshHome)
                    _activeTabId.value = freshHome.id
                } else {
                    _tabs.value = remaining
                    _activeTabId.value = if (remaining.any { it.id == parentId }) {
                        parentId
                    } else {
                        remaining.last().id
                    }
                }
                persistTabs()
            }
            BackNavigationAction.GO_HOME -> {
                goHome()
            }
            BackNavigationAction.NONE -> Unit
        }
    }

    fun goForward() {
        val tab = currentTab()
        if (tab.canGoForward) _webViewCommands.tryEmit(WebViewCommand.GoForward(tab.id))
    }

    fun reloadOrStop() {
        val tab = currentTab()
        if (tab.isHome) return
        if (tab.hasRenderCrash || tab.webError != null) {
            clearAutoDohAttemptsForTab(tab.id)
            val targetUrl = tab.webError?.failingUrl?.takeIf { it.isNotBlank() } ?: tab.url
            updateTab(tab.id) {
                it.copy(hasRenderCrash = false, webError = null, isLoading = true, progress = 10)
            }
            _webViewCommands.tryEmit(WebViewCommand.LoadUrlBypassHiddenGuard(tab.id, targetUrl))
            return
        }
        if (tab.isLoading) {
            _webViewCommands.tryEmit(WebViewCommand.StopLoading(tab.id))
        } else {
            clearAutoDohAttemptsForTab(tab.id)
            _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
        }
    }

    fun reloadPage() {
        val tab = currentTab()
        if (tab.isHome) return
        clearAutoDohAttemptsForTab(tab.id)
        if (tab.hasRenderCrash || tab.webError != null) {
            val targetUrl = tab.webError?.failingUrl?.takeIf { it.isNotBlank() } ?: tab.url
            updateTab(tab.id) {
                it.copy(hasRenderCrash = false, webError = null, isLoading = true, progress = 15)
            }
            _webViewCommands.tryEmit(WebViewCommand.LoadUrlBypassHiddenGuard(tab.id, targetUrl))
        } else {
            updateTab(tab.id) { it.copy(webError = null, isLoading = true, progress = 15) }
            _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
        }
    }

    fun toggleDesktopModeForActiveTab() {
        val tab = currentTab()
        val baseUrl = tab.webError?.failingUrl?.takeIf { it.isNotBlank() } ?: tab.url
        val cleanHost = tab.displayHost.lowercase().removePrefix("www.")
        val existingOverride = if (tab.isHome) null else {
            siteSettings.value.firstOrNull { it.host.equals(cleanHost, ignoreCase = true) }
        }
        val currentEffective = existingOverride?.desktopMode ?: tab.isDesktopMode
        val next = !currentEffective
        val nextUrl = if (tab.isHome) tab.url else rewriteUrlForDesktopMode(baseUrl, next)

        updateTab(tab.id) {
            it.copy(
                isDesktopMode = next,
                url = nextUrl,
                webError = null,
                isLoading = !tab.isHome,
                progress = if (tab.isHome) 0 else 15
            )
        }
        if (!tab.isHome) {
            if (existingOverride?.desktopMode != null) {
                viewModelScope.launch(Dispatchers.IO) {
                    repository.upsertSiteSetting(
                        existingOverride.copy(desktopMode = next, updatedAt = System.currentTimeMillis())
                    )
                }
            }
            _webViewCommands.tryEmit(
                WebViewCommand.ApplyDesktopModeAndReload(tab.id, next, nextUrl)
            )
        }
        persistTabs()
        _snackbarMessages.tryEmit(if (next) "Desktop Mode enabled" else "Mobile Mode enabled")
    }

    fun toggleMuteForActiveTab() {
        val tab = currentTab()
        val next = !tab.isMuted
        updateTab(tab.id) { it.copy(isMuted = next) }
        if (!tab.isHome) {
            _webViewCommands.tryEmit(WebViewCommand.SetTabMuted(tab.id, next))
        }
        _snackbarMessages.tryEmit(if (next) "Muted audio for ${tab.displayHost}" else "Unmuted ${tab.displayHost}")
    }

    // WebView callbacks
    fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {
        _loginFormTabIds.update { it - tabId }
        updateTab(tabId) {
            val urlChanged = it.url != url
            it.copy(
                url = url,
                isLoading = true,
                progress = 15,
                canGoBack = canGoBack,
                canGoForward = canGoForward,
                webError = null,
                isElementPickerActive = false,
                blockedCount = if (urlChanged) 0 else it.blockedCount,
                blockedLogs = if (urlChanged) emptyList() else it.blockedLogs,
                capturedResources = if (urlChanged) emptyList() else it.capturedResources,
                lastAccessedAt = System.currentTimeMillis()
            )
        }
    }

    fun onPageLoadError(tabId: String, error: WebLoadError) {
        val failingHost = HiddenLinkGuard.extractHost(error.failingUrl)
            ?.trim()
            ?.lowercase()
            ?.removePrefix("www.")
            ?.takeIf { it.isNotBlank() }
        val attemptKey = failingHost?.let { "$tabId|$it" }
        val canAutoRetry = failingHost != null &&
            attemptKey != null &&
            isTimeoutOrConnectivityFailure(error) &&
            !DohHttpTransport.isFallbackEnabledForHost(failingHost) &&
            hasActiveInternetConnection() &&
            autoDohFallbackAttempted.add(attemptKey)

        if (canAutoRetry) {
            val hostToRetry = failingHost
            DohHttpTransport.enableFallbackForHost(hostToRetry)
            val currentSettings = settings.value
            val effectiveProvider = if (currentSettings.dnsProvider == DnsProvider.SYSTEM) {
                DnsProvider.CLOUDFLARE
            } else {
                currentSettings.dnsProvider
            }
            updateTab(tabId) {
                it.copy(
                    hasRenderCrash = false,
                    webError = null,
                    isLoading = true,
                    progress = 20
                )
            }
            DohTunnelProxy.syncWithWebView(
                provider = effectiveProvider,
                customUrl = currentSettings.customDnsUrl
            ) {
                _webViewCommands.tryEmit(
                    WebViewCommand.LoadUrlBypassHiddenGuard(tabId, error.failingUrl)
                )
            }
            _snackbarMessages.tryEmit("Retrying $failingHost via Cloudflare IPv4 DNS...")
            return
        }

        val upgradedUrl = autoUpgradedTabUrls.remove(tabId)
        val enrichedFallback = error.httpFallbackUrl ?: if (
            upgradedUrl != null &&
            HiddenLinkGuard.urlsLooselyMatch(upgradedUrl, error.failingUrl)
        ) {
            WebSecurityPolicy.downgradeHttpsToHttp(error.failingUrl)
        } else {
            null
        }
        val enrichedError = if (enrichedFallback != error.httpFallbackUrl) {
            error.copy(httpFallbackUrl = enrichedFallback)
        } else {
            error
        }
        updateTab(tabId) {
            it.copy(
                isLoading = false,
                progress = 0,
                webError = enrichedError
            )
        }
    }

    private fun clearAutoDohAttemptsForTab(tabId: String) {
        val prefix = "$tabId|"
        autoDohFallbackAttempted.removeIf { it.startsWith(prefix) }
    }

    private fun hasActiveInternetConnection(): Boolean {
        return runCatching {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return@runCatching true
            val network = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)
    }

    fun onReloadLoopStopped(tabId: String, url: String) {
        updateTab(tabId) {
            it.copy(
                isLoading = false,
                progress = 0
            )
        }
        val host = HiddenLinkGuard.extractHost(url) ?: "this page"
        _snackbarMessages.tryEmit("Paused rapid auto-reload on $host")
    }

    fun retryWithCloudflareDoh(tabId: String) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        val targetUrl = tab.webError?.failingUrl?.takeIf { it.isNotBlank() } ?: tab.url
        val host = runCatching { Uri.parse(targetUrl).host }.getOrNull() ?: tab.displayHost
        DohHttpTransport.enableFallbackForHost(host)
        val currentSettings = settings.value
        val effectiveProvider = if (currentSettings.dnsProvider == DnsProvider.SYSTEM) {
            DnsProvider.CLOUDFLARE
        } else {
            currentSettings.dnsProvider
        }
        updateTab(tabId) {
            it.copy(
                hasRenderCrash = false,
                webError = null,
                isLoading = true,
                progress = 15
            )
        }
        DohTunnelProxy.syncWithWebView(
            provider = effectiveProvider,
            customUrl = currentSettings.customDnsUrl
        ) {
            if (targetUrl.isNotBlank() && targetUrl != HOME_URL) {
                _webViewCommands.tryEmit(WebViewCommand.LoadUrlBypassHiddenGuard(tabId, targetUrl))
            } else {
                _webViewCommands.tryEmit(WebViewCommand.Reload(tabId))
            }
        }
        _snackbarMessages.tryEmit("Retrying via 1.1.1.1 DNS (IPv4)...")
    }

    fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {
        autoUpgradedTabUrls.remove(tabId)
        val safeTitle = title?.takeIf { it.isNotBlank() } ?: url
        updateTab(tabId) {
            it.copy(
                url = url,
                title = safeTitle,
                isLoading = false,
                progress = 100,
                canGoBack = canGoBack,
                canGoForward = canGoForward
            )
        }
        persistTabs()

        val tab = _tabs.value.firstOrNull { it.id == tabId }
        if (tab != null && tab.webError == null && !tab.isIncognito && !url.startsWith("aa://") && !url.startsWith("file://")) {
            val pair = url to safeTitle
            if (lastRecordedHistoryUrl != pair) {
                lastRecordedHistoryUrl = pair
                viewModelScope.launch(Dispatchers.IO) {
                    repository.recordHistory(url, safeTitle)
                }
            }
        }
    }

    fun onProgressChanged(tabId: String, progress: Int) {
        updateTab(tabId) { it.copy(progress = progress, isLoading = progress in 1..99) }
    }

    fun onReceivedTitle(tabId: String, title: String) {
        if (title.isBlank()) return
        updateTab(tabId) { it.copy(title = title) }
    }

    fun onReceivedIcon(tabId: String, icon: Bitmap?) {
        if (icon == null) return
        updateTab(tabId) { it.copy(favicon = icon) }
    }

    fun onNavigationStateChanged(tabId: String, canGoBack: Boolean, canGoForward: Boolean) {
        updateTab(tabId) { it.copy(canGoBack = canGoBack, canGoForward = canGoForward) }
    }

    fun onVisitedHistoryUpdated(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {
        if (url.isBlank() || url == "about:blank" || url.startsWith("chrome-error://")) return
        updateTab(tabId) {
            it.copy(
                url = url,
                canGoBack = canGoBack,
                canGoForward = canGoForward,
                lastAccessedAt = System.currentTimeMillis()
            )
        }
    }

    fun onRequestBlocked(tabId: String, log: BlockedRequestLog) {
        updateTab(tabId) { tab ->
            val updatedLogs = (listOf(log) + tab.blockedLogs).take(40)
            tab.copy(blockedCount = tab.blockedCount + 1, blockedLogs = updatedLogs)
        }
        viewModelScope.launch(Dispatchers.IO) {
            prefsRepo.incrementBlockedCount(1L)
        }
    }

    fun onResourceCaptured(tabId: String, resource: CapturedResource) {
        updateTab(tabId) { tab ->
            if (tab.capturedResources.any { it.url == resource.url }) tab
            else tab.copy(capturedResources = (listOf(resource) + tab.capturedResources).take(140))
        }
    }

    fun onBulkMediaDiscovered(tabId: String, mediaUrls: List<CapturedResource>) {
        if (mediaUrls.isEmpty()) return
        updateTab(tabId) { tab ->
            val existingUrls = tab.capturedResources.map { it.url }.toHashSet()
            val fresh = mediaUrls.filterNot { existingUrls.contains(it.url) }
            if (fresh.isEmpty()) tab
            else tab.copy(capturedResources = (fresh + tab.capturedResources).take(160))
        }
    }

    // Bookmarks, Shortcuts & History
    fun toggleBookmarkForCurrentTab() {
        val tab = currentTab()
        if (tab.isHome) return
        val existing = bookmarks.value.any { it.url == tab.url }
        viewModelScope.launch(Dispatchers.IO) {
            if (existing) {
                repository.removeBookmarkByUrl(tab.url)
                _snackbarMessages.tryEmit("Removed bookmark")
            } else {
                repository.addBookmark(tab.url, tab.title)
                _snackbarMessages.tryEmit("Bookmarked ${tab.displayHost}")
            }
        }
    }

    fun bookmarkAllOpenTabs() {
        val candidates = _tabs.value.filterNot { it.isHome }
        if (candidates.isEmpty()) {
            _snackbarMessages.tryEmit("No web pages open to bookmark")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            repository.addBookmarks(candidates.map { it.url to it.title })
            _snackbarMessages.tryEmit("Bookmarked ${candidates.size} tab(s)")
        }
    }

    fun addCurrentTabToShortcuts() {
        val tab = currentTab()
        if (tab.isHome) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.addShortcut(title = tab.title.ifBlank { tab.displayHost }, url = tab.url)
            _snackbarMessages.tryEmit("Added ${tab.displayHost} to Home shortcuts")
        }
    }

    fun addCustomShortcut(
        title: String,
        rawUrl: String,
        parentFolderId: Long? = null,
        colorArgb: Long = 0L
    ) {
        val resolved = resolveInputToUrl(rawUrl, settings.value.searchEngine)
        if (resolved == HOME_URL) return
        val cleanTitle = title.trim().ifBlank {
            runCatching { Uri.parse(resolved).host?.removePrefix("www.") }.getOrNull() ?: resolved
        }
        viewModelScope.launch(Dispatchers.IO) {
            repository.addShortcut(
                title = cleanTitle,
                url = resolved,
                parentFolderId = parentFolderId,
                colorArgb = colorArgb
            )
            _snackbarMessages.tryEmit("Added \"$cleanTitle\" to Speed Dial")
        }
    }

    fun createSpeedDialFolder(title: String, colorArgb: Long = 0L) {
        val cleanTitle = title.trim().ifBlank { "Folder" }
        viewModelScope.launch(Dispatchers.IO) {
            repository.createSpeedDialFolder(title = cleanTitle, colorArgb = colorArgb)
            _snackbarMessages.tryEmit("Created folder \"$cleanTitle\"")
        }
    }

    fun updateShortcutItem(
        item: ShortcutEntity,
        newTitle: String,
        newRawUrl: String,
        newParentFolderId: Long?,
        newColorArgb: Long
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val resolvedUrl = if (item.isFolder) {
                ""
            } else {
                val candidate = resolveInputToUrl(newRawUrl, settings.value.searchEngine)
                if (candidate == HOME_URL) item.url else candidate
            }
            val cleanTitle = newTitle.trim().ifBlank { item.title }
            repository.updateShortcut(
                item.copy(
                    title = cleanTitle,
                    url = resolvedUrl,
                    parentFolderId = if (item.isFolder) null else newParentFolderId,
                    colorArgb = newColorArgb
                )
            )
            _snackbarMessages.tryEmit("Updated \"$cleanTitle\"")
        }
    }

    fun moveShortcutOrder(itemId: Long, delta: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.moveShortcutOrder(itemId, delta)
        }
    }

    fun reorderTopLevelShortcuts(orderedIds: List<Long>) {
        if (orderedIds.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.reorderShortcuts(parentFolderId = null, orderedIds = orderedIds)
        }
    }

    fun resetDefaultSpeedDials() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.resetDefaultSpeedDials()
            prefsRepo.setSpeedDialSeeded(true)
            _snackbarMessages.tryEmit("Speed Dial reset to defaults")
        }
    }

    fun deleteShortcut(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteShortcut(id)
            _snackbarMessages.tryEmit("Removed from Speed Dial")
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { repository.removeBookmarkById(id) }
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { repository.deleteHistoryItem(id) }
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.clearHistory()
            _snackbarMessages.tryEmit("Browsing history cleared")
        }
    }

    // Page Source, Reader Mode, Save Page, Print, TTS, Video, Element Picker
    fun requestPageSource() {
        val tab = currentTab()
        if (tab.isHome) return
        _webViewCommands.tryEmit(WebViewCommand.ExtractPageSource(tab.id))
    }

    fun onPageSourceExtracted(tabId: String, html: String) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        _pageSource.value = PageSourceData(title = tab.title, url = tab.url, html = html)
        _destination.value = BrowserDestination.PAGE_SOURCE
    }

    fun requestReaderMode() {
        val tab = currentTab()
        if (tab.isHome) return
        _webViewCommands.tryEmit(WebViewCommand.ExtractReaderMode(tab.id))
    }

    fun onReaderArticleExtracted(article: ReaderArticle) {
        if (article.paragraphs.isEmpty()) {
            _snackbarMessages.tryEmit("No readable article detected on this page")
            return
        }
        _readerArticle.value = article
        _destination.value = BrowserDestination.READER_MODE
    }

    fun requestReadAloud() {
        val tab = currentTab()
        if (tab.isHome) return
        _webViewCommands.tryEmit(WebViewCommand.ExtractTextForTts(tab.id))
    }

    fun onTextExtractedForTts(title: String, text: String) {
        if (text.isBlank()) {
            _snackbarMessages.tryEmit("No readable text found on this page")
            return
        }
        ttsManager.speak(title, text)
    }

    fun saveCurrentPageOffline() {
        val tab = currentTab()
        if (tab.isHome) return
        val dir = File(app.filesDir, "saved_pages").apply { mkdirs() }
        val safeName = tab.displayHost.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val file = File(dir, "${safeName}_${System.currentTimeMillis()}.mht")
        _webViewCommands.tryEmit(WebViewCommand.SaveWebArchive(tab.id, file.absolutePath))
    }

    fun onWebArchiveSaved(tabId: String, savedPath: String?) {
        if (savedPath.isNullOrBlank()) {
            _snackbarMessages.tryEmit("Could not save offline copy of this page")
            return
        }
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        val size = File(savedPath).length()
        viewModelScope.launch(Dispatchers.IO) {
            repository.addSavedPage(
                SavedPageEntity(
                    title = tab.title.ifBlank { tab.displayHost },
                    url = tab.url,
                    filePath = savedPath,
                    fileSizeBytes = size
                )
            )
            _snackbarMessages.tryEmit("Page saved for offline reading")
        }
    }

    fun openSavedPage(page: SavedPageEntity) {
        val fileUri = Uri.fromFile(File(page.filePath)).toString()
        openUrlInNewTab(fileUri, incognito = false, switchToTab = true)
    }

    fun deleteSavedPage(page: SavedPageEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { File(page.filePath).delete() }
            repository.deleteSavedPage(page.id)
        }
    }

    fun requestPrintCurrentPage() {
        val tab = currentTab()
        if (tab.isHome) return
        _webViewCommands.tryEmit(WebViewCommand.PrintPage(tab.id, tab.title.ifBlank { tab.displayHost }))
    }

    fun forceVideoFullscreen() {
        val tab = currentTab()
        if (tab.isHome) return
        _webViewCommands.tryEmit(WebViewCommand.ForceVideoFullscreen(tab.id))
    }

    fun toggleElementPicker() {
        val tab = currentTab()
        if (tab.isHome) return
        val next = !tab.isElementPickerActive
        updateTab(tab.id) { it.copy(isElementPickerActive = next) }
        _webViewCommands.tryEmit(WebViewCommand.ToggleElementPicker(tab.id, next))
        if (next) {
            _snackbarMessages.tryEmit("Tap any element on the page to hide it")
        }
    }

    fun onElementPickedToHide(tabId: String, host: String, selector: String) {
        val cleanHost = host.lowercase().removePrefix("www.")
        updateTab(tabId) { it.copy(isElementPickerActive = false) }
        if (cleanHost.isBlank() || selector.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.addCosmeticRule(cleanHost, selector)
            _snackbarMessages.tryEmit("Element hidden on $cleanHost")
        }
    }

    fun deleteCosmeticRule(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { repository.deleteCosmeticRule(id) }
    }

    fun translateCurrentPage(targetLangCode: String) {
        val tab = currentTab()
        if (tab.isHome) return
        val encoded = URLEncoder.encode(tab.url, "UTF-8")
        val translateUrl = "https://translate.google.com/translate?sl=auto&tl=$targetLangCode&u=$encoded"
        submitOmniboxInput(translateUrl)
    }

    fun importCookiesForCurrentSite(rawCookieHeader: String) {
        val tab = currentTab()
        if (tab.isHome) {
            _snackbarMessages.tryEmit("Open a website first to import cookies for its domain")
            return
        }
        val lines = rawCookieHeader.split(';', '\n')
            .map { it.trim() }
            .filter { it.contains('=') && !it.startsWith("#") }
        if (lines.isEmpty()) {
            _snackbarMessages.tryEmit("No valid name=value cookies found")
            return
        }
        runCatching {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            lines.forEach { cookie ->
                cm.setCookie(tab.url, cookie)
            }
            cm.flush()
        }.onSuccess {
            _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
            _snackbarMessages.tryEmit("Imported ${lines.size} cookie(s) for ${tab.displayHost}")
        }.onFailure {
            _snackbarMessages.tryEmit("Unable to import cookies right now")
        }
    }

    // Userscripts, Passwords, Custom Ad Rules, Site Settings
    fun saveUserscript(script: UserscriptEntity) {
        viewModelScope.launch(Dispatchers.IO) { repository.saveUserscript(script) }
    }

    fun deleteUserscript(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { repository.deleteUserscript(id) }
    }

    fun saveCredential(credential: SavedCredentialEntity) {
        viewModelScope.launch(Dispatchers.IO) { repository.saveCredential(credential) }
    }

    fun deleteCredential(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { repository.deleteCredential(id) }
    }

    fun onLoginFormPresence(tabId: String, hasPasswordField: Boolean) {
        _loginFormTabIds.update { set ->
            if (hasPasswordField) set + tabId else set - tabId
        }
    }

    fun onLoginSubmitted(tabId: String, pageUrl: String, username: String, password: String) {
        val tab = _tabs.value.firstOrNull { it.id == tabId }
        if (tab?.isIncognito == true) return
        if (password.isBlank()) return
        if (!pageUrl.startsWith("http://", true) && !pageUrl.startsWith("https://", true)) return

        val host = runCatching { Uri.parse(pageUrl).host?.lowercase()?.removePrefix("www.") }.getOrNull()
            ?: return
        if (host.isBlank()) return
        val cleanUser = username.trim()

        val existing = credentials.value.firstOrNull {
            it.host.equals(host, ignoreCase = true) && it.username == cleanUser
        }
        if (existing != null && existing.password == password) {
            return
        }

        _pendingCredentialPrompt.value = PendingCredentialPrompt(
            host = host,
            url = pageUrl,
            username = cleanUser,
            password = password,
            existingCredentialId = existing?.id
        )
    }

    fun confirmSavePendingCredential(editedHost: String, editedUsername: String, editedPassword: String) {
        val prompt = _pendingCredentialPrompt.value ?: return
        val cleanHost = editedHost.trim().lowercase().removePrefix("www.")
        val cleanUser = editedUsername.trim()
        if (cleanHost.isBlank() || cleanUser.isBlank() || editedPassword.isBlank()) {
            _pendingCredentialPrompt.value = null
            return
        }
        val entity = SavedCredentialEntity(
            id = prompt.existingCredentialId ?: 0L,
            host = cleanHost,
            url = prompt.url,
            username = cleanUser,
            password = editedPassword,
            updatedAt = System.currentTimeMillis()
        )
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveCredential(entity)
        }
        _pendingCredentialPrompt.value = null
        _snackbarMessages.tryEmit(
            if (prompt.existingCredentialId != null) "Updated password for $cleanHost"
            else "Saved login for $cleanHost"
        )
    }

    fun dismissPendingCredential() {
        _pendingCredentialPrompt.value = null
    }

    fun autofillCredentialInActiveTab(credential: SavedCredentialEntity) {
        val tab = currentTab()
        if (tab.isHome) {
            _snackbarMessages.tryEmit("Open a login page first to autofill")
            return
        }
        _destination.value = BrowserDestination.BROWSER
        _webViewCommands.tryEmit(
            WebViewCommand.AutofillLogin(tab.id, credential.username, credential.password)
        )
        _snackbarMessages.tryEmit("Filled credentials for ${credential.host}")
    }

    // Document Reader (PDF, Word, Excel, PowerPoint) & HTML Preview
    fun openHtmlPreview(
        title: String = "HTML Preview",
        html: String? = null,
        baseUrl: String? = null
    ) {
        if (html != null) {
            _htmlPreviewState.value = HtmlPreviewState(
                title = title.ifBlank { "HTML Preview" },
                html = html,
                baseUrl = baseUrl
            )
        }
        _destination.value = BrowserDestination.HTML_PREVIEW
    }

    fun updateHtmlPreviewCode(html: String) {
        _htmlPreviewState.update { it.copy(html = html) }
    }

    fun openHtmlPreviewFromUri(uri: Uri, nameHint: String? = null) {
        val displayTitle = nameHint?.takeIf { it.isNotBlank() }
            ?: DocumentParser.resolveDisplayName(app, uri, fallback = "preview.html")
        _destination.value = BrowserDestination.HTML_PREVIEW
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val maxBytes = 2 * 1024 * 1024
                val rawBytes = app.contentResolver.openInputStream(uri)?.use { stream ->
                    val buffer = ByteArray(8192)
                    val out = java.io.ByteArrayOutputStream()
                    var total = 0
                    while (total < maxBytes) {
                        val read = stream.read(buffer, 0, minOf(buffer.size, maxBytes - total))
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        total += read
                    }
                    out.toByteArray()
                } ?: error("Cannot read HTML file")
                val htmlContent = String(rawBytes, Charsets.UTF_8)
                _htmlPreviewState.value = HtmlPreviewState(
                    title = displayTitle,
                    html = htmlContent,
                    baseUrl = null
                )
            }.onFailure { err ->
                _snackbarMessages.tryEmit("Failed to open HTML: ${err.localizedMessage ?: "Error"}")
            }
        }
    }

    fun openDocumentUri(uri: Uri, mimeType: String? = null, nameHint: String? = null) {
        val displayTitle = nameHint?.takeIf { it.isNotBlank() }
            ?: DocumentParser.resolveDisplayName(app, uri)
        val resolvedHintMime = mimeType?.takeIf { it.isNotBlank() }
            ?: app.contentResolver.getType(uri)
        if (HtmlPreviewUtils.isHtmlDocument(displayTitle, resolvedHintMime)) {
            openHtmlPreviewFromUri(uri, displayTitle)
            return
        }
        _documentReaderState.value = DocumentReaderState.Loading(displayTitle)
        _destination.value = BrowserDestination.DOCUMENT_READER

        viewModelScope.launch(Dispatchers.IO) {
            val resolvedMime = resolvedHintMime ?: "*/*"
            val parsed = DocumentParser.parseUri(
                context = app,
                uri = uri,
                mimeTypeHint = resolvedMime,
                nameHint = displayTitle
            )
            parsed.onSuccess { doc ->
                _documentReaderState.value = DocumentReaderState.Ready(
                    document = doc,
                    sourceUri = uri,
                    mimeType = resolvedMime
                )
            }.onFailure { err ->
                _documentReaderState.value = DocumentReaderState.Error(
                    title = displayTitle,
                    message = err.localizedMessage ?: "Unsupported or corrupted document",
                    sourceUri = uri,
                    mimeType = resolvedMime
                )
            }
        }
    }

    fun openDocumentReaderEmpty() {
        _destination.value = BrowserDestination.DOCUMENT_READER
    }

    fun addCustomAdRule(pattern: String, isWhitelist: Boolean) {
        if (pattern.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) { repository.addCustomAdRule(pattern, isWhitelist) }
    }

    fun deleteCustomAdRule(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { repository.deleteCustomAdRule(id) }
    }

    fun upsertSiteSetting(setting: SiteSettingEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val prev = siteSettings.value.firstOrNull { it.host.equals(setting.host, ignoreCase = true) }
            repository.upsertSiteSetting(setting)
            if (setting.allowAds) {
                prefsRepo.setAllowlistHost(setting.host, true)
            } else if (shouldRemoveAllowlistOnSiteSettingUpsert(prevAllowAds = prev?.allowAds == true, newAllowAds = setting.allowAds)) {
                prefsRepo.removeAllowlistHost(setting.host)
            }
            val tab = currentTab()
            val normTabHost = tab.displayHost.trim().lowercase().removePrefix("www.")
            val normSettingHost = setting.host.trim().lowercase().removePrefix("www.")
            if (!tab.isHome && normTabHost.isNotEmpty() && normTabHost == normSettingHost) {
                val targetDesktop = setting.desktopMode ?: tab.isDesktopMode
                val targetUrl = rewriteUrlForDesktopMode(tab.url, targetDesktop)
                updateTab(tab.id) { it.copy(isDesktopMode = targetDesktop, url = targetUrl) }
                _webViewCommands.tryEmit(
                    WebViewCommand.ApplyDesktopModeAndReload(tab.id, targetDesktop, targetUrl)
                )
            }
        }
    }

    fun deleteSiteSetting(host: String) {
        viewModelScope.launch(Dispatchers.IO) { repository.deleteSiteSetting(host) }
    }

    // Chrome Extensions
    fun installExtensionFromChromeStore(idOrUrl: String) {
        if (_installingExtensionId.value != null) return
        val extracted = ChromeExtensionManager.extractChromeExtensionId(idOrUrl) ?: "custom"
        _installingExtensionId.value = extracted
        viewModelScope.launch {
            val result = ChromeExtensionManager.installFromChromeWebStore(app, idOrUrl)
            result.onSuccess { entity ->
                launch(Dispatchers.IO) { repository.upsertExtension(entity) }
                _snackbarMessages.tryEmit("Installed extension: ${entity.name}")
                val tab = currentTab()
                if (!tab.isHome) _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
            }.onFailure { err ->
                _snackbarMessages.tryEmit("Extension install failed: ${err.localizedMessage ?: "Network error"}")
            }
            _installingExtensionId.value = null
        }
    }

    fun installExtensionFromLocalUri(uri: Uri) {
        if (_installingExtensionId.value != null) return
        _installingExtensionId.value = "local"
        viewModelScope.launch {
            val result = ChromeExtensionManager.installFromLocalUri(app, uri)
            result.onSuccess { entity ->
                launch(Dispatchers.IO) { repository.upsertExtension(entity) }
                _snackbarMessages.tryEmit("Installed extension: ${entity.name}")
                val tab = currentTab()
                if (!tab.isHome) _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
            }.onFailure { err ->
                _snackbarMessages.tryEmit("Invalid extension package: ${err.localizedMessage ?: "Error"}")
            }
            _installingExtensionId.value = null
        }
    }

    fun installExtensionFromCrxUrl(packageUrl: String) {
        if (_installingExtensionId.value != null) return
        _installingExtensionId.value = ChromeExtensionManager.extractChromeExtensionId(packageUrl) ?: "crx"
        viewModelScope.launch {
            val result = ChromeExtensionManager.installFromDirectPackageUrl(app, packageUrl)
            result.onSuccess { entity ->
                launch(Dispatchers.IO) { repository.upsertExtension(entity) }
                _snackbarMessages.tryEmit("Installed extension: ${entity.name}")
                val tab = currentTab()
                if (!tab.isHome) _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
            }.onFailure { err ->
                _snackbarMessages.tryEmit("CRX install failed: ${err.localizedMessage ?: "Error"}")
            }
            _installingExtensionId.value = null
        }
    }

    fun setExtensionEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            if (!enabled) {
                ExtensionRuntimeBus.deactivateExtension(app, id)
            }
            repository.setExtensionEnabled(id, enabled)
            val tab = currentTab()
            if (!tab.isHome) _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
        }
    }

    fun uninstallExtension(ext: ExtensionEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            ExtensionRuntimeBus.clearExtensionPersistentState(app, ext.id)
            ChromeExtensionManager.uninstallExtensionFiles(ext.installDir)
            repository.deleteExtension(ext.id)
            _snackbarMessages.tryEmit("Removed ${ext.name}")
        }
    }

    fun sendExtensionMessageToActiveTab(extId: String, messageJson: String) {
        val tab = currentTab()
        if (!tab.isHome) {
            _webViewCommands.tryEmit(
                WebViewCommand.DispatchExtensionMessage(tab.id, extId, messageJson)
            )
        }
    }

    fun evaluateExtensionJs(tabId: String, jsCode: String) {
        if (jsCode.isNotBlank()) {
            _webViewCommands.tryEmit(WebViewCommand.EvaluateExtensionJs(tabId, jsCode))
        }
    }

    // Downloads
    fun startDownload(
        url: String,
        userAgent: String? = null,
        contentDisposition: String? = null,
        mimeType: String? = null
    ) {
        val result = BrowserDownloadHelper.prepareDownloadEntity(
            context = app,
            url = url,
            contentDisposition = contentDisposition,
            mimeType = mimeType
        )
        result.onSuccess { entity ->
            viewModelScope.launch(Dispatchers.IO) {
                val id = repository.insertDownload(entity)
                launchInAppDownload(
                    downloadId = id,
                    entity = entity.copy(id = id),
                    userAgent = userAgent
                )
            }
            _snackbarMessages.tryEmit("Downloading ${entity.fileName}")
        }.onFailure { err ->
            _snackbarMessages.tryEmit("Download failed: ${err.localizedMessage ?: "Invalid URL"}")
        }
    }

    private fun launchInAppDownload(
        downloadId: Long,
        entity: DownloadEntity,
        userAgent: String?
    ) {
        activeDownloadJobs[downloadId]?.cancel()
        val job = viewModelScope.launch(Dispatchers.IO) {
            val targetFile = BrowserDownloadHelper.resolveLocalFile(app, entity)
                ?: File(
                    BrowserDownloadHelper.downloadsDir(app),
                    BrowserDownloadHelper.sanitizeFileName(entity.fileName)
                )
            val fileUri = Uri.fromFile(targetFile).toString()
            repository.updateDownloadProgress(
                id = downloadId,
                downloadedBytes = if (targetFile.exists()) targetFile.length() else entity.downloadedBytes,
                totalBytes = entity.totalBytes,
                status = DownloadStatus.RUNNING.name,
                localUri = fileUri
            )

            val outcome = BrowserDownloadHelper.downloadWithResume(
                context = app,
                url = entity.url,
                targetFile = targetFile,
                userAgent = userAgent,
                onProgress = { downloaded, total ->
                    repository.updateDownloadProgress(
                        id = downloadId,
                        downloadedBytes = downloaded,
                        totalBytes = total,
                        status = DownloadStatus.RUNNING.name,
                        localUri = fileUri
                    )
                },
                onPaused = { savedBytes, total ->
                    repository.updateDownloadProgress(
                        id = downloadId,
                        downloadedBytes = savedBytes,
                        totalBytes = if (total > 0L) total else entity.totalBytes,
                        status = DownloadStatus.PAUSED.name,
                        localUri = fileUri
                    )
                }
            )

            outcome.onSuccess { (finalBytes, finalTotal) ->
                repository.updateDownloadProgress(
                    id = downloadId,
                    downloadedBytes = finalBytes,
                    totalBytes = finalTotal,
                    status = DownloadStatus.SUCCESSFUL.name,
                    localUri = fileUri
                )
                val latestName = repository.getDownloadByIdOnce(downloadId)?.fileName ?: targetFile.name
                _snackbarMessages.tryEmit("Downloaded $latestName")
            }.onFailure { err ->
                if (err !is CancellationException) {
                    val savedBytes = if (targetFile.exists()) targetFile.length() else entity.downloadedBytes
                    repository.updateDownloadProgress(
                        id = downloadId,
                        downloadedBytes = savedBytes,
                        totalBytes = entity.totalBytes,
                        status = DownloadStatus.FAILED.name,
                        localUri = fileUri
                    )
                    _snackbarMessages.tryEmit("Download paused/failed: ${err.localizedMessage ?: "Network error"}")
                }
            }
        }
        activeDownloadJobs[downloadId] = job
        job.invokeOnCompletion {
            activeDownloadJobs.remove(downloadId, job)
        }
    }

    fun pauseDownload(item: DownloadEntity) {
        if (item.systemDownloadId > 0L) {
            BrowserDownloadHelper.removeSystemDownload(app, item.systemDownloadId)
            viewModelScope.launch(Dispatchers.IO) {
                repository.updateDownloadProgress(
                    id = item.id,
                    downloadedBytes = item.downloadedBytes,
                    totalBytes = item.totalBytes,
                    status = DownloadStatus.PAUSED.name,
                    localUri = item.localUri
                )
            }
            _snackbarMessages.tryEmit("Paused ${item.fileName}")
            return
        }
        activeDownloadJobs.remove(item.id)?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            val latest = repository.getDownloadByIdOnce(item.id) ?: item
            val fileLen = BrowserDownloadHelper.resolveLocalFile(app, latest)?.length() ?: latest.downloadedBytes
            repository.updateDownloadProgress(
                id = latest.id,
                downloadedBytes = fileLen,
                totalBytes = latest.totalBytes,
                status = DownloadStatus.PAUSED.name,
                localUri = latest.localUri
            )
        }
        _snackbarMessages.tryEmit("Paused ${item.fileName}")
    }

    fun resumeDownload(item: DownloadEntity) {
        if (item.systemDownloadId > 0L) {
            BrowserDownloadHelper.removeSystemDownload(app, item.systemDownloadId)
            viewModelScope.launch(Dispatchers.IO) { repository.deleteDownload(item.id) }
            startDownload(url = item.url, mimeType = item.mimeType)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val latest = repository.getDownloadByIdOnce(item.id) ?: item
            launchInAppDownload(
                downloadId = latest.id,
                entity = latest,
                userAgent = null
            )
        }
        _snackbarMessages.tryEmit("Resuming ${item.fileName}")
    }

    fun retryDownload(item: DownloadEntity) = resumeDownload(item)

    fun renameDownload(item: DownloadEntity, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val runningJob = activeDownloadJobs.remove(item.id)
            val wasRunning = runningJob?.isActive == true
            if (runningJob != null && wasRunning) {
                runningJob.cancelAndJoin()
            }
            val latest = repository.getDownloadByIdOnce(item.id) ?: item
            val (finalName, finalUri) = BrowserDownloadHelper.renameDownloadFile(app, latest, trimmed)
            repository.updateDownloadFileNameAndUri(latest.id, finalName, finalUri)
            _snackbarMessages.tryEmit("Renamed to $finalName")
            if (wasRunning) {
                val updated = repository.getDownloadByIdOnce(latest.id) ?: latest.copy(
                    fileName = finalName,
                    localUri = finalUri
                )
                launchInAppDownload(updated.id, updated, null)
            }
        }
    }

    fun deleteDownload(item: DownloadEntity) {
        activeDownloadJobs.remove(item.id)?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            BrowserDownloadHelper.deleteDownloadFiles(app, item)
            repository.deleteDownload(item.id)
            _snackbarMessages.tryEmit("Deleted ${item.fileName}")
        }
    }

    fun copyDownloadLink(item: DownloadEntity) {
        val copied = runCatching {
            val cb = app.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return@runCatching false
            cb.setPrimaryClip(ClipData.newPlainText("Download URL", item.url))
            true
        }.getOrDefault(false)
        if (copied) {
            _snackbarMessages.tryEmit("Download link copied to clipboard")
        } else {
            _snackbarMessages.tryEmit("Clipboard unavailable")
        }
    }

    fun clearCompletedDownloads() {
        viewModelScope.launch(Dispatchers.IO) { repository.clearCompletedDownloads() }
    }

    fun openDownload(item: DownloadEntity) {
        val isHtml = HtmlPreviewUtils.isHtmlDocument(item.fileName, item.mimeType)
        if (isHtml || DocumentParser.detectDocumentKind(item.fileName, item.mimeType) != DocumentKind.UNKNOWN) {
            val localFile = BrowserDownloadHelper.resolveLocalFile(app, item)
            if (localFile != null && localFile.exists()) {
                if (isHtml) {
                    openHtmlPreviewFromUri(Uri.fromFile(localFile), item.fileName)
                } else {
                    openDocumentUri(
                        uri = Uri.fromFile(localFile),
                        mimeType = item.mimeType,
                        nameHint = item.fileName
                    )
                }
                return
            }
            val parsedUri = item.localUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
            if (parsedUri != null) {
                if (isHtml) {
                    openHtmlPreviewFromUri(parsedUri, item.fileName)
                } else {
                    openDocumentUri(
                        uri = parsedUri,
                        mimeType = item.mimeType,
                        nameHint = item.fileName
                    )
                }
                return
            }
        }
        if (!BrowserDownloadHelper.openDownloadedFile(app, item)) {
            _snackbarMessages.tryEmit("No app found to open ${item.fileName}")
        }
    }

    fun shareDownload(item: DownloadEntity) {
        if (!BrowserDownloadHelper.shareDownloadedFile(app, item)) {
            _snackbarMessages.tryEmit("Unable to share ${item.fileName}")
        }
    }

    private fun observeDownloadsForPolling() {
        viewModelScope.launch {
            downloads.collect { list ->
                val hasActiveLegacy = list.any {
                    it.systemDownloadId > 0L && (
                        it.status == DownloadStatus.PENDING.name ||
                            it.status == DownloadStatus.RUNNING.name ||
                            it.status == DownloadStatus.PAUSED.name
                        )
                }
                if (hasActiveLegacy) startDownloadPollingIfNeeded()
            }
        }
    }

    private fun startDownloadPollingIfNeeded() {
        if (downloadPollerJob?.isActive == true) return
        downloadPollerJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val activeLegacy = repository.getActiveDownloadsOnce().filter { it.systemDownloadId > 0L }
                if (activeLegacy.isEmpty()) break
                activeLegacy.forEach { item ->
                    val sysState = BrowserDownloadHelper.queryDownloadState(app, item.systemDownloadId)
                    if (sysState != null) {
                        repository.updateDownloadProgress(
                            id = item.id,
                            downloadedBytes = sysState.downloadedBytes,
                            totalBytes = sysState.totalBytes,
                            status = sysState.status.name,
                            localUri = sysState.localUri
                        )
                    } else {
                        repository.updateDownloadProgress(
                            id = item.id,
                            downloadedBytes = item.downloadedBytes,
                            totalBytes = item.totalBytes,
                            status = DownloadStatus.FAILED.name,
                            localUri = item.localUri
                        )
                    }
                }
                delay(650L)
            }
        }
    }

    // Find in page
    fun findInPage(query: String) {
        _webViewCommands.tryEmit(WebViewCommand.FindInPage(currentTab().id, query))
    }

    fun findNext(forward: Boolean) {
        _webViewCommands.tryEmit(WebViewCommand.FindNext(currentTab().id, forward))
    }

    fun clearFindInPage() {
        _findMatchCounts.value = 0 to 0
        _webViewCommands.tryEmit(WebViewCommand.ClearFind(currentTab().id))
    }

    fun onFindMatchesUpdated(activeOrdinal: Int, total: Int) {
        _findMatchCounts.value = (if (total > 0) activeOrdinal + 1 else 0) to total
    }

    // Settings & Privacy
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    fun setOledBlackMode(enabled: Boolean) = viewModelScope.launch { prefsRepo.setOledBlackMode(enabled) }
    fun setThemeAccent(accent: ThemeAccent) = viewModelScope.launch { prefsRepo.setThemeAccent(accent) }
    fun setCustomAccentArgb(argb: Long) = viewModelScope.launch { prefsRepo.setCustomAccentArgb(argb) }
    fun setWallpaperStyle(style: WallpaperStyle) = viewModelScope.launch { prefsRepo.setWallpaperStyle(style) }
    fun setWallpaperDim(dim: Float) = viewModelScope.launch { prefsRepo.setWallpaperDim(dim) }
    fun setWallpaperBlur(blur: Float) = viewModelScope.launch { prefsRepo.setWallpaperBlur(blur) }
    fun setAnimatedWallpaper(enabled: Boolean) = viewModelScope.launch { prefsRepo.setAnimatedWallpaper(enabled) }
    fun setAnimationStyle(style: AnimationStyle) = viewModelScope.launch { prefsRepo.setAnimationStyle(style) }
    fun setIconEffect(effect: BrowserIconEffect) = viewModelScope.launch {
        prefsRepo.setIconEffect(effect)
        AppIconManager.applyLauncherAppIcon(app, effect)
        _snackbarMessages.tryEmit("App icon updated to ${effect.label}")
    }
    fun setUiTextScale(scale: Float) = viewModelScope.launch { prefsRepo.setUiTextScale(scale) }
    fun setWebTextZoom(zoom: Int) = viewModelScope.launch { prefsRepo.setWebTextZoom(zoom) }
    fun setTextStyleOption(option: TextStyleOption) = viewModelScope.launch { prefsRepo.setTextStyleOption(option) }
    fun setCornerStyle(style: CornerStyle) = viewModelScope.launch { prefsRepo.setCornerStyle(style) }
    fun setSurfaceOpacity(opacity: Float) = viewModelScope.launch { prefsRepo.setSurfaceOpacity(opacity) }
    fun setBottomAddressBar(enabled: Boolean) = viewModelScope.launch { prefsRepo.setBottomAddressBar(enabled) }
    fun setSingleLineToolbar(enabled: Boolean) = viewModelScope.launch { prefsRepo.setSingleLineToolbar(enabled) }
    fun setShowNavBack(enabled: Boolean) = viewModelScope.launch { prefsRepo.setShowNavBack(enabled) }
    fun setShowNavForward(enabled: Boolean) = viewModelScope.launch { prefsRepo.setShowNavForward(enabled) }
    fun setShowNavHome(enabled: Boolean) = viewModelScope.launch { prefsRepo.setShowNavHome(enabled) }
    fun setShowNavDownload(enabled: Boolean) = viewModelScope.launch { prefsRepo.setShowNavDownload(enabled) }

    fun setCustomWallpaperFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val wallDir = File(app.filesDir, "wallpapers").apply { mkdirs() }
                wallDir.listFiles()?.forEach { runCatching { it.delete() } }
                val dest = File(wallDir, "custom_wallpaper_${System.currentTimeMillis()}.jpg")
                app.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } ?: error("Unable to open selected image")
                prefsRepo.setCustomWallpaperPath(dest.absolutePath)
                _snackbarMessages.tryEmit("Custom wallpaper applied")
            }.onFailure { err ->
                _snackbarMessages.tryEmit("Failed to load wallpaper: ${err.localizedMessage ?: "Error"}")
            }
        }
    }

    fun applyThemePreset(
        themeMode: ThemeMode,
        oledBlackMode: Boolean,
        themeAccent: ThemeAccent,
        wallpaperStyle: WallpaperStyle,
        animatedWallpaper: Boolean,
        animationStyle: AnimationStyle,
        textStyleOption: TextStyleOption,
        cornerStyle: CornerStyle
    ) = viewModelScope.launch {
        prefsRepo.applyThemePreset(
            themeMode = themeMode,
            oledBlackMode = oledBlackMode,
            themeAccent = themeAccent,
            wallpaperStyle = wallpaperStyle,
            animatedWallpaper = animatedWallpaper,
            animationStyle = animationStyle,
            textStyleOption = textStyleOption,
            cornerStyle = cornerStyle
        )
        _snackbarMessages.tryEmit("Theme preset applied")
    }

    fun resetThemeToDefaults() = viewModelScope.launch {
        prefsRepo.resetThemeToDefaults()
        AppIconManager.applyLauncherAppIcon(app, BrowserIconEffect.NORMAL)
        _snackbarMessages.tryEmit("Theme reset to defaults")
    }

    // Equalizer (8/16/20-band, 30+ presets) & 3D Surround Speakers
    fun refreshAudioEffects() {
        app.audioEffectManager.applyConfig(_liveEqOverlay.value ?: settings.value.audioEffectConfig)
        app.audioEffectManager.refreshActivePlayback()
    }

    private fun currentAudioConfig(): AudioEffectConfig =
        _liveEqOverlay.value ?: settings.value.audioEffectConfig

    private fun updateAudioConfigLiveDebounced(transform: (AudioEffectConfig) -> AudioEffectConfig) {
        val next = transform(currentAudioConfig())
        _liveEqOverlay.value = next
        app.audioEffectManager.applyConfig(next)
        eqPersistJob?.cancel()
        eqPersistJob = viewModelScope.launch {
            delay(160L)
            prefsRepo.updateAudioEffectConfig { next }
            _liveEqOverlay.update { cur -> if (cur == next) null else cur }
        }
    }

    private fun updateAudioConfigImmediate(transform: (AudioEffectConfig) -> AudioEffectConfig) {
        eqPersistJob?.cancel()
        eqPersistJob = null
        val next = transform(currentAudioConfig())
        _liveEqOverlay.value = next
        app.audioEffectManager.applyConfig(next)
        viewModelScope.launch {
            prefsRepo.updateAudioEffectConfig { next }
            _liveEqOverlay.update { cur -> if (cur == next) null else cur }
        }
    }

    fun setEqEnabled(enabled: Boolean) {
        updateAudioConfigImmediate { it.copy(enabled = enabled) }
    }

    fun setEqBandCount(bandCount: EqBandCount) {
        updateAudioConfigImmediate { it.copy(bandCount = bandCount) }
    }

    fun updateEqBandGain(bandIndex: Int, gainDb: Float) {
        updateAudioConfigLiveDebounced { cfg ->
            val updated20 = AudioDspMath.applyBandEditTo20Curve(
                current20Db = cfg.bands20Db,
                mode = cfg.bandCount,
                bandIndex = bandIndex,
                newDb = gainDb
            )
            cfg.copy(presetId = "custom", bands20Db = updated20)
        }
    }

    fun selectEqPreset(preset: EqPreset) {
        updateAudioConfigImmediate { cfg ->
            cfg.copy(
                enabled = true,
                presetId = preset.id,
                bands20Db = AudioDspMath.normalizeBands20(preset.bands20Db),
                bassBoost = clampEffectUnit(preset.bassBoost),
                virtualizer3D = clampEffectUnit(preset.virtualizer3D),
                loudnessGain = clampEffectUnit(preset.loudnessGain),
                reverbRoom = preset.reverbRoom,
                speakerMask = preset.speakerMask and 0xFF
            )
        }
    }

    fun saveCustomEqPreset(name: String) {
        val cleanName = name.trim().ifBlank { "Custom Studio" }.take(36)
        val newId = "user_${System.currentTimeMillis()}"
        updateAudioConfigImmediate { cfg ->
            val newPreset = EqPreset(
                id = newId,
                name = cleanName,
                category = "Saved",
                bands20Db = AudioDspMath.normalizeBands20(cfg.bands20Db),
                bassBoost = cfg.bassBoost,
                virtualizer3D = cfg.virtualizer3D,
                loudnessGain = cfg.loudnessGain,
                reverbRoom = cfg.reverbRoom,
                speakerMask = cfg.speakerMask,
                isUserSaved = true
            )
            val withoutSameName = cfg.customPresets.filterNot {
                it.name.equals(cleanName, ignoreCase = true)
            }
            cfg.copy(
                presetId = newId,
                customPresets = (listOf(newPreset) + withoutSameName).take(20)
            )
        }
        _snackbarMessages.tryEmit("Saved preset \"$cleanName\"")
    }

    fun deleteCustomEqPreset(presetId: String) {
        updateAudioConfigImmediate { cfg ->
            val nextCustom = cfg.customPresets.filterNot { it.id == presetId }
            val nextPresetId = if (cfg.presetId == presetId) "custom" else cfg.presetId
            cfg.copy(customPresets = nextCustom, presetId = nextPresetId)
        }
    }

    fun toggleSurroundSpeaker(speaker: SurroundSpeaker) {
        updateAudioConfigImmediate { cfg ->
            cfg.copy(speakerMask = AudioDspMath.toggleSpeakerMask(cfg.speakerMask, speaker))
        }
    }

    fun setSurroundSpeakerMask(mask: Int) {
        updateAudioConfigImmediate { cfg ->
            cfg.copy(speakerMask = mask and 0xFF)
        }
    }

    fun setEqBassBoost(value: Float) {
        updateAudioConfigLiveDebounced { cfg ->
            cfg.copy(bassBoost = clampEffectUnit(value))
        }
    }

    fun setEqVirtualizer3D(value: Float) {
        updateAudioConfigLiveDebounced { cfg ->
            cfg.copy(virtualizer3D = clampEffectUnit(value))
        }
    }

    fun setEqLoudnessGain(value: Float) {
        updateAudioConfigLiveDebounced { cfg ->
            cfg.copy(loudnessGain = clampEffectUnit(value))
        }
    }

    fun setEqReverbRoom(room: ReverbRoom) {
        updateAudioConfigImmediate { cfg ->
            cfg.copy(reverbRoom = room)
        }
    }

    fun setEqDspEngine(engine: EqDspEngine) {
        updateAudioConfigImmediate { cfg ->
            cfg.copy(dspEngine = engine)
        }
    }

    fun toggleAudioPreview() {
        if (!currentAudioConfig().enabled) {
            setEqEnabled(true)
        }
        audioPreviewPlayer.toggle()
    }

    fun stopAudioPreview() {
        audioPreviewPlayer.stop()
    }

    fun resetEqAnd3D() {
        val flat = BUILT_IN_EQ_PRESETS.first { it.id == "flat" }
        updateAudioConfigImmediate { cfg ->
            AudioEffectConfig(
                enabled = true,
                bandCount = cfg.bandCount,
                presetId = flat.id,
                bands20Db = flat.bands20Db,
                bassBoost = 0f,
                virtualizer3D = 0.35f,
                loudnessGain = 0f,
                reverbRoom = ReverbRoom.NONE,
                speakerMask = 0xFF,
                customPresets = cfg.customPresets,
                dspEngine = cfg.dspEngine
            )
        }
        _snackbarMessages.tryEmit("Equalizer & 3D Surround reset")
    }

    fun setSearchEngine(engine: SearchEngine) = viewModelScope.launch { prefsRepo.setSearchEngine(engine) }
    fun setSafeBrowsingEnabled(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setSafeBrowsingEnabled(enabled)
        _snackbarMessages.tryEmit(
            if (enabled) "Safe Browsing protection enabled" else "Safe Browsing protection disabled"
        )
    }
    fun setHttpsFirstEnabled(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setHttpsFirstEnabled(enabled)
        _snackbarMessages.tryEmit(
            if (enabled) "HTTPS-First auto-upgrade enabled" else "HTTPS-First mode disabled"
        )
    }
    fun setStrictMixedContent(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setStrictMixedContent(enabled)
        val tab = currentTab()
        if (!tab.isHome) _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
    }
    fun setBlockThirdPartyCookies(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setBlockThirdPartyCookies(enabled)
        val tab = currentTab()
        if (!tab.isHome) _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
    }
    fun setAdBlockEnabled(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setAdBlockEnabled(enabled)
        val tab = currentTab()
        if (!tab.isHome) _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
    }
    fun setCosmeticFilterEnabled(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setCosmeticFilterEnabled(enabled)
        val tab = currentTab()
        if (!tab.isHome) _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
    }
    fun setJavaScriptEnabled(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setJavaScriptEnabled(enabled)
        val tab = currentTab()
        if (!tab.isHome) {
            val cleanHost = tab.displayHost.lowercase().removePrefix("www.")
            val existingOverride = siteSettings.value.firstOrNull { it.host.equals(cleanHost, ignoreCase = true) }
            if (existingOverride?.jsEnabled != null) {
                launch(Dispatchers.IO) {
                    repository.upsertSiteSetting(
                        existingOverride.copy(jsEnabled = enabled, updatedAt = System.currentTimeMillis())
                    )
                }
            }
            _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
        }
    }
    fun setForceDarkWebContent(enabled: Boolean) = viewModelScope.launch { prefsRepo.setForceDarkWebContent(enabled) }
    fun setDesktopModeDefault(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setDesktopModeDefault(enabled)
        val activeId = _activeTabId.value
        val overrides = siteSettings.value
        var reloadCmd: WebViewCommand.ApplyDesktopModeAndReload? = null
        _tabs.update { list ->
            list.map { tab ->
                val cleanHost = tab.displayHost.lowercase().removePrefix("www.")
                val hasSiteOverride = !tab.isHome && overrides.any {
                    it.host.equals(cleanHost, ignoreCase = true) && it.desktopMode != null
                }
                if (hasSiteOverride) {
                    tab
                } else {
                    val nextUrl = if (tab.isHome) tab.url else rewriteUrlForDesktopMode(tab.url, enabled)
                    if (tab.id == activeId && !tab.isHome && (tab.isDesktopMode != enabled || tab.url != nextUrl)) {
                        reloadCmd = WebViewCommand.ApplyDesktopModeAndReload(tab.id, enabled, nextUrl)
                    }
                    tab.copy(isDesktopMode = enabled, url = nextUrl)
                }
            }
        }
        reloadCmd?.let { _webViewCommands.tryEmit(it) }
        persistTabs()
    }
    fun setBackgroundPlayEnabled(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setBackgroundPlayEnabled(enabled)
        _webViewCommands.tryEmit(WebViewCommand.SetBackgroundPlay(currentTab().id, enabled))
        _snackbarMessages.tryEmit(
            if (enabled) "Background play enabled — audio continues when minimized"
            else "Background play disabled"
        )
    }
    fun setForceContextMenuEnabled(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setForceContextMenuEnabled(enabled)
        val tab = currentTab()
        if (!tab.isHome) {
            val cleanHost = tab.displayHost.lowercase().removePrefix("www.")
            val existingOverride = siteSettings.value.firstOrNull { it.host.equals(cleanHost, ignoreCase = true) }
            if (existingOverride?.forceContextMenu != null) {
                launch(Dispatchers.IO) {
                    repository.upsertSiteSetting(
                        existingOverride.copy(forceContextMenu = enabled, updatedAt = System.currentTimeMillis())
                    )
                }
            }
            _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
        }
    }
    fun setCaptureMediaEnabled(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setCaptureMediaEnabled(enabled)
        val tab = currentTab()
        if (!tab.isHome && enabled) _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
    }
    fun setDnsConfig(provider: DnsProvider, customUrl: String) =
        viewModelScope.launch {
            DohHttpTransport.clearHostCache()
            DohTunnelProxy.syncWithWebView(provider, customUrl)
            prefsRepo.setDnsConfig(provider, customUrl)
        }

    fun toggleAllowlistForHost(host: String) {
        val clean = host.trim().lowercase().removePrefix("www.")
        if (clean.isBlank()) return
        viewModelScope.launch {
            val inDataStore = settings.value.allowlistedHosts.any {
                clean == it || clean.endsWith(".$it")
            }
            val siteOverride = siteSettings.value.firstOrNull { it.host.equals(clean, ignoreCase = true) }
            val currentlyAllowlisted = inDataStore || (siteOverride?.allowAds == true)
            if (currentlyAllowlisted) {
                prefsRepo.removeAllowlistHost(clean)
                if (siteOverride?.allowAds == true) {
                    launch(Dispatchers.IO) {
                        repository.upsertSiteSetting(
                            siteOverride.copy(allowAds = false, updatedAt = System.currentTimeMillis())
                        )
                    }
                }
            } else {
                prefsRepo.setAllowlistHost(clean, true)
                if (siteOverride != null && !siteOverride.allowAds) {
                    launch(Dispatchers.IO) {
                        repository.upsertSiteSetting(
                            siteOverride.copy(allowAds = true, updatedAt = System.currentTimeMillis())
                        )
                    }
                }
            }
            val tab = currentTab()
            if (!tab.isHome) _webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
        }
    }

    fun removeAllowlistHost(host: String) {
        val clean = host.trim().lowercase().removePrefix("www.")
        viewModelScope.launch {
            prefsRepo.removeAllowlistHost(clean)
            val siteOverride = siteSettings.value.firstOrNull { it.host.equals(clean, ignoreCase = true) }
            if (siteOverride?.allowAds == true) {
                launch(Dispatchers.IO) {
                    repository.upsertSiteSetting(
                        siteOverride.copy(allowAds = false, updatedAt = System.currentTimeMillis())
                    )
                }
            }
        }
    }

    fun clearAllBrowsingData() {
        viewModelScope.launch(Dispatchers.IO) { repository.clearHistory() }
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
        }
        _webViewCommands.tryEmit(WebViewCommand.ClearAllWebData)
        _snackbarMessages.tryEmit("Cache, cookies & history cleared")
    }

    fun prepareExit(rememberTabs: Boolean) {
        if (rememberTabs) {
            persistTabs()
        } else {
            viewModelScope.launch(Dispatchers.IO) {
                repository.clearSavedTabs()
            }
        }
    }

    fun notifyMessage(message: String) {
        _snackbarMessages.tryEmit(message)
    }

    // Export & Import (Bookmarks, Speed Dial, Saved Passwords, History, Scripts, Rules & Settings)
    fun exportBackupToUri(
        uri: Uri,
        categories: Set<BackupCategory>,
        format: BackupFileFormat = BackupFileFormat.AA_BROWSE_JSON
    ) {
        if (categories.isEmpty()) {
            _snackbarMessages.tryEmit("Select at least one category to export")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _isBackupBusy.value = true
            try {
                val bookmarksSnap = if (BackupCategory.BOOKMARKS in categories) repository.getBookmarksOnce() else emptyList()
                val shortcutsSnap = if (BackupCategory.SPEED_DIAL in categories) repository.getShortcutsOnce() else emptyList()
                val credsSnap = if (BackupCategory.PASSWORDS in categories) repository.getCredentialsOnce() else emptyList()
                val historySnap = if (BackupCategory.HISTORY in categories) repository.getHistoryOnce() else emptyList()
                val scriptsSnap = if (BackupCategory.USERSCRIPTS in categories) repository.getUserscriptsOnce() else emptyList()
                val adRulesSnap = if (BackupCategory.AD_RULES in categories) repository.getCustomAdRulesOnce() else emptyList()
                val siteSettingsSnap = if (BackupCategory.SITE_SETTINGS in categories) repository.getSiteSettingsOnce() else emptyList()
                val cosmeticSnap = if (BackupCategory.COSMETIC_RULES in categories) repository.getCosmeticRulesOnce() else emptyList()
                val settingsSnap = if (BackupCategory.SETTINGS in categories) {
                    val base = prefsRepo.settingsFlow.first()
                    _liveEqOverlay.value?.let { base.copy(audioEffectConfig = it) } ?: base
                } else null

                val snapshot = BackupExportSnapshot(
                    exportedAtMs = System.currentTimeMillis(),
                    bookmarks = bookmarksSnap,
                    shortcuts = shortcutsSnap,
                    credentials = credsSnap,
                    history = historySnap,
                    userscripts = scriptsSnap,
                    customAdRules = adRulesSnap,
                    siteSettings = siteSettingsSnap,
                    cosmeticRules = cosmeticSnap,
                    settings = settingsSnap
                )

                val content = when (format) {
                    BackupFileFormat.AA_BROWSE_JSON -> BrowserBackupEngine.exportToJson(snapshot, categories)
                    BackupFileFormat.NETSCAPE_HTML -> BrowserBackupEngine.exportBookmarksHtml(bookmarksSnap)
                    BackupFileFormat.PASSWORDS_CSV -> BrowserBackupEngine.exportPasswordsCsv(credsSnap)
                }

                app.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                    out.flush()
                } ?: error("Cannot write to selected location")

                val summaryParts = buildList {
                    if (BackupCategory.BOOKMARKS in categories) add("${bookmarksSnap.size} bookmarks")
                    if (BackupCategory.SPEED_DIAL in categories) add("${shortcutsSnap.size} speed dials")
                    if (BackupCategory.PASSWORDS in categories) add("${credsSnap.size} passwords")
                    if (BackupCategory.HISTORY in categories) add("${historySnap.size} history")
                    if (BackupCategory.USERSCRIPTS in categories) add("${scriptsSnap.size} scripts")
                    if (BackupCategory.AD_RULES in categories) add("${adRulesSnap.size} ad rules")
                    if (BackupCategory.SITE_SETTINGS in categories) add("${siteSettingsSnap.size} site rules")
                    if (BackupCategory.COSMETIC_RULES in categories) add("${cosmeticSnap.size} element rules")
                    if (BackupCategory.SETTINGS in categories) add("settings")
                }
                _snackbarMessages.tryEmit("Exported ${summaryParts.joinToString(", ")}")
            } catch (err: Throwable) {
                _snackbarMessages.tryEmit("Export failed: ${err.localizedMessage ?: "Write error"}")
            } finally {
                _isBackupBusy.value = false
            }
        }
    }

    fun inspectImportUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            _isBackupBusy.value = true
            try {
                val maxBytes = 16 * 1024 * 1024
                val rawBytes = app.contentResolver.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(8192)
                    val out = java.io.ByteArrayOutputStream()
                    var total = 0
                    while (total < maxBytes) {
                        val read = input.read(buffer, 0, minOf(buffer.size, maxBytes - total))
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        total += read
                    }
                    out.toByteArray()
                } ?: error("Unable to open selected file")

                val fileName = DocumentParser.resolveDisplayName(app, uri, fallback = "backup.json")
                val rawText = String(rawBytes, Charsets.UTF_8)
                val parsedResult = BrowserBackupEngine.inspectAndParse(rawText, fileName)
                parsedResult.onSuccess { parsed ->
                    _pendingImportReview.value = PendingImportReview(
                        fileName = fileName,
                        parsed = parsed
                    )
                }.onFailure { err ->
                    _snackbarMessages.tryEmit("Import failed: ${err.localizedMessage ?: "Unsupported file"}")
                }
            } catch (err: Throwable) {
                _snackbarMessages.tryEmit("Import failed: ${err.localizedMessage ?: "Read error"}")
            } finally {
                _isBackupBusy.value = false
            }
        }
    }

    fun dismissPendingImportReview() {
        _pendingImportReview.value = null
    }

    fun confirmImportBackup(categories: Set<BackupCategory>, mode: BackupImportMode) {
        val review = _pendingImportReview.value ?: return
        _pendingImportReview.value = null
        if (categories.isEmpty()) {
            _snackbarMessages.tryEmit("No categories selected to import")
            return
        }
        val parsed = review.parsed
        val replace = mode == BackupImportMode.REPLACE

        viewModelScope.launch(Dispatchers.IO) {
            _isBackupBusy.value = true
            try {
                val counts = linkedMapOf<BackupCategory, Int>()

                if (BackupCategory.BOOKMARKS in categories && parsed.bookmarks.isNotEmpty()) {
                    counts[BackupCategory.BOOKMARKS] = repository.importBookmarks(parsed.bookmarks, replace)
                }
                if (BackupCategory.SPEED_DIAL in categories && parsed.shortcuts.isNotEmpty()) {
                    counts[BackupCategory.SPEED_DIAL] = repository.importSpeedDialShortcuts(parsed.shortcuts, replace)
                    prefsRepo.setSpeedDialSeeded(true)
                }
                if (BackupCategory.PASSWORDS in categories && parsed.credentials.isNotEmpty()) {
                    counts[BackupCategory.PASSWORDS] = repository.importCredentials(parsed.credentials, replace)
                }
                if (BackupCategory.HISTORY in categories && parsed.history.isNotEmpty()) {
                    counts[BackupCategory.HISTORY] = repository.importHistory(parsed.history, replace)
                }
                if (BackupCategory.USERSCRIPTS in categories && parsed.userscripts.isNotEmpty()) {
                    counts[BackupCategory.USERSCRIPTS] = repository.importUserscripts(parsed.userscripts, replace)
                }
                if (BackupCategory.AD_RULES in categories && parsed.customAdRules.isNotEmpty()) {
                    counts[BackupCategory.AD_RULES] = repository.importCustomAdRules(parsed.customAdRules, replace)
                }
                if (BackupCategory.SITE_SETTINGS in categories && parsed.siteSettings.isNotEmpty()) {
                    counts[BackupCategory.SITE_SETTINGS] = repository.importSiteSettings(parsed.siteSettings, replace)
                }
                if (BackupCategory.COSMETIC_RULES in categories && parsed.cosmeticRules.isNotEmpty()) {
                    counts[BackupCategory.COSMETIC_RULES] = repository.importCosmeticRules(parsed.cosmeticRules, replace)
                }
                if (BackupCategory.SETTINGS in categories && parsed.settings != null) {
                    eqPersistJob?.cancel()
                    eqPersistJob = null
                    _liveEqOverlay.value = null
                    prefsRepo.applyImportedSettings(parsed.settings)
                    app.audioEffectManager.applyConfig(parsed.settings.audioEffectConfig)
                    DohHttpTransport.clearHostCache()
                    DohTunnelProxy.syncWithWebView(parsed.settings.dnsProvider, parsed.settings.customDnsUrl)
                    AppIconManager.applyLauncherAppIcon(app, parsed.settings.iconEffect)
                    counts[BackupCategory.SETTINGS] = 1
                }

                _snackbarMessages.tryEmit(BackupImportSummary(counts).formatMessage())
            } catch (err: Throwable) {
                _snackbarMessages.tryEmit("Import failed: ${err.localizedMessage ?: "Database error"}")
            } finally {
                _isBackupBusy.value = false
            }
        }
    }

    fun recoverFromRendererCrash(tabId: String) {
        updateTab(tabId) {
            it.copy(isLoading = false, progress = 0, webError = null, hasRenderCrash = true)
        }
    }

    fun recoverFromRendererKill(tabId: String) {
        val isActive = _activeTabId.value == tabId
        updateTab(tabId) {
            val bumpProgress = if (it.progress == 15) 16 else 15
            it.copy(
                isLoading = isActive && !it.isHome,
                progress = if (isActive && !it.isHome) bumpProgress else 0,
                webError = null,
                hasRenderCrash = false
            )
        }
    }

    private fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        _tabs.update { list -> list.map { if (it.id == tabId) transform(it) else it } }
    }

    enum class BackNavigationAction {
        WEB_GO_BACK,
        CLOSE_CHILD_TO_PARENT,
        GO_HOME,
        NONE
    }

    companion object {
        internal fun resolveBackAction(tab: BrowserTab, hasParentTab: Boolean): BackNavigationAction {
            return when {
                tab.canGoBack -> BackNavigationAction.WEB_GO_BACK
                hasParentTab -> BackNavigationAction.CLOSE_CHILD_TO_PARENT
                !tab.isHome -> BackNavigationAction.GO_HOME
                else -> BackNavigationAction.NONE
            }
        }

        internal fun shouldRemoveAllowlistOnSiteSettingUpsert(
            prevAllowAds: Boolean,
            newAllowAds: Boolean
        ): Boolean = prevAllowAds && !newAllowAds

        internal fun isTimeoutOrConnectivityFailure(error: WebLoadError): Boolean {
            if (error.isSecurityError) return false
            val upper = error.description.uppercase(java.util.Locale.ROOT)
            if (upper.contains("ERR_INTERNET_DISCONNECTED")) return false
            if (error.errorCode == WebViewClient.ERROR_TIMEOUT ||
                error.errorCode == WebViewClient.ERROR_HOST_LOOKUP ||
                error.errorCode == WebViewClient.ERROR_CONNECT ||
                error.errorCode == WebViewClient.ERROR_IO
            ) {
                return true
            }
            return upper.contains("ERR_TIMED_OUT") ||
                upper.contains("ERR_CONNECTION_TIMED_OUT") ||
                upper.contains("ERR_NAME_NOT_RESOLVED") ||
                upper.contains("ERR_CONNECTION_FAILED") ||
                upper.contains("ERR_CONNECTION_REFUSED") ||
                upper.contains("ERR_ADDRESS_UNREACHABLE") ||
                upper.contains("ERR_CONNECTION_RESET")
        }
    }

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
            return BrowserViewModel(application) as T
        }
    }
}
