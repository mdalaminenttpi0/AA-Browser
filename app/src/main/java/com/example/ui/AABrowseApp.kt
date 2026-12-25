package com.example.ui

import android.Manifest
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebChromeClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MainActivity
import com.example.R
import com.example.browser.BackgroundMediaService
import com.example.browser.BackgroundWebViewParkHost
import com.example.browser.BackupCategory
import com.example.browser.BackupFileFormat
import com.example.browser.BrowserBackupEngine
import com.example.browser.BrowserDestination
import com.example.browser.BrowserTab
import com.example.browser.BrowserViewModel
import com.example.browser.BrowserWebViewHost
import com.example.browser.DohTunnelProxy
import com.example.browser.HOME_URL
import com.example.browser.HiddenLinkGuard
import com.example.browser.LinkContextAction
import com.example.browser.PageSourceData
import com.example.browser.PendingHiddenLinkPrompt
import com.example.browser.WebViewPool
import com.example.browser.executeWebViewCommand
import com.example.browser.resolveActiveMediaNotificationTarget
import com.example.data.local.DownloadStatus
import com.example.data.local.ExtensionEntity
import com.example.data.prefs.AnimationStyle
import com.example.data.prefs.ThemeMode
import com.example.extensions.ChromeExtensionManager
import com.example.extensions.ExtensionBackgroundHost
import com.example.extensions.ExtensionHostCommand
import com.example.extensions.ExtensionRuntimeBus
import com.example.ui.components.AboutBrowserDialog
import com.example.ui.components.BackgroundMediaMiniControlBar
import com.example.ui.components.BrowserIconEffectSelectorSheet
import com.example.ui.components.BrowserMenuCallbacks
import com.example.ui.components.BrowserMenuSheet
import com.example.ui.components.BrowserTopBar
import com.example.ui.components.CustomDnsDialog
import com.example.ui.components.ExportBackupDialog
import com.example.ui.components.ExtensionPopupSheet
import com.example.ui.components.ExtensionQuickPickerSheet
import com.example.ui.components.FindInPageBar
import com.example.ui.components.GrabberAndResourcesSheet
import com.example.ui.components.ImportCookiesDialog
import com.example.ui.components.ImportPreviewDialog
import com.example.ui.components.LAUNCH_INTRO_EXIT_FADE_MS
import com.example.ui.components.LaunchIntroOverlay
import com.example.ui.components.LocalIconEffectPhase
import com.example.ui.components.OmniboxSuggestionOverlay
import com.example.ui.components.PrivacyShieldSheet
import com.example.ui.components.TranslatePageDialog
import com.example.ui.components.TtsMiniPlayerBar
import com.example.ui.components.rememberSharedIconEffectPhase
import com.example.ui.screens.AdblockFiltersScreen
import com.example.ui.screens.DocumentReaderScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.EqualizerStudioScreen
import com.example.ui.screens.ExtensionsScreen
import com.example.ui.screens.HtmlPreviewScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NewTabHomePage
import com.example.ui.screens.PageSourceScreen
import com.example.ui.screens.PasswordManagerScreen
import com.example.ui.screens.QrScannerScreen
import com.example.ui.screens.ReaderModeScreen
import com.example.ui.screens.SavedPagesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SiteSettingsScreen
import com.example.ui.screens.TabSwitcherScreen
import com.example.ui.screens.ThemeStudioScreen
import com.example.ui.screens.UserscriptsScreen
import com.example.ui.screens.openSourceWithExternalApp
import com.example.ui.theme.AABrowseTheme
import com.example.ui.theme.LocalBrowserColors

@Composable
fun AABrowseApp(
    viewModel: BrowserViewModel,
    isInPictureInPictureMode: Boolean = false,
    showLaunchIntro: Boolean = false,
    onLaunchIntroFinished: () -> Unit = {},
    onExitApp: (removeTask: Boolean) -> Unit = {}
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeTabId by viewModel.activeTabId.collectAsStateWithLifecycle()
    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    val savedPages by viewModel.savedPages.collectAsStateWithLifecycle()
    val userscripts by viewModel.userscripts.collectAsStateWithLifecycle()
    val credentials by viewModel.credentials.collectAsStateWithLifecycle()
    val customAdRules by viewModel.customAdRules.collectAsStateWithLifecycle()
    val siteSettings by viewModel.siteSettings.collectAsStateWithLifecycle()
    val cosmeticRules by viewModel.cosmeticRules.collectAsStateWithLifecycle()
    val extensions by viewModel.extensions.collectAsStateWithLifecycle()
    val installingExtensionId by viewModel.installingExtensionId.collectAsStateWithLifecycle()
    val findCounts by viewModel.findMatchCounts.collectAsStateWithLifecycle()
    val pageSource by viewModel.pageSource.collectAsStateWithLifecycle()
    val readerArticle by viewModel.readerArticle.collectAsStateWithLifecycle()
    val documentReaderState by viewModel.documentReaderState.collectAsStateWithLifecycle()
    val htmlPreviewState by viewModel.htmlPreviewState.collectAsStateWithLifecycle()
    val pendingCredentialPrompt by viewModel.pendingCredentialPrompt.collectAsStateWithLifecycle()
    val loginFormTabIds by viewModel.loginFormTabIds.collectAsStateWithLifecycle()
    val pendingImportReview by viewModel.pendingImportReview.collectAsStateWithLifecycle()
    val ttsState by viewModel.ttsManager.state.collectAsStateWithLifecycle()
    val audioEffectConfig by viewModel.audioEffectConfig.collectAsStateWithLifecycle()
    val audioDspStatus by viewModel.audioDspStatus.collectAsStateWithLifecycle()
    val isAudioPreviewPlaying by viewModel.isAudioPreviewPlaying.collectAsStateWithLifecycle()
    val canReopenClosedTab by viewModel.canReopenClosedTab.collectAsStateWithLifecycle()

    val activeTab = remember(tabs, activeTabId) {
        tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull() ?: BrowserTab()
    }

    var dismissedAutofillUrl by remember(activeTab.id, activeTab.url) { mutableStateOf(false) }
    val matchingCredentials = remember(credentials, activeTab.url, activeTab.isHome) {
        if (activeTab.isHome) emptyList()
        else {
            val host = activeTab.displayHost.lowercase().removePrefix("www.")
            credentials
                .filter { cred ->
                    val ch = cred.host.lowercase().removePrefix("www.")
                    ch.isNotBlank() && (
                        ch == host ||
                            host.endsWith(".$ch") ||
                            ch.endsWith(".$host") ||
                            HiddenLinkGuard.sameSiteRegistrableDomain(ch, host)
                        )
                }
                .sortedByDescending { cred ->
                    val ch = cred.host.lowercase().removePrefix("www.")
                    when {
                        ch == host -> 3
                        host.endsWith(".$ch") || ch.endsWith(".$host") -> 2
                        else -> 1
                    }
                }
        }
    }

    val activeDownloadCount = remember(downloads) {
        downloads.count {
            it.status == DownloadStatus.PENDING.name ||
                it.status == DownloadStatus.RUNNING.name ||
                it.status == DownloadStatus.PAUSED.name
        }
    }

    val isBookmarked = remember(bookmarks, activeTab.url) {
        !activeTab.isHome && bookmarks.any { it.url == activeTab.url }
    }

    val isSiteAllowlisted = remember(settings.allowlistedHosts, siteSettings, activeTab.displayHost) {
        val host = activeTab.displayHost.lowercase().removePrefix("www.")
        !activeTab.isHome && (
            settings.allowlistedHosts.any { host == it || host.endsWith(".$it") } ||
                siteSettings.any { it.host.equals(host, ignoreCase = true) && it.allowAds }
            )
    }

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val webViewPool = remember { WebViewPool() }

    var showShieldSheet by remember { mutableStateOf(false) }
    var showMenuSheet by remember { mutableStateOf(false) }
    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var omniboxFocusTrigger by remember { mutableIntStateOf(0) }
    var pendingLinkAction by remember { mutableStateOf<LinkContextAction?>(null) }
    var pendingHiddenLinkPrompt by remember { mutableStateOf<PendingHiddenLinkPrompt?>(null) }
    var lastHiddenPromptKeyAt by remember { mutableStateOf("" to 0L) }

    var libraryInitialTab by remember { mutableIntStateOf(0) }
    var showResourcesSheet by remember { mutableStateOf(false) }
    var resourcesMediaOnly by remember { mutableStateOf(false) }
    var showDnsDialog by remember { mutableStateOf(false) }
    var showTranslateDialog by remember { mutableStateOf(false) }
    var showCookiesDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }
    var showIconEffectSheet by remember { mutableStateOf(false) }
    var pendingExternalSource by remember { mutableStateOf(false) }
    var activeExtensionPopup by remember { mutableStateOf<Pair<ExtensionEntity, Boolean>?>(null) }
    var showExtensionPickerSheet by remember { mutableStateOf(false) }
    var exportDialogInitialCategories by remember { mutableStateOf<Set<BackupCategory>?>(null) }
    var pendingExportSpec by remember { mutableStateOf<Pair<Set<BackupCategory>, BackupFileFormat>?>(null) }

    val createJsonBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val spec = pendingExportSpec
        pendingExportSpec = null
        if (uri != null && spec != null) {
            viewModel.exportBackupToUri(uri, spec.first, spec.second)
        }
    }

    val createHtmlBookmarksLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        val spec = pendingExportSpec
        pendingExportSpec = null
        if (uri != null && spec != null) {
            viewModel.exportBackupToUri(uri, spec.first, spec.second)
        }
    }

    val createCsvPasswordsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val spec = pendingExportSpec
        pendingExportSpec = null
        if (uri != null && spec != null) {
            viewModel.exportBackupToUri(uri, spec.first, spec.second)
        }
    }

    val openImportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.inspectImportUri(uri)
        }
    }

    val launchImportFilePicker: () -> Unit = {
        openImportBackupLauncher.launch(
            arrayOf(
                "application/json",
                "text/html",
                "text/csv",
                "text/comma-separated-values",
                "text/plain",
                "*/*"
            )
        )
    }

    var fullscreenVideoView by remember { mutableStateOf<View?>(null) }
    var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var playingMediaTabIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var lastMediaTabId by remember { mutableStateOf<String?>(null) }
    var pausedMediaTabId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(audioEffectConfig) {
        kotlinx.coroutines.delay(35L)
        webViewPool.dispatchAudioDspConfig(audioEffectConfig)
    }

    LaunchedEffect(tabs) {
        val validWebIds = tabs.filter { !it.isHome && !it.hasRenderCrash }.map { it.id }.toSet()
        val pruned = playingMediaTabIds.intersect(validWebIds)
        if (pruned != playingMediaTabIds) {
            playingMediaTabIds = pruned
        }
        val prevLastId = lastMediaTabId
        if (prevLastId != null && !validWebIds.contains(prevLastId)) {
            lastMediaTabId = null
            webViewPool.clearMediaTab(prevLastId)
        }
        if (pausedMediaTabId != null && !validWebIds.contains(pausedMediaTabId)) {
            pausedMediaTabId = null
        }
    }

    val keepScreenAwake = destination == BrowserDestination.BROWSER &&
        !activeTab.isHome &&
        (fullscreenVideoView != null || playingMediaTabIds.contains(activeTab.id))

    DisposableEffect(context, keepScreenAwake) {
        val window = (context as? Activity)?.window
        if (keepScreenAwake) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val latestTabs by rememberUpdatedState(tabs)
    val latestActiveTab by rememberUpdatedState(activeTab)
    val latestSettings by rememberUpdatedState(settings)
    val latestExtensions by rememberUpdatedState(extensions)
    val lifecycleOwner = LocalLifecycleOwner.current

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Foreground service continues gracefully even if notification is denied */ }

    val latestPlayingMediaTabIds by rememberUpdatedState(playingMediaTabIds)
    val latestLastMediaTabId by rememberUpdatedState(lastMediaTabId)
    val latestPausedMediaTabId by rememberUpdatedState(pausedMediaTabId)

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    val bgEnabled = latestSettings.backgroundPlayEnabled
                    webViewPool.prepareForBackground(bgEnabled)
                    val mediaTarget = resolveActiveMediaNotificationTarget(
                        tabs = latestTabs,
                        playingMediaTabIds = latestPlayingMediaTabIds,
                        pausedMediaTabId = latestPausedMediaTabId
                    )
                    if (bgEnabled && mediaTarget != null) {
                        BackgroundMediaService.startOrUpdate(
                            context = context,
                            title = mediaTarget.tab.title.ifBlank { mediaTarget.tab.displayHost },
                            host = mediaTarget.tab.displayHost,
                            isPlaying = mediaTarget.isPlaying
                        )
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    val bgEnabled = latestSettings.backgroundPlayEnabled
                    webViewPool.onAppBackgrounded(bgEnabled)
                    if (!bgEnabled) {
                        pausedMediaTabId = null
                        playingMediaTabIds = emptySet()
                        BackgroundMediaService.stop(context)
                    }
                }
                Lifecycle.Event.ON_START,
                Lifecycle.Event.ON_RESUME -> {
                    val activeId = latestActiveTab.id
                    webViewPool.onAppForegrounded(
                        activeTabId = activeId,
                        backgroundPlay = latestSettings.backgroundPlayEnabled
                    )
                    if (webViewPool.consumePendingForegroundRestore(activeId)) {
                        viewModel.recoverFromRendererKill(activeId)
                    }
                    viewModel.refreshAudioEffects()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(settings.dnsProvider, settings.customDnsUrl) {
        DohTunnelProxy.syncWithWebView(settings.dnsProvider, settings.customDnsUrl)
    }

    val activeMediaTarget = remember(tabs, playingMediaTabIds, pausedMediaTabId) {
        resolveActiveMediaNotificationTarget(
            tabs = tabs,
            playingMediaTabIds = playingMediaTabIds,
            pausedMediaTabId = pausedMediaTabId
        )
    }
    val shouldRunMediaService = activeMediaTarget != null
    val latestMediaServiceActive by rememberUpdatedState(shouldRunMediaService)

    LaunchedEffect(playingMediaTabIds, lastMediaTabId, pausedMediaTabId) {
        val app = context.applicationContext as? com.example.AABrowseApplication
        app?.activeMediaTabId = playingMediaTabIds.firstOrNull()
            ?: pausedMediaTabId
            ?: lastMediaTabId
    }

    DisposableEffect(context) {
        val app = context.applicationContext as? com.example.AABrowseApplication
        app?.activeWebViewPool = webViewPool
        app?.onBackgroundPlayStoppedByUser = {
            pausedMediaTabId = null
            playingMediaTabIds = emptySet()
            lastMediaTabId = null
            webViewPool.clearMediaTab(null)
        }
        app?.onMediaNotificationUserAction = { isPlaying ->
            val targetId = latestPlayingMediaTabIds.firstOrNull()
                ?: latestPausedMediaTabId
                ?: latestLastMediaTabId
            if (!isPlaying && targetId != null) {
                pausedMediaTabId = targetId
            }
        }
        val mediaReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    BackgroundMediaService.ACTION_BG_PLAY_STOPPED -> {
                        pausedMediaTabId = null
                        playingMediaTabIds = emptySet()
                        lastMediaTabId = null
                        webViewPool.clearMediaTab(null)
                        webViewPool.stopBackgroundPlayAndPauseMedia()
                    }
                    BackgroundMediaService.ACTION_BG_MEDIA_COMMAND -> {
                        val cmd = intent.getStringExtra(BackgroundMediaService.EXTRA_COMMAND)
                        val seekPos = intent.getLongExtra(BackgroundMediaService.EXTRA_SEEK_POS_MS, -1L)
                        if (!cmd.isNullOrBlank()) {
                            webViewPool.controlBackgroundMedia(
                                command = cmd,
                                preferredTabId = latestPlayingMediaTabIds.firstOrNull()
                                    ?: latestPausedMediaTabId
                                    ?: latestLastMediaTabId,
                                seekPosMs = seekPos
                            )
                        }
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(BackgroundMediaService.ACTION_BG_PLAY_STOPPED)
            addAction(BackgroundMediaService.ACTION_BG_MEDIA_COMMAND)
        }
        ContextCompat.registerReceiver(
            context,
            mediaReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose {
            if (app?.activeWebViewPool === webViewPool) {
                app.activeWebViewPool = null
                app.onBackgroundPlayStoppedByUser = null
                app.onMediaNotificationUserAction = null
            }
            runCatching { context.unregisterReceiver(mediaReceiver) }
        }
    }

    LaunchedEffect(activeMediaTarget) {
        val target = activeMediaTarget
        if (target != null) {
            BackgroundMediaService.startOrUpdate(
                context = context,
                title = target.tab.title.ifBlank { target.tab.displayHost },
                host = target.tab.displayHost,
                isPlaying = target.isPlaying
            )
        } else {
            BackgroundMediaService.stop(context)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            BackgroundMediaService.stop(context)
            webViewPool.destroyAll()
        }
    }

    LaunchedEffect(viewModel.webViewCommands) {
        viewModel.webViewCommands.collect { cmd ->
            executeWebViewCommand(
                cmd = cmd,
                pool = webViewPool,
                context = context,
                onSourceReady = { tabId, html ->
                    if (pendingExternalSource) {
                        pendingExternalSource = false
                        val tab = latestTabs.firstOrNull { it.id == tabId } ?: latestActiveTab
                        openSourceWithExternalApp(
                            context = context,
                            sourceData = PageSourceData(title = tab.title, url = tab.url, html = html),
                            onMessage = viewModel::notifyMessage
                        )
                    } else {
                        viewModel.onPageSourceExtracted(tabId, html)
                    }
                },
                onReaderReady = viewModel::onReaderArticleExtracted,
                onTtsTextReady = viewModel::onTextExtractedForTts,
                onArchiveSaved = viewModel::onWebArchiveSaved
            )
        }
    }

    LaunchedEffect(Unit) {
        ExtensionRuntimeBus.hostCommands.collect { cmd ->
            when (cmd) {
                is ExtensionHostCommand.EvaluateOnActiveTab -> {
                    val tab = latestActiveTab
                    if (!tab.isHome) {
                        viewModel.evaluateExtensionJs(tab.id, cmd.jsCode)
                    }
                }
                is ExtensionHostCommand.OpenOptionsPage -> {
                    val ext = latestExtensions.firstOrNull { it.id == cmd.extensionId }
                    if (ext != null && (!ext.optionsPath.isNullOrBlank() || !ext.popupPath.isNullOrBlank())) {
                        activeExtensionPopup = ext to !ext.optionsPath.isNullOrBlank()
                    } else {
                        viewModel.navigateTo(BrowserDestination.EXTENSIONS)
                    }
                }
                is ExtensionHostCommand.ReloadActiveTab -> {
                    if (!latestActiveTab.isHome) {
                        viewModel.reloadPage()
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.tabClosedEvents.collect { title ->
            val result = snackbarHostState.showSnackbar(
                message = "Closed $title",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.reopenLastClosedTab()
            }
        }
    }

    AABrowseTheme(
        settings = settings,
        forceDarkSystemBars = showLaunchIntro && !isInPictureInPictureMode
    ) {
        val sharedIconEffectPhase = rememberSharedIconEffectPhase(settings.iconEffect)
        CompositionLocalProvider(LocalIconEffectPhase provides sharedIconEffectPhase) {
        val isDarkTheme = LocalBrowserColors.current.isDark

        // Consume hardware back while the 3-second launch intro animation is playing (no skip)
        BackHandler(enabled = showLaunchIntro && !isInPictureInPictureMode) {
            // Intentionally blocked so the 3-second intro cannot be skipped
        }

        // Handle hardware back when HTML5 fullscreen video is showing
        BackHandler(enabled = !showLaunchIntro && fullscreenVideoView != null) {
            customViewCallback?.onCustomViewHidden()
            fullscreenVideoView = null
            customViewCallback = null
        }

        // Back button inside browser navigates WebView back, returns to parent tab/Home, or dismisses find bar
        BackHandler(
            enabled = !showLaunchIntro &&
                fullscreenVideoView == null &&
                destination == BrowserDestination.BROWSER &&
                (showFindBar || activeTab.isElementPickerActive || !activeTab.isHome)
        ) {
            when {
                activeTab.isElementPickerActive -> viewModel.toggleElementPicker()
                showFindBar -> {
                    showFindBar = false
                    findQuery = ""
                    viewModel.clearFindInPage()
                }
                else -> viewModel.handleBrowserBack()
            }
        }

        val menuCallbacks = remember(activeTab, settings, isDarkTheme, tabs) {
            BrowserMenuCallbacks(
                onNewTab = { incognito -> viewModel.openUrlInNewTab(HOME_URL, incognito = incognito) },
                onCloneTab = { viewModel.cloneCurrentTab() },
                onReopenClosedTab = { viewModel.reopenLastClosedTab() },
                onToggleMuteTab = { viewModel.toggleMuteForActiveTab() },
                onBackgroundPlayToggle = { enabled ->
                    if (enabled &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    viewModel.setBackgroundPlayEnabled(enabled)
                },
                onViewPageSource = {
                    pendingExternalSource = false
                    viewModel.requestPageSource()
                },
                onViewPageSourceWith = {
                    pendingExternalSource = true
                    viewModel.requestPageSource()
                },
                onPrintPage = { viewModel.requestPrintCurrentPage() },
                onSavePage = { viewModel.saveCurrentPageOffline() },
                onOpenSavedPages = { viewModel.navigateTo(BrowserDestination.SAVED_PAGES) },
                onFindInPage = { showFindBar = true },
                onCopyLink = {
                    copyToClipboard(context, "URL", activeTab.url)
                    viewModel.notifyMessage("Link copied to clipboard")
                },
                onCopyAllTabLinks = {
                    val links = tabs.filterNot { it.isHome }.map { it.url }
                    if (links.isEmpty()) {
                        viewModel.notifyMessage("No web pages open to copy")
                    } else {
                        copyToClipboard(context, "Tab Links", links.joinToString("\n"))
                        viewModel.notifyMessage("Copied ${links.size} tab link(s)")
                    }
                },
                onAddToHomescreen = {
                    pinShortcutToHomescreen(
                        context = context,
                        title = activeTab.title.ifBlank { activeTab.displayHost },
                        url = activeTab.url,
                        onMessage = viewModel::notifyMessage
                    )
                },
                onOpenBookmarks = {
                    libraryInitialTab = 0
                    viewModel.navigateTo(BrowserDestination.LIBRARY)
                },
                onOpenHistory = {
                    libraryInitialTab = 1
                    viewModel.navigateTo(BrowserDestination.LIBRARY)
                },
                onShareLink = {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, activeTab.title)
                        putExtra(Intent.EXTRA_TEXT, activeTab.url)
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(shareIntent, activeTab.title))
                    }.onFailure {
                        viewModel.notifyMessage("Unable to share link")
                    }
                },
                onShareLinkToBrowser = {
                    openUrlInExternalBrowser(
                        context = context,
                        url = activeTab.url,
                        chooserTitle = "Open link in browser",
                        onMessage = viewModel::notifyMessage
                    )
                },
                onToggleDarkMode = { dark ->
                    viewModel.setThemeMode(if (dark) ThemeMode.DARK else ThemeMode.LIGHT)
                },
                onToggleDesktopMode = { viewModel.toggleDesktopModeForActiveTab() },
                onToggleJavaScript = { viewModel.setJavaScriptEnabled(it) },
                onToggleBookmark = { viewModel.toggleBookmarkForCurrentTab() },
                onAddToShortcuts = { viewModel.addCurrentTabToShortcuts() },
                onBookmarkAllTabs = { viewModel.bookmarkAllOpenTabs() },
                onReaderMode = { viewModel.requestReaderMode() },
                onToggleForceContextMenu = { viewModel.setForceContextMenuEnabled(it) },
                onManageAdblockFilters = { viewModel.navigateTo(BrowserDestination.ADBLOCK_FILTERS) },
                onOpenSiteSettings = { viewModel.navigateTo(BrowserDestination.SITE_SETTINGS) },
                onOpenUserscripts = { viewModel.navigateTo(BrowserDestination.USERSCRIPTS) },
                onOpenExtensions = { viewModel.navigateTo(BrowserDestination.EXTENSIONS) },
                onOpenExtensionPopup = { ext ->
                    val openOptions = ext.popupPath.isNullOrBlank() && !ext.optionsPath.isNullOrBlank()
                    activeExtensionPopup = ext to openOptions
                },
                onOpenThemeStudio = { viewModel.navigateTo(BrowserDestination.THEME_STUDIO) },
                onOpenSettings = { viewModel.navigateTo(BrowserDestination.SETTINGS) },
                onOpenAbout = { showAboutDialog = true },
                onOpenPasswordManager = { viewModel.navigateTo(BrowserDestination.PASSWORD_MANAGER) },
                onOpenCustomDns = { showDnsDialog = true },
                onRememberTabsAndExit = {
                    viewModel.prepareExit(rememberTabs = true)
                    onExitApp(false)
                },
                onExitBrowser = {
                    viewModel.prepareExit(rememberTabs = false)
                    onExitApp(true)
                },
                onToggleBlockAds = { viewModel.setAdBlockEnabled(it) },
                onToggleDisableAdblockOnSite = {
                    if (!activeTab.isHome) {
                        viewModel.toggleAllowlistForHost(activeTab.displayHost)
                    }
                },
                onHideElement = { viewModel.toggleElementPicker() },
                onToggleCaptureMedia = { viewModel.setCaptureMediaEnabled(it) },
                onViewPageResources = {
                    resourcesMediaOnly = false
                    showResourcesSheet = true
                },
                onTranslatePage = { showTranslateDialog = true },
                onOpenInApp = {
                    openUrlInNativeApp(
                        context = context,
                        url = activeTab.url,
                        onMessage = viewModel::notifyMessage
                    )
                },
                onScanQrCode = { viewModel.navigateTo(BrowserDestination.QR_SCANNER) },
                onImportCookies = { showCookiesDialog = true },
                onLoginExternalBrowser = {
                    openUrlInExternalBrowser(
                        context = context,
                        url = activeTab.url,
                        chooserTitle = "Login using external browser",
                        onMessage = viewModel::notifyMessage
                    )
                },
                onOpenGrabber = {
                    resourcesMediaOnly = true
                    showResourcesSheet = true
                },
                onOpenClipboardLinks = {
                    val links = extractLinksFromClipboard(context)
                    viewModel.openLinksInNewTabs(links)
                },
                onClearBrowsingData = { showClearDataDialog = true },
                onReadWebpageAloud = { viewModel.requestReadAloud() },
                onForceVideoFullscreen = { viewModel.forceVideoFullscreen() },
                onEnterPip = {
                    enterPictureInPicture(context, viewModel::notifyMessage)
                },
                onOpenDownloads = { viewModel.navigateTo(BrowserDestination.DOWNLOADS) },
                onToggleBottomToolbar = viewModel::setBottomAddressBar,
                onToggleSingleLineToolbar = viewModel::setSingleLineToolbar,
                onOpenDocumentReader = { viewModel.openDocumentReaderEmpty() },
                onOpenHtmlPreview = { viewModel.openHtmlPreview() },
                onOpenIconEffects = { showIconEffectSheet = true },
                onOpenEqualizerStudio = { viewModel.navigateTo(BrowserDestination.EQUALIZER_STUDIO) }
            )
        }

        val visibleWebTabId = if (
            destination == BrowserDestination.BROWSER &&
            !activeTab.isHome &&
            !activeTab.hasRenderCrash
        ) {
            activeTab.id
        } else {
            null
        }

        Box(modifier = Modifier.fillMaxSize()) {
            BackgroundWebViewParkHost(
                pool = webViewPool,
                visibleTabId = visibleWebTabId,
                backgroundPlayEnabled = settings.backgroundPlayEnabled
            )
            ExtensionBackgroundHost(
                extensions = extensions,
                activeTabUrl = activeTab.url,
                activeTabTitle = activeTab.title,
                onOpenTab = { url -> viewModel.openUrlInNewTab(url, incognito = false) },
                onSendMessageToActiveTab = viewModel::sendExtensionMessageToActiveTab
            )
            Scaffold(
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
            ) { scaffoldPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(scaffoldPadding)
            ) {
                AnimatedContent(
                    targetState = destination,
                    transitionSpec = {
                        when (settings.animationStyle) {
                            AnimationStyle.NONE -> EnterTransition.None togetherWith ExitTransition.None
                            AnimationStyle.SUBTLE -> fadeIn(tween(200)) togetherWith fadeOut(tween(180))
                            AnimationStyle.SPRING -> (
                                fadeIn(tween(240)) + slideInHorizontally(
                                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
                                    initialOffsetX = { it / 12 }
                                )
                                ) togetherWith fadeOut(tween(180))
                        }
                    },
                    label = "browser_destination"
                ) { dest ->
                    when (dest) {
                        BrowserDestination.BROWSER -> {
                            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                val isWideLayout = maxWidth >= 700.dp
                                val bottomOmnibox = settings.bottomAddressBar
                                val introActive = showLaunchIntro && !isInPictureInPictureMode
                                val focusManager = LocalFocusManager.current
                                var isOmniboxFocused by remember { mutableStateOf(false) }
                                var omniboxText by remember(activeTab.id, activeTab.url) {
                                    mutableStateOf(if (activeTab.isHome) "" else activeTab.url)
                                }

                                BackHandler(enabled = isOmniboxFocused && !isInPictureInPictureMode) {
                                    focusManager.clearFocus()
                                    isOmniboxFocused = false
                                }

                                val renderAddressBar: @Composable () -> Unit = {
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        BrowserTopBar(
                                            activeTab = activeTab,
                                            tabs = tabs,
                                            searchEngine = settings.searchEngine,
                                            isWideLayout = isWideLayout,
                                            isBottomToolbar = bottomOmnibox,
                                            singleLineToolbar = settings.singleLineToolbar,
                                            showNavBack = settings.showNavBack,
                                            showNavForward = settings.showNavForward,
                                            showNavDownload = settings.showNavDownload,
                                            adBlockEnabled = settings.adBlockEnabled,
                                            isSiteAllowlisted = isSiteAllowlisted,
                                            isBookmarked = isBookmarked,
                                            activeDownloadCount = activeDownloadCount,
                                            extensions = extensions,
                                            focusTrigger = omniboxFocusTrigger,
                                            isOmniboxFocused = isOmniboxFocused,
                                            omniboxText = omniboxText,
                                            iconEffect = settings.iconEffect,
                                            onOmniboxFocusChanged = { isOmniboxFocused = it },
                                            onOmniboxTextChanged = { omniboxText = it },
                                            onSubmitInput = { viewModel.submitOmniboxInput(it) },
                                            onShieldClick = { showShieldSheet = true },
                                            onToggleBookmark = { viewModel.toggleBookmarkForCurrentTab() },
                                            onReloadOrStop = { viewModel.reloadOrStop() },
                                            onBack = { viewModel.goBack() },
                                            onForward = { viewModel.goForward() },
                                            onExtensionActionClick = {
                                                if (extensions.size == 1) {
                                                    val ext = extensions.first()
                                                    val hasPopup = !ext.popupPath.isNullOrBlank()
                                                    val hasOptions = !ext.optionsPath.isNullOrBlank()
                                                    if (ext.enabled && (hasPopup || hasOptions)) {
                                                        activeExtensionPopup = ext to !hasPopup
                                                    } else {
                                                        showExtensionPickerSheet = true
                                                    }
                                                } else if (extensions.size > 1) {
                                                    showExtensionPickerSheet = true
                                                }
                                            },
                                            onSelectTab = { viewModel.selectTab(it) },
                                            onCloseTab = { viewModel.closeTab(it) },
                                            onMoveTab = viewModel::moveTab,
                                            onNewTab = { viewModel.openUrlInNewTab(HOME_URL) },
                                            onOpenTabSwitcher = {
                                                viewModel.navigateTo(BrowserDestination.TAB_SWITCHER)
                                            },
                                            onOpenDownloads = {
                                                viewModel.navigateTo(BrowserDestination.DOWNLOADS)
                                            },
                                            onOpenQrScanner = {
                                                viewModel.navigateTo(BrowserDestination.QR_SCANNER)
                                            },
                                            onOpenThemeStudio = {
                                                viewModel.navigateTo(BrowserDestination.THEME_STUDIO)
                                            },
                                            onOpenMenu = { showMenuSheet = true }
                                        )
                                    }
                                }

                                Column(modifier = Modifier.fillMaxSize()) {
                                    if (!isInPictureInPictureMode && !introActive && bottomOmnibox) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(MaterialTheme.colorScheme.surface.copy(alpha = settings.surfaceOpacity))
                                                .statusBarsPadding()
                                        )
                                    }

                                    AnimatedVisibility(
                                        visible = !isInPictureInPictureMode && !introActive && !bottomOmnibox,
                                        enter = fadeIn(tween(380)),
                                        exit = ExitTransition.None
                                    ) {
                                        renderAddressBar()
                                    }

                                    if (!isInPictureInPictureMode) {

                                        if (showFindBar && !activeTab.isHome) {
                                            FindInPageBar(
                                                query = findQuery,
                                                activeMatch = findCounts.first,
                                                totalMatches = findCounts.second,
                                                onQueryChange = { q ->
                                                    findQuery = q
                                                    if (q.isNotEmpty()) {
                                                        viewModel.findInPage(q)
                                                    } else {
                                                        viewModel.clearFindInPage()
                                                    }
                                                },
                                                onPrev = { viewModel.findNext(false) },
                                                onNext = { viewModel.findNext(true) },
                                                onClose = {
                                                    showFindBar = false
                                                    findQuery = ""
                                                    viewModel.clearFindInPage()
                                                }
                                            )
                                        }

                                        if (activeTab.isElementPickerActive && !activeTab.isHome) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.HideImage,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                                                    )
                                                    Text(
                                                        text = "Tap any element on the page to hide it",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    TextButton(onClick = { viewModel.toggleElementPicker() }) {
                                                        Text("Cancel")
                                                    }
                                                }
                                            }
                                        }

                                        // Chrome Web Store extension detection bar
                                        val cwsDetectedId = remember(activeTab.url) {
                                            if (ChromeExtensionManager.isChromeWebStoreUrl(activeTab.url)) {
                                                ChromeExtensionManager.extractChromeExtensionId(activeTab.url)
                                            } else null
                                        }
                                        if (cwsDetectedId != null) {
                                            val isInstalled = extensions.any { it.id == cwsDetectedId }
                                            val isInstalling = installingExtensionId == cwsDetectedId
                                            Surface(
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Extension,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = "Chrome Web Store Extension",
                                                            style = MaterialTheme.typography.labelLarge,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                                        )
                                                        Text(
                                                            text = "ID: $cwsDetectedId",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    if (isInstalling) {
                                                        CircularProgressIndicator(
                                                            modifier = Modifier.size(22.dp),
                                                            strokeWidth = 2.5.dp
                                                        )
                                                    } else {
                                                        FilledTonalButton(
                                                            onClick = {
                                                                if (isInstalled) {
                                                                    viewModel.navigateTo(BrowserDestination.EXTENSIONS)
                                                                } else {
                                                                    viewModel.installExtensionFromChromeStore(cwsDetectedId)
                                                                }
                                                            },
                                                            enabled = installingExtensionId == null
                                                        ) {
                                                            Icon(
                                                                Icons.Rounded.Download,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                            Text(if (isInstalled) "  Installed" else "  Add to AA browse")
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // WebView + New Tab Home overlay
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                    ) {
                                        if (activeTab.isHome) {
                                            NewTabHomePage(
                                                isIncognito = activeTab.isIncognito,
                                                settings = settings,
                                                shortcuts = shortcuts,
                                                onOpenUrl = { url -> viewModel.submitOmniboxInput(url) },
                                                onAddShortcut = viewModel::addCustomShortcut,
                                                onCreateFolder = viewModel::createSpeedDialFolder,
                                                onUpdateShortcut = viewModel::updateShortcutItem,
                                                onMoveShortcutOrder = viewModel::moveShortcutOrder,
                                                onReorderTopLevelShortcuts = viewModel::reorderTopLevelShortcuts,
                                                onDeleteShortcut = viewModel::deleteShortcut,
                                                onResetSpeedDials = viewModel::resetDefaultSpeedDials,
                                                onExportSpeedDial = {
                                                    exportDialogInitialCategories = setOf(BackupCategory.SPEED_DIAL)
                                                },
                                                onImportSpeedDial = launchImportFilePicker,
                                                onOpenIconEffects = { showIconEffectSheet = true },
                                                hideBrowseIcons = introActive
                                            )
                                        } else if (activeTab.hasRenderCrash) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(32.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.WarningAmber,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(48.dp)
                                                    )
                                                    Text(
                                                        text = "Page Renderer Interrupted",
                                                        style = MaterialTheme.typography.titleLarge
                                                    )
                                                    Text(
                                                        text = "The page ran out of memory or stopped responding.",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    Spacer(Modifier.height(4.dp))
                                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                        OutlinedButton(onClick = { viewModel.goHome() }) {
                                                            Text("Go Home")
                                                        }
                                                        Button(onClick = { viewModel.reloadOrStop() }) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Refresh,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                            Text("  Reload")
                                                        }
                                                    }
                                                }
                                            }
                                        } else {
                                            BrowserWebViewHost(
                                                pool = webViewPool,
                                                activeTab = activeTab,
                                                settings = settings,
                                                audioEffectConfig = audioEffectConfig,
                                                customAdRules = customAdRules,
                                                siteSettings = siteSettings,
                                                cosmeticRules = cosmeticRules,
                                                userscripts = userscripts,
                                                extensions = extensions,
                                                isDarkTheme = isDarkTheme,
                                                adBlockEngine = viewModel.adBlockEngine,
                                                onPageStarted = viewModel::onPageStarted,
                                                onPageFinished = viewModel::onPageFinished,
                                                onProgressChanged = viewModel::onProgressChanged,
                                                onReceivedTitle = viewModel::onReceivedTitle,
                                                onReceivedIcon = viewModel::onReceivedIcon,
                                                onNavigationChanged = viewModel::onNavigationStateChanged,
                                                onVisitedHistoryUpdated = viewModel::onVisitedHistoryUpdated,
                                                onRequestBlocked = viewModel::onRequestBlocked,
                                                onResourceCaptured = viewModel::onResourceCaptured,
                                                onBulkMediaDiscovered = viewModel::onBulkMediaDiscovered,
                                                onDownloadRequested = { url, ua, disp, mime ->
                                                    viewModel.startDownload(url, ua, disp, mime)
                                                },
                                                onInstallCrxUrl = { crxUrl ->
                                                    viewModel.installExtensionFromCrxUrl(crxUrl)
                                                },
                                                onInstallChromeStoreExtension = { extId ->
                                                    viewModel.installExtensionFromChromeStore(extId)
                                                },
                                                onOpenUrlInNewTab = { url ->
                                                    viewModel.openUrlInNewTab(
                                                        url = url,
                                                        incognito = activeTab.isIncognito,
                                                        switchToTab = true,
                                                        parentTabId = activeTab.id
                                                    )
                                                },
                                                onHiddenLinkRequested = { reqTabId, hiddenUrl, mainUrl ->
                                                    val now = System.currentTimeMillis()
                                                    val key = "$reqTabId|$hiddenUrl"
                                                    val existing = pendingHiddenLinkPrompt
                                                    val recentlyPrompted = lastHiddenPromptKeyAt.first == key &&
                                                        (now - lastHiddenPromptKeyAt.second) < 1500L
                                                    if (existing == null && !recentlyPrompted) {
                                                        lastHiddenPromptKeyAt = key to now
                                                        pendingHiddenLinkPrompt = PendingHiddenLinkPrompt(
                                                            tabId = reqTabId,
                                                            hiddenUrl = hiddenUrl,
                                                            mainUrl = mainUrl,
                                                            triggeredAtMs = now
                                                        )
                                                    } else if (existing != null &&
                                                        existing.tabId == reqTabId &&
                                                        existing.hiddenUrl == hiddenUrl &&
                                                        existing.mainUrl == null &&
                                                        !mainUrl.isNullOrBlank()
                                                    ) {
                                                        pendingHiddenLinkPrompt = existing.copy(mainUrl = mainUrl)
                                                    }
                                                },
                                                onFindMatchesUpdated = viewModel::onFindMatchesUpdated,
                                                 onLongPressLink = { action -> pendingLinkAction = action },
                                                onElementPicked = viewModel::onElementPickedToHide,
                                                onLoginSubmitted = viewModel::onLoginSubmitted,
                                                onLoginFormPresence = viewModel::onLoginFormPresence,
                                                onMediaPlayingChanged = { tabId, playing, hasControllable ->
                                                    if (playing) {
                                                        lastMediaTabId = tabId
                                                        pausedMediaTabId = null
                                                        playingMediaTabIds = playingMediaTabIds + tabId
                                                    } else {
                                                        playingMediaTabIds = playingMediaTabIds - tabId
                                                        if (!hasControllable) {
                                                            if (pausedMediaTabId == tabId) pausedMediaTabId = null
                                                            if (lastMediaTabId == tabId) lastMediaTabId = null
                                                        } else if (pausedMediaTabId == tabId || latestSettings.backgroundPlayEnabled) {
                                                            lastMediaTabId = tabId
                                                            pausedMediaTabId = tabId
                                                        } else if (pausedMediaTabId == tabId) {
                                                            pausedMediaTabId = null
                                                        }
                                                    }
                                                },
                                                onMediaCleared = { tabId ->
                                                    playingMediaTabIds = playingMediaTabIds - tabId
                                                    if (pausedMediaTabId == tabId) pausedMediaTabId = null
                                                    if (lastMediaTabId == tabId) lastMediaTabId = null
                                                },
                                                onMediaProgressChanged = { tabId, playing, posMs, durMs ->
                                                    if (playing) {
                                                        lastMediaTabId = tabId
                                                    }
                                                    if (latestMediaServiceActive || playing) {
                                                        BackgroundMediaService.updateProgress(
                                                            context = context,
                                                            isPlaying = playing,
                                                            positionMs = posMs,
                                                            durationMs = durMs
                                                        )
                                                    }
                                                },
                                                onShowFullscreenView = { view, callback ->
                                                    fullscreenVideoView = view
                                                    customViewCallback = callback
                                                },
                                                onHideFullscreenView = {
                                                    fullscreenVideoView = null
                                                    customViewCallback = null
                                                },
                                                onRenderProcessCrashed = { crashedTabId ->
                                                    viewModel.recoverFromRendererCrash(crashedTabId)
                                                },
                                                onRenderProcessAutoRecovered = { recoveredTabId ->
                                                    viewModel.recoverFromRendererKill(recoveredTabId)
                                                },
                                                onPageLoadError = viewModel::onPageLoadError,
                                                onReloadLoopDetected = viewModel::onReloadLoopStopped,
                                                onPullToRefresh = {
                                                    viewModel.reloadPage()
                                                },
                                                isHostedActive = visibleWebTabId == activeTab.id
                                            )

                                            activeTab.webError?.let { loadErr ->
                                                Surface(
                                                    color = MaterialTheme.colorScheme.background,
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .testTag("web_error_recovery_card")
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .verticalScroll(rememberScrollState())
                                                            .padding(24.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Surface(
                                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                            shape = MaterialTheme.shapes.extraLarge,
                                                            tonalElevation = 2.dp,
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .widthIn(max = 460.dp)
                                                        ) {
                                                            Column(
                                                                modifier = Modifier.padding(24.dp),
                                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                                verticalArrangement = Arrangement.spacedBy(12.dp)
                                                            ) {
                                                                Surface(
                                                                    color = MaterialTheme.colorScheme.errorContainer,
                                                                    shape = MaterialTheme.shapes.large
                                                                ) {
                                                                    Icon(
                                                                        imageVector = if (loadErr.isSecurityError) Icons.Rounded.GppBad else Icons.Rounded.WifiOff,
                                                                        contentDescription = null,
                                                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                                                        modifier = Modifier
                                                                            .padding(14.dp)
                                                                            .size(32.dp)
                                                                    )
                                                                }
                                                                Text(
                                                                    text = if (loadErr.isSecurityError) {
                                                                        stringResource(R.string.web_security_error_title)
                                                                    } else {
                                                                        stringResource(R.string.web_error_title)
                                                                    },
                                                                    style = MaterialTheme.typography.titleLarge,
                                                                    fontWeight = FontWeight.Bold,
                                                                    textAlign = TextAlign.Center
                                                                )
                                                                Surface(
                                                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                                                                    shape = MaterialTheme.shapes.small
                                                                ) {
                                                                    Text(
                                                                        text = loadErr.description,
                                                                        style = MaterialTheme.typography.labelMedium,
                                                                        fontWeight = FontWeight.SemiBold,
                                                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                                    )
                                                                }
                                                                Text(
                                                                    text = loadErr.failingUrl,
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    color = MaterialTheme.colorScheme.primary,
                                                                    maxLines = 2,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                    textAlign = TextAlign.Center
                                                                )
                                                                Text(
                                                                    text = if (loadErr.isSecurityError) {
                                                                        stringResource(R.string.web_security_error_subtitle)
                                                                    } else {
                                                                        stringResource(R.string.web_error_subtitle)
                                                                    },
                                                                    style = MaterialTheme.typography.bodyMedium,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    textAlign = TextAlign.Center
                                                                )
                                                                Spacer(Modifier.height(4.dp))
                                                                if (!loadErr.isSecurityError) {
                                                                    Button(
                                                                        onClick = { viewModel.retryWithCloudflareDoh(activeTab.id) },
                                                                        modifier = Modifier
                                                                            .fillMaxWidth()
                                                                            .heightIn(min = 48.dp)
                                                                            .testTag("web_error_doh_retry_button")
                                                                    ) {
                                                                        Icon(
                                                                            imageVector = Icons.Rounded.Dns,
                                                                            contentDescription = null,
                                                                            modifier = Modifier.size(18.dp)
                                                                        )
                                                                        Spacer(Modifier.size(8.dp))
                                                                        Text(stringResource(R.string.web_error_retry_doh))
                                                                    }
                                                                }
                                                                FilledTonalButton(
                                                                    onClick = { viewModel.reloadPage() },
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        .heightIn(min = 48.dp)
                                                                        .testTag("web_error_retry_button")
                                                                ) {
                                                                    Icon(
                                                                        imageVector = Icons.Rounded.Refresh,
                                                                        contentDescription = null,
                                                                        modifier = Modifier.size(18.dp)
                                                                    )
                                                                    Spacer(Modifier.size(8.dp))
                                                                    Text(stringResource(R.string.web_error_retry))
                                                                }
                                                                loadErr.httpFallbackUrl?.let { fallbackHttp ->
                                                                    OutlinedButton(
                                                                        onClick = {
                                                                            viewModel.openHttpFallbackInTab(activeTab.id, fallbackHttp)
                                                                        },
                                                                        modifier = Modifier
                                                                            .fillMaxWidth()
                                                                            .heightIn(min = 48.dp)
                                                                            .testTag("web_error_http_fallback_button")
                                                                    ) {
                                                                        Icon(
                                                                            imageVector = Icons.Rounded.LockOpen,
                                                                            contentDescription = null,
                                                                            modifier = Modifier.size(18.dp)
                                                                        )
                                                                        Spacer(Modifier.size(8.dp))
                                                                        Text(stringResource(R.string.web_error_load_http_fallback))
                                                                    }
                                                                }
                                                                if (!loadErr.isSecurityError) {
                                                                    OutlinedButton(
                                                                        onClick = { viewModel.toggleDesktopModeForActiveTab() },
                                                                        modifier = Modifier
                                                                            .fillMaxWidth()
                                                                            .heightIn(min = 48.dp)
                                                                            .testTag("web_error_toggle_ua_button")
                                                                    ) {
                                                                        Icon(
                                                                            imageVector = if (activeTab.isDesktopMode) Icons.Rounded.Smartphone else Icons.Rounded.DesktopWindows,
                                                                            contentDescription = null,
                                                                            modifier = Modifier.size(18.dp)
                                                                        )
                                                                        Spacer(Modifier.size(8.dp))
                                                                        Text(
                                                                            if (activeTab.isDesktopMode) {
                                                                                stringResource(R.string.web_error_switch_mobile)
                                                                            } else {
                                                                                stringResource(R.string.web_error_switch_desktop)
                                                                            }
                                                                        )
                                                                    }
                                                                    TextButton(
                                                                        onClick = {
                                                                            openUrlInExternalBrowser(
                                                                                context = context,
                                                                                url = loadErr.failingUrl,
                                                                                chooserTitle = "Open link in browser",
                                                                                onMessage = viewModel::notifyMessage
                                                                            )
                                                                        },
                                                                        modifier = Modifier
                                                                            .fillMaxWidth()
                                                                            .heightIn(min = 48.dp)
                                                                            .testTag("web_error_external_browser_button")
                                                                    ) {
                                                                        Icon(
                                                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                                                            contentDescription = null,
                                                                            modifier = Modifier.size(18.dp)
                                                                        )
                                                                        Spacer(Modifier.size(8.dp))
                                                                        Text(stringResource(R.string.web_error_open_external))
                                                                    }
                                                                } else {
                                                                    OutlinedButton(
                                                                        onClick = { viewModel.goHome() },
                                                                        modifier = Modifier
                                                                            .fillMaxWidth()
                                                                            .heightIn(min = 48.dp)
                                                                            .testTag("web_security_go_home_button")
                                                                    ) {
                                                                        Text("Go Home Safely")
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        OmniboxSuggestionOverlay(
                                            visible = !isInPictureInPictureMode && !introActive && isOmniboxFocused,
                                            query = omniboxText,
                                            searchEngine = settings.searchEngine,
                                            bookmarks = bookmarks,
                                            history = history,
                                            isBottomToolbar = bottomOmnibox,
                                            isWideLayout = isWideLayout,
                                            onSelectUrl = { target ->
                                                focusManager.clearFocus()
                                                isOmniboxFocused = false
                                                viewModel.submitOmniboxInput(target)
                                            },
                                            onDismiss = {
                                                focusManager.clearFocus()
                                                isOmniboxFocused = false
                                            },
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }

                                    if (!isInPictureInPictureMode &&
                                        !activeTab.isHome &&
                                        !dismissedAutofillUrl &&
                                        matchingCredentials.isNotEmpty() &&
                                        loginFormTabIds.contains(activeTab.id)
                                    ) {
                                        val primaryCred = matchingCredentials.first()
                                        Surface(
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            tonalElevation = 4.dp,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("autofill_suggestion_bar")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Key,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "Saved login for ${primaryCred.host}",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = primaryCred.username,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                FilledTonalButton(
                                                    onClick = { viewModel.autofillCredentialInActiveTab(primaryCred) },
                                                    modifier = Modifier.testTag("autofill_fill_now_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Rounded.Login,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Text("  Fill")
                                                }
                                                if (matchingCredentials.size > 1) {
                                                    TextButton(
                                                        onClick = {
                                                            viewModel.navigateTo(BrowserDestination.PASSWORD_MANAGER)
                                                        }
                                                    ) {
                                                        Text("All (${matchingCredentials.size})")
                                                    }
                                                }
                                                IconButton(onClick = { dismissedAutofillUrl = true }) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Close,
                                                        contentDescription = "Dismiss autofill"
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (!isInPictureInPictureMode &&
                                        !introActive &&
                                        activeMediaTarget != null &&
                                        (activeMediaTarget.tab.id != activeTab.id || activeTab.isHome)
                                    ) {
                                        val mediaTab = activeMediaTarget.tab
                                        BackgroundMediaMiniControlBar(
                                            title = mediaTab.title.ifBlank { mediaTab.displayHost },
                                            host = mediaTab.displayHost,
                                            isPlaying = activeMediaTarget.isPlaying,
                                            onOpenMediaTab = { viewModel.selectTab(mediaTab.id) },
                                            onRewind = {
                                                webViewPool.controlBackgroundMedia(
                                                    command = BackgroundMediaService.CMD_REWIND,
                                                    preferredTabId = mediaTab.id
                                                )
                                            },
                                            onPlayPause = {
                                                val nextPlay = !activeMediaTarget.isPlaying
                                                if (!nextPlay) {
                                                    pausedMediaTabId = mediaTab.id
                                                }
                                                webViewPool.controlBackgroundMedia(
                                                    command = if (nextPlay) BackgroundMediaService.CMD_PLAY else BackgroundMediaService.CMD_PAUSE,
                                                    preferredTabId = mediaTab.id
                                                )
                                            },
                                            onForward = {
                                                webViewPool.controlBackgroundMedia(
                                                    command = BackgroundMediaService.CMD_FORWARD,
                                                    preferredTabId = mediaTab.id
                                                )
                                            },
                                            onStop = {
                                                pausedMediaTabId = null
                                                playingMediaTabIds = emptySet()
                                                lastMediaTabId = null
                                                webViewPool.clearMediaTab(null)
                                                webViewPool.stopBackgroundPlayAndPauseMedia()
                                                BackgroundMediaService.stop(context)
                                            }
                                        )
                                    }

                                    if (!isInPictureInPictureMode && ttsState.isSpeaking) {
                                        TtsMiniPlayerBar(
                                            state = ttsState,
                                            onCycleRate = {
                                                val nextRate = when {
                                                    ttsState.speechRate < 1.0f -> 1.0f
                                                    ttsState.speechRate < 1.25f -> 1.25f
                                                    ttsState.speechRate < 1.5f -> 1.5f
                                                    ttsState.speechRate < 2.0f -> 2.0f
                                                    else -> 0.75f
                                                }
                                                viewModel.ttsManager.setSpeechRate(nextRate)
                                            },
                                            onStop = { viewModel.ttsManager.stop() }
                                        )
                                    }

                                    if (!isInPictureInPictureMode && !introActive && bottomOmnibox) {
                                        renderAddressBar()
                                    } else if (!isInPictureInPictureMode && !introActive) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(
                                                    if (activeTab.isHome) Modifier
                                                    else Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = settings.surfaceOpacity))
                                                )
                                                .navigationBarsPadding()
                                        )
                                    }
                                }
                            }
                        }

                        BrowserDestination.TAB_SWITCHER -> {
                            TabSwitcherScreen(
                                tabs = tabs,
                                activeTabId = activeTab.id,
                                canReopenClosedTab = canReopenClosedTab,
                                onSelectTab = { viewModel.selectTab(it) },
                                onCloseTab = { viewModel.closeTab(it) },
                                onMoveTab = viewModel::moveTab,
                                onReopenClosedTab = { viewModel.reopenLastClosedTab() },
                                onNewTab = { incognito ->
                                    viewModel.openUrlInNewTab(HOME_URL, incognito = incognito)
                                },
                                onCloseAllTabs = { incognitoOnly ->
                                    viewModel.closeAllTabs(incognitoOnly)
                                },
                                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                            )
                        }

                        BrowserDestination.DOWNLOADS -> {
                            DownloadsScreen(
                                downloads = downloads,
                                onOpenDownload = { viewModel.openDownload(it) },
                                onShareDownload = { viewModel.shareDownload(it) },
                                onPauseDownload = { viewModel.pauseDownload(it) },
                                onResumeDownload = { viewModel.resumeDownload(it) },
                                onRenameDownload = { item, newName -> viewModel.renameDownload(item, newName) },
                                onCopyDownloadLink = { viewModel.copyDownloadLink(it) },
                                onDeleteDownload = { viewModel.deleteDownload(it) },
                                onClearCompleted = { viewModel.clearCompletedDownloads() },
                                onAddUrlDownload = { url -> viewModel.startDownload(url) },
                                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                            )
                        }

                        BrowserDestination.LIBRARY -> {
                            LibraryScreen(
                                bookmarks = bookmarks,
                                history = history,
                                initialTab = libraryInitialTab,
                                onOpenUrl = { url ->
                                    viewModel.submitOmniboxInput(url)
                                    viewModel.navigateTo(BrowserDestination.BROWSER)
                                },
                                onDeleteBookmark = { viewModel.deleteBookmark(it) },
                                onDeleteHistoryItem = { viewModel.deleteHistoryItem(it) },
                                onClearHistory = { viewModel.clearHistory() },
                                onExportBookmarks = {
                                    exportDialogInitialCategories = setOf(BackupCategory.BOOKMARKS)
                                },
                                onImportBookmarks = launchImportFilePicker,
                                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                            )
                        }

                        BrowserDestination.SETTINGS -> {
                            SettingsScreen(
                                settings = settings,
                                onSetThemeMode = viewModel::setThemeMode,
                                onSetSearchEngine = viewModel::setSearchEngine,
                                onSetAdBlockEnabled = viewModel::setAdBlockEnabled,
                                onSetCosmeticFilterEnabled = viewModel::setCosmeticFilterEnabled,
                                onSetJavaScriptEnabled = viewModel::setJavaScriptEnabled,
                                onSetForceDarkWebContent = viewModel::setForceDarkWebContent,
                                onSetDesktopModeDefault = viewModel::setDesktopModeDefault,
                                onRemoveAllowlistHost = viewModel::removeAllowlistHost,
                                onClearAllBrowsingData = viewModel::clearAllBrowsingData,
                                onOpenThemeStudio = { viewModel.navigateTo(BrowserDestination.THEME_STUDIO) },
                                onSetBottomAddressBar = viewModel::setBottomAddressBar,
                                onSetSingleLineToolbar = viewModel::setSingleLineToolbar,
                                onSetShowNavBack = viewModel::setShowNavBack,
                                onSetShowNavForward = viewModel::setShowNavForward,
                                onSetShowNavDownload = viewModel::setShowNavDownload,
                                onSetIconEffect = viewModel::setIconEffect,
                                onSetSafeBrowsingEnabled = viewModel::setSafeBrowsingEnabled,
                                onSetHttpsFirstEnabled = viewModel::setHttpsFirstEnabled,
                                onSetStrictMixedContent = viewModel::setStrictMixedContent,
                                onSetBlockThirdPartyCookies = viewModel::setBlockThirdPartyCookies,
                                onExportBackup = {
                                    exportDialogInitialCategories = BackupCategory.entries.toSet()
                                },
                                onImportBackup = launchImportFilePicker,
                                onOpenEqualizerStudio = { viewModel.navigateTo(BrowserDestination.EQUALIZER_STUDIO) },
                                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                            )
                        }

                        BrowserDestination.SAVED_PAGES -> {
                            SavedPagesScreen(
                                savedPages = savedPages,
                                onOpenSavedPage = { page -> viewModel.openSavedPage(page) },
                                onDeleteSavedPage = { page -> viewModel.deleteSavedPage(page) },
                                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                            )
                        }

                        BrowserDestination.ADBLOCK_FILTERS -> {
                            AdblockFiltersScreen(
                                builtinHostCount = viewModel.adBlockEngine.defaultHostCount,
                                customRules = customAdRules,
                                cosmeticRules = cosmeticRules,
                                allowlistedHosts = settings.allowlistedHosts,
                                currentHost = if (activeTab.isHome) null else activeTab.displayHost.lowercase().removePrefix("www."),
                                onAddCustomRule = viewModel::addCustomAdRule,
                                onDeleteCustomRule = viewModel::deleteCustomAdRule,
                                onDeleteCosmeticRule = viewModel::deleteCosmeticRule,
                                onToggleAllowlistHost = viewModel::toggleAllowlistForHost,
                                onRemoveAllowlistHost = viewModel::removeAllowlistHost,
                                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                            )
                        }

                        BrowserDestination.SITE_SETTINGS -> {
                            SiteSettingsScreen(
                                currentHost = if (activeTab.isHome) null else activeTab.displayHost.lowercase().removePrefix("www."),
                                siteSettings = siteSettings,
                                allowlistedHosts = settings.allowlistedHosts,
                                defaultDesktopMode = settings.desktopModeDefault,
                                onUpsertSiteSetting = viewModel::upsertSiteSetting,
                                onDeleteSiteSetting = viewModel::deleteSiteSetting,
                                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                            )
                        }

                        BrowserDestination.USERSCRIPTS -> {
                            UserscriptsScreen(
                                userscripts = userscripts,
                                onSaveUserscript = viewModel::saveUserscript,
                                onDeleteUserscript = viewModel::deleteUserscript,
                                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                            )
                        }

                        BrowserDestination.PASSWORD_MANAGER -> {
                            PasswordManagerScreen(
                                credentials = credentials,
                                currentHost = if (activeTab.isHome) null else activeTab.displayHost.lowercase().removePrefix("www."),
                                currentUrl = if (activeTab.isHome) null else activeTab.url,
                                onSaveCredential = viewModel::saveCredential,
                                onDeleteCredential = viewModel::deleteCredential,
                                onAutofillCredential = viewModel::autofillCredentialInActiveTab,
                                onMessage = viewModel::notifyMessage,
                                onExportPasswords = {
                                    exportDialogInitialCategories = setOf(BackupCategory.PASSWORDS)
                                },
                                onImportPasswords = launchImportFilePicker,
                                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                            )
                        }

                        BrowserDestination.QR_SCANNER -> {
                            QrScannerScreen(
                                onQrScanned = { raw ->
                                    viewModel.submitOmniboxInput(raw)
                                    viewModel.navigateTo(BrowserDestination.BROWSER)
                                },
                                onMessage = viewModel::notifyMessage,
                                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                            )
                        }

                        BrowserDestination.READER_MODE -> {
                            val article = readerArticle
                            if (article != null) {
                                ReaderModeScreen(
                                    article = article,
                                    textStyleOption = settings.textStyleOption,
                                    onReadAloud = { title, text ->
                                        viewModel.onTextExtractedForTts(title, text)
                                    },
                                    onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                                )
                            } else {
                                LaunchedEffect(Unit) {
                                    viewModel.navigateTo(BrowserDestination.BROWSER)
                                }
                            }
                        }

                        BrowserDestination.PAGE_SOURCE -> {
                            val source = pageSource
                            if (source != null) {
                                PageSourceScreen(
                                    sourceData = source,
                                    onPreviewHtml = { src ->
                                        viewModel.openHtmlPreview(
                                            title = src.title.ifBlank { "Page HTML" },
                                            html = src.html,
                                            baseUrl = src.url
                                        )
                                    },
                                    onMessage = viewModel::notifyMessage,
                                    onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                                )
                            } else {
                                LaunchedEffect(Unit) {
                                    viewModel.navigateTo(BrowserDestination.BROWSER)
                                }
                            }
                        }

                        BrowserDestination.EXTENSIONS -> {
                            ExtensionsScreen(
                                extensions = extensions,
                                installingExtId = installingExtensionId,
                                onOpenChromeWebStore = {
                                    viewModel.openUrlInNewTab(
                                        url = "https://chromewebstore.google.com/",
                                        incognito = false,
                                        switchToTab = true
                                    )
                                },
                                onInstallByIdOrUrl = viewModel::installExtensionFromChromeStore,
                                onInstallFromLocalUri = viewModel::installExtensionFromLocalUri,
                                onToggleExtension = viewModel::setExtensionEnabled,
                                onOpenPopup = { ext, openOptions ->
                                    activeExtensionPopup = ext to openOptions
                                },
                                onDeleteExtension = viewModel::uninstallExtension,
                                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                            )
                        }

                        BrowserDestination.THEME_STUDIO -> {
                            ThemeStudioScreen(
                                settings = settings,
                                onSetThemeMode = viewModel::setThemeMode,
                                onSetOledBlackMode = viewModel::setOledBlackMode,
                                onSetThemeAccent = viewModel::setThemeAccent,
                                onSetCustomAccentArgb = viewModel::setCustomAccentArgb,
                                onSetWallpaperStyle = viewModel::setWallpaperStyle,
                                onPickCustomWallpaperUri = viewModel::setCustomWallpaperFromUri,
                                onSetWallpaperDim = viewModel::setWallpaperDim,
                                onSetWallpaperBlur = viewModel::setWallpaperBlur,
                                onSetAnimatedWallpaper = viewModel::setAnimatedWallpaper,
                                onSetAnimationStyle = viewModel::setAnimationStyle,
                                onSetIconEffect = viewModel::setIconEffect,
                                onSetUiTextScale = viewModel::setUiTextScale,
                                onSetWebTextZoom = viewModel::setWebTextZoom,
                                onSetTextStyleOption = viewModel::setTextStyleOption,
                                onSetCornerStyle = viewModel::setCornerStyle,
                                onSetSurfaceOpacity = viewModel::setSurfaceOpacity,
                                onSetBottomAddressBar = viewModel::setBottomAddressBar,
                                onSetSingleLineToolbar = viewModel::setSingleLineToolbar,
                                onSetShowNavBack = viewModel::setShowNavBack,
                                onSetShowNavForward = viewModel::setShowNavForward,
                                onSetShowNavDownload = viewModel::setShowNavDownload,
                                onApplyPreset = viewModel::applyThemePreset,
                                onResetDefaults = viewModel::resetThemeToDefaults,
                                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                            )
                        }

                        BrowserDestination.EQUALIZER_STUDIO -> {
                            EqualizerStudioScreen(
                                config = audioEffectConfig,
                                status = audioDspStatus,
                                isPreviewPlaying = isAudioPreviewPlaying,
                                onTogglePreview = viewModel::toggleAudioPreview,
                                onStopPreview = viewModel::stopAudioPreview,
                                onSetDspEngine = viewModel::setEqDspEngine,
                                onSetEnabled = viewModel::setEqEnabled,
                                onSetBandCount = viewModel::setEqBandCount,
                                onUpdateBandGain = viewModel::updateEqBandGain,
                                onSelectPreset = viewModel::selectEqPreset,
                                onSaveCustomPreset = viewModel::saveCustomEqPreset,
                                onDeleteCustomPreset = viewModel::deleteCustomEqPreset,
                                onToggleSpeaker = viewModel::toggleSurroundSpeaker,
                                onSetSpeakerMask = viewModel::setSurroundSpeakerMask,
                                onSetBassBoost = viewModel::setEqBassBoost,
                                onSetVirtualizer3D = viewModel::setEqVirtualizer3D,
                                onSetLoudnessGain = viewModel::setEqLoudnessGain,
                                onSetReverbRoom = viewModel::setEqReverbRoom,
                                onResetAll = viewModel::resetEqAnd3D,
                                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                            )
                        }

                        BrowserDestination.DOCUMENT_READER -> {
                            DocumentReaderScreen(
                                state = documentReaderState,
                                onOpenDocumentUri = { uri, mime -> viewModel.openDocumentUri(uri, mime) },
                                onMessage = viewModel::notifyMessage,
                                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                            )
                        }

                        BrowserDestination.HTML_PREVIEW -> {
                            HtmlPreviewScreen(
                                state = htmlPreviewState,
                                onCodeChanged = viewModel::updateHtmlPreviewCode,
                                onOpenHtmlUri = { uri -> viewModel.openHtmlPreviewFromUri(uri) },
                                onOpenInBrowserTab = { url ->
                                    viewModel.openUrlInNewTab(url, incognito = false, switchToTab = true)
                                },
                                onMessage = viewModel::notifyMessage,
                                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                            )
                        }
                    }
                }

                // Fullscreen HTML5 video view overlay
                fullscreenVideoView?.let { videoView ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                    ) {
                        AndroidView(
                            factory = {
                                runCatching { (videoView.parent as? ViewGroup)?.removeView(videoView) }
                                videoView.apply { keepScreenOn = true }
                            },
                            update = { view ->
                                runCatching { view.keepScreenOn = true }
                            },
                            onRelease = { view ->
                                runCatching { (view.parent as? ViewGroup)?.removeView(view) }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

            AnimatedVisibility(
                visible = showLaunchIntro && !isInPictureInPictureMode,
                enter = EnterTransition.None,
                exit = fadeOut(tween(LAUNCH_INTRO_EXIT_FADE_MS))
            ) {
                LaunchIntroOverlay(onFinished = onLaunchIntroFinished)
            }
        }

        if (showShieldSheet) {
            PrivacyShieldSheet(
                activeTab = activeTab,
                adBlockEnabled = settings.adBlockEnabled,
                totalAdsBlocked = settings.totalAdsBlocked,
                isSiteAllowlisted = isSiteAllowlisted,
                onToggleGlobalAdBlock = viewModel::setAdBlockEnabled,
                onToggleSiteAllowlist = viewModel::toggleAllowlistForHost,
                onOpenSettings = { viewModel.navigateTo(BrowserDestination.SETTINGS) },
                onDismiss = { showShieldSheet = false }
            )
        }

        if (showMenuSheet) {
            val cleanHost = activeTab.displayHost.lowercase().removePrefix("www.")
            val siteOverride = if (activeTab.isHome) null else siteSettings.firstOrNull {
                it.host.equals(cleanHost, ignoreCase = true)
            }
            val effectiveMenuTab = activeTab.copy(
                isDesktopMode = siteOverride?.desktopMode ?: activeTab.isDesktopMode
            )
            val effectiveMenuSettings = settings.copy(
                javaScriptEnabled = siteOverride?.jsEnabled ?: settings.javaScriptEnabled,
                forceContextMenuEnabled = siteOverride?.forceContextMenu ?: settings.forceContextMenuEnabled
            )
            BrowserMenuSheet(
                activeTab = effectiveMenuTab,
                settings = effectiveMenuSettings,
                extensions = extensions,
                canReopenClosedTab = canReopenClosedTab,
                isDarkTheme = isDarkTheme,
                isBookmarked = isBookmarked,
                isSiteAllowlisted = isSiteAllowlisted,
                callbacks = menuCallbacks,
                onDismiss = { showMenuSheet = false }
            )
        }

        activeExtensionPopup?.let { (ext, openOptions) ->
            key(ext.id, openOptions) {
                ExtensionPopupSheet(
                    extension = ext,
                    openOptions = openOptions,
                    activeTabUrl = activeTab.url,
                    activeTabTitle = activeTab.title,
                    onOpenTab = { url -> viewModel.openUrlInNewTab(url, incognito = false) },
                    onSendMessageToActiveTab = viewModel::sendExtensionMessageToActiveTab,
                    onDismiss = { activeExtensionPopup = null }
                )
            }
        }

        if (showExtensionPickerSheet && extensions.isNotEmpty()) {
            ExtensionQuickPickerSheet(
                extensions = extensions,
                onToggleExtension = viewModel::setExtensionEnabled,
                onOpenPopup = { ext, openOptions ->
                    activeExtensionPopup = ext to openOptions
                },
                onManageExtensions = {
                    viewModel.navigateTo(BrowserDestination.EXTENSIONS)
                },
                onDismiss = { showExtensionPickerSheet = false }
            )
        }

        if (showResourcesSheet) {
            GrabberAndResourcesSheet(
                title = if (resourcesMediaOnly) "Media Grabber" else "Page Resources",
                resources = activeTab.capturedResources,
                mediaOnlyDefault = resourcesMediaOnly,
                onDownloadUrl = { url -> viewModel.startDownload(url) },
                onOpenInNewTab = { url -> viewModel.openUrlInNewTab(url, incognito = false) },
                onMessage = viewModel::notifyMessage,
                onDismiss = { showResourcesSheet = false }
            )
        }

        if (showDnsDialog) {
            CustomDnsDialog(
                currentProvider = settings.dnsProvider,
                currentCustomUrl = settings.customDnsUrl,
                currentHost = if (activeTab.isHome) null else activeTab.displayHost,
                onSaveDns = { provider, customUrl ->
                    viewModel.setDnsConfig(provider, customUrl)
                    viewModel.notifyMessage("Custom DNS set to ${provider.label}")
                },
                onDismiss = { showDnsDialog = false }
            )
        }

        if (showTranslateDialog) {
            TranslatePageDialog(
                onSelectLanguage = { langCode -> viewModel.translateCurrentPage(langCode) },
                onDismiss = { showTranslateDialog = false }
            )
        }

        if (showCookiesDialog) {
            ImportCookiesDialog(
                host = activeTab.displayHost,
                onImport = { raw -> viewModel.importCookiesForCurrentSite(raw) },
                onDismiss = { showCookiesDialog = false }
            )
        }

        if (showAboutDialog) {
            AboutBrowserDialog(
                totalAdsBlocked = settings.totalAdsBlocked,
                iconEffect = settings.iconEffect,
                onDismiss = { showAboutDialog = false }
            )
        }

        if (showIconEffectSheet) {
            BrowserIconEffectSelectorSheet(
                currentEffect = settings.iconEffect,
                onSelect = viewModel::setIconEffect,
                onDismiss = { showIconEffectSheet = false }
            )
        }

        if (showClearDataDialog) {
            AlertDialog(
                onDismissRequest = { showClearDataDialog = false },
                title = { Text("Clear Browsing Data?") },
                text = {
                    Text("This will clear your browsing history, cookies, and cached web files. Bookmarks and downloads stay intact.")
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.clearAllBrowsingData()
                            showClearDataDialog = false
                        }
                    ) {
                        Text("Clear All", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showClearDataDialog = false }) { Text("Cancel") }
                }
            )
        }

        pendingLinkAction?.let { linkAction ->
            AlertDialog(
                onDismissRequest = { pendingLinkAction = null },
                title = {
                    Text(text = if (linkAction.isImage) "Image Options" else "Link Options")
                },
                text = {
                    Text(
                        text = linkAction.url,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                confirmButton = {
                    Column {
                        TextButton(
                            onClick = {
                                viewModel.openUrlInNewTab(linkAction.url, incognito = false)
                                pendingLinkAction = null
                            }
                        ) { Text("Open in New Tab") }
                        TextButton(
                            onClick = {
                                viewModel.openUrlInNewTab(linkAction.url, incognito = true)
                                pendingLinkAction = null
                            }
                        ) { Text("Open in Private Tab") }
                        TextButton(
                            onClick = {
                                viewModel.startDownload(linkAction.url)
                                pendingLinkAction = null
                            }
                        ) { Text(if (linkAction.isImage) "Download Image" else "Download Link") }
                        TextButton(
                            onClick = {
                                copyToClipboard(context, "URL", linkAction.url)
                                viewModel.notifyMessage("Link copied to clipboard")
                                pendingLinkAction = null
                            }
                        ) { Text("Copy Link") }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingLinkAction = null }) { Text("Cancel") }
                }
            )
        }

        pendingCredentialPrompt?.let { prompt ->
            var hostInput by remember(prompt) { mutableStateOf(prompt.host) }
            var userInput by remember(prompt) { mutableStateOf(prompt.username) }
            var passInput by remember(prompt) { mutableStateOf(prompt.password) }
            var revealPass by remember(prompt) { mutableStateOf(false) }
            val isUpdate = prompt.existingCredentialId != null

            AlertDialog(
                onDismissRequest = viewModel::dismissPendingCredential,
                icon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                title = {
                    Text(if (isUpdate) "Update Saved Password?" else "Save Login Details?")
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (isUpdate) {
                                "Update the saved password for ${prompt.host}?"
                            } else {
                                "Save your username and password for future autofill, editing, or removal in Password Manager."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = hostInput,
                            onValueChange = { hostInput = it },
                            singleLine = true,
                            label = { Text("Website") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = userInput,
                            onValueChange = { userInput = it },
                            singleLine = true,
                            label = { Text("Username / Email") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("save_login_username_input")
                        )
                        OutlinedTextField(
                            value = passInput,
                            onValueChange = { passInput = it },
                            singleLine = true,
                            visualTransformation = if (revealPass) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { revealPass = !revealPass }) {
                                    Icon(
                                        imageVector = if (revealPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle password visibility"
                                    )
                                }
                            },
                            label = { Text("Password") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("save_login_password_input")
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.confirmSavePendingCredential(hostInput, userInput, passInput)
                        },
                        enabled = hostInput.isNotBlank() && userInput.isNotBlank() && passInput.isNotBlank(),
                        modifier = Modifier.testTag("confirm_save_login_button")
                    ) {
                        Text(if (isUpdate) "Update" else "Save")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = viewModel::dismissPendingCredential,
                        modifier = Modifier.testTag("dismiss_save_login_button")
                    ) {
                        Text("Not now")
                    }
                }
            )
        }

        pendingHiddenLinkPrompt?.let { prompt ->
            val hiddenHost = HiddenLinkGuard.extractHost(prompt.hiddenUrl) ?: prompt.hiddenUrl
            val mainHost = prompt.mainUrl?.let { HiddenLinkGuard.extractHost(it) ?: it }
            AlertDialog(
                onDismissRequest = { pendingHiddenLinkPrompt = null },
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                title = {
                    Text(stringResource(R.string.hidden_link_dialog_title))
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "This page attempted to open a hidden link:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = hiddenHost,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = HiddenLinkGuard.formatDisplayHostAndPath(prompt.hiddenUrl),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (!prompt.mainUrl.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "Main link (${mainHost ?: ""})",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = HiddenLinkGuard.formatDisplayHostAndPath(prompt.mainUrl),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Text(
                                text = "Choose Yes to open the hidden link in a new tab, or No to block it and open the main link.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                text = "Choose Yes to open this hidden link in a new tab, or No to block it and stay on this page.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val targetTab = tabs.firstOrNull { it.id == prompt.tabId } ?: activeTab
                            viewModel.openUrlInNewTab(
                                url = prompt.hiddenUrl,
                                incognito = targetTab.isIncognito,
                                switchToTab = true
                            )
                            pendingHiddenLinkPrompt = null
                        },
                        modifier = Modifier.testTag("hidden_link_allow_button")
                    ) {
                        Text(stringResource(R.string.hidden_link_yes_open_new_tab))
                    }
                },
                dismissButton = {
                    OutlinedButton(
                        onClick = {
                            val mainToOpen = prompt.mainUrl
                            val targetTabId = prompt.tabId
                            pendingHiddenLinkPrompt = null
                            if (!mainToOpen.isNullOrBlank()) {
                                viewModel.openBypassedUrlInTab(targetTabId, mainToOpen)
                            }
                        },
                        modifier = Modifier.testTag("hidden_link_deny_button")
                    ) {
                        Text(
                            if (!prompt.mainUrl.isNullOrBlank()) {
                                stringResource(R.string.hidden_link_no_open_main)
                            } else {
                                stringResource(R.string.hidden_link_no_block)
                            }
                        )
                    }
                },
                modifier = Modifier.testTag("hidden_link_permission_dialog")
            )
        }

        exportDialogInitialCategories?.let { initialCats ->
            val counts = remember(
                bookmarks,
                shortcuts,
                credentials,
                history,
                userscripts,
                customAdRules,
                siteSettings,
                cosmeticRules
            ) {
                mapOf(
                    BackupCategory.BOOKMARKS to bookmarks.size,
                    BackupCategory.SPEED_DIAL to shortcuts.size,
                    BackupCategory.PASSWORDS to credentials.size,
                    BackupCategory.HISTORY to history.size,
                    BackupCategory.USERSCRIPTS to userscripts.size,
                    BackupCategory.AD_RULES to customAdRules.size,
                    BackupCategory.SITE_SETTINGS to siteSettings.size,
                    BackupCategory.COSMETIC_RULES to cosmeticRules.size,
                    BackupCategory.SETTINGS to 1
                )
            }
            ExportBackupDialog(
                initialCategories = initialCats,
                itemCounts = counts,
                onConfirmExport = { chosenCategories, chosenFormat ->
                    exportDialogInitialCategories = null
                    pendingExportSpec = chosenCategories to chosenFormat
                    val prefix = when (chosenCategories) {
                        setOf(BackupCategory.BOOKMARKS) -> "aabrowse_bookmarks"
                        setOf(BackupCategory.SPEED_DIAL) -> "aabrowse_speed_dial"
                        setOf(BackupCategory.PASSWORDS) -> "aabrowse_passwords"
                        else -> "aabrowse_backup"
                    }
                    when (chosenFormat) {
                        BackupFileFormat.AA_BROWSE_JSON -> createJsonBackupLauncher.launch(
                            BrowserBackupEngine.suggestedFileName(prefix, "json")
                        )
                        BackupFileFormat.NETSCAPE_HTML -> createHtmlBookmarksLauncher.launch(
                            BrowserBackupEngine.suggestedFileName("aabrowse_bookmarks", "html")
                        )
                        BackupFileFormat.PASSWORDS_CSV -> createCsvPasswordsLauncher.launch(
                            BrowserBackupEngine.suggestedFileName("aabrowse_passwords", "csv")
                        )
                    }
                },
                onDismiss = { exportDialogInitialCategories = null }
            )
        }

        pendingImportReview?.let { review ->
            ImportPreviewDialog(
                review = review,
                onConfirmImport = { selectedCategories, mode ->
                    viewModel.confirmImportBackup(selectedCategories, mode)
                },
                onDismiss = viewModel::dismissPendingImportReview
            )
        }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    runCatching {
        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cb.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}

private fun extractLinksFromClipboard(context: Context): List<String> {
    return runCatching {
        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return@runCatching emptyList()
        val clip = cb.primaryClip ?: return@runCatching emptyList()
        val regex = Regex("""https?://[^\s<>"']+""")
        val urls = mutableListOf<String>()
        for (i in 0 until clip.itemCount) {
            val text = clip.getItemAt(i).coerceToText(context)?.toString() ?: continue
            regex.findAll(text).forEach { match ->
                urls.add(match.value.trimEnd('.', ',', ')', ']'))
            }
        }
        urls.distinct()
    }.getOrDefault(emptyList())
}

private fun pinShortcutToHomescreen(
    context: Context,
    title: String,
    url: String,
    onMessage: (String) -> Unit
) {
    runCatching {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            onMessage("Your home screen launcher does not support pinned shortcuts")
            return
        }
        val shortcut = ShortcutInfoCompat.Builder(context, "aa_pin_${url.hashCode()}")
            .setShortLabel(title.take(24))
            .setLongLabel(title.take(48))
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(
                Intent(Intent.ACTION_VIEW, Uri.parse(url), context, MainActivity::class.java)
            )
            .build()
        ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        onMessage("Shortcut requested for \"$title\"")
    }.onFailure {
        onMessage("Unable to pin shortcut for this page")
    }
}

private fun openUrlInExternalBrowser(
    context: Context,
    url: String,
    chooserTitle: String,
    onMessage: (String) -> Unit
) {
    runCatching {
        val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        val matches = context.packageManager.queryIntentActivities(
            viewIntent,
            PackageManager.MATCH_DEFAULT_ONLY
        ).filter { it.activityInfo.packageName != context.packageName }

        if (matches.isEmpty()) {
            context.startActivity(Intent.createChooser(viewIntent, chooserTitle))
        } else {
            val targetedIntents = matches.map { info ->
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    setPackage(info.activityInfo.packageName)
                }
            }
            val chooser = Intent.createChooser(targetedIntents.first(), chooserTitle).apply {
                if (targetedIntents.size > 1) {
                    putExtra(Intent.EXTRA_INITIAL_INTENTS, targetedIntents.drop(1).toTypedArray())
                }
            }
            context.startActivity(chooser)
        }
    }.onFailure {
        onMessage("No external browser available")
    }
}

private fun openUrlInNativeApp(
    context: Context,
    url: String,
    onMessage: (String) -> Unit
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching {
            val nonBrowserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER)
            }
            context.startActivity(nonBrowserIntent)
        }.onFailure {
            onMessage("No installed native app handles this link")
        }
    } else {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        val browserPackages = context.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
            PackageManager.MATCH_DEFAULT_ONLY
        ).map { it.activityInfo.packageName }.toSet()

        val nativeMatch = context.packageManager.queryIntentActivities(
            intent,
            PackageManager.MATCH_DEFAULT_ONLY
        ).firstOrNull {
            it.activityInfo.packageName != context.packageName &&
                !browserPackages.contains(it.activityInfo.packageName)
        }

        if (nativeMatch != null) {
            runCatching {
                context.startActivity(intent.apply { setPackage(nativeMatch.activityInfo.packageName) })
            }.onFailure {
                onMessage("No installed native app handles this link")
            }
        } else {
            onMessage("No installed native app handles this link")
        }
    }
}

private fun enterPictureInPicture(context: Context, onMessage: (String) -> Unit) {
    val activity = context as? Activity
    if (activity == null) {
        onMessage("Picture-in-Picture unavailable")
        return
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        runCatching {
            activity.enterPictureInPictureMode(PictureInPictureParams.Builder().build())
        }.onFailure {
            onMessage("Picture-in-Picture failed: ${it.localizedMessage ?: "Unsupported"}")
        }
    } else {
        onMessage("Picture-in-Picture requires Android 8.0+")
    }
}
