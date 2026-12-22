package com.example

import android.app.Application
import com.example.adblock.AdBlockEngine
import com.example.audio.SystemAudioEffectManager
import com.example.data.BrowserRepository
import com.example.data.local.BrowserDatabase
import com.example.data.prefs.BrowserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class AABrowseApplication : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val database: BrowserDatabase by lazy { BrowserDatabase.getInstance(this) }

    val preferencesRepository: BrowserPreferencesRepository by lazy {
        BrowserPreferencesRepository(this)
    }

    val browserRepository: BrowserRepository by lazy {
        BrowserRepository(
            tabDao = database.tabDao(),
            bookmarkDao = database.bookmarkDao(),
            historyDao = database.historyDao(),
            downloadDao = database.downloadDao(),
            shortcutDao = database.shortcutDao(),
            savedPageDao = database.savedPageDao(),
            userscriptDao = database.userscriptDao(),
            savedCredentialDao = database.savedCredentialDao(),
            customAdRuleDao = database.customAdRuleDao(),
            siteSettingDao = database.siteSettingDao(),
            cosmeticRuleDao = database.cosmeticRuleDao(),
            extensionDao = database.extensionDao()
        )
    }

    val adBlockEngine: AdBlockEngine by lazy { AdBlockEngine() }

    val audioEffectManager: SystemAudioEffectManager by lazy { SystemAudioEffectManager(this) }

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            preferencesRepository.migrateLegacyAudioClarityDefaultsIfNeeded()
            preferencesRepository.settingsFlow
                .map { it.audioEffectConfig }
                .distinctUntilChanged()
                .collect { cfg ->
                    audioEffectManager.applyConfig(cfg)
                }
        }
    }

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    @Volatile
    var activeWebViewPool: com.example.browser.WebViewPool? = null

    @Volatile
    var activeMediaTabId: String? = null

    @Volatile
    var onBackgroundPlayStoppedByUser: (() -> Unit)? = null

    @Volatile
    var onMediaNotificationUserAction: ((isPlaying: Boolean) -> Unit)? = null

    fun dispatchBackgroundMediaCommand(command: String, seekPosMs: Long = -1L): Boolean {
        val pool = activeWebViewPool ?: return false
        mainHandler.post {
            if (command == com.example.browser.BackgroundMediaService.CMD_PLAY) {
                onMediaNotificationUserAction?.invoke(true)
            } else if (command == com.example.browser.BackgroundMediaService.CMD_PAUSE) {
                onMediaNotificationUserAction?.invoke(false)
            }
            pool.controlBackgroundMedia(
                command = command,
                preferredTabId = activeMediaTabId,
                seekPosMs = seekPosMs
            )
        }
        return true
    }

    fun notifyBackgroundPlayStoppedFromNotification(): Boolean {
        val pool = activeWebViewPool
        val callback = onBackgroundPlayStoppedByUser
        if (pool == null && callback == null) return false
        mainHandler.post {
            callback?.invoke()
            pool?.stopBackgroundPlayAndPauseMedia()
        }
        return true
    }

    fun persistAudioEffectConfigAsync(config: com.example.audio.AudioEffectConfig) {
        audioEffectManager.applyConfig(config)
        appScope.launch {
            preferencesRepository.updateAudioEffectConfig { config }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        val keepRecentCount = trimKeepCountForLevel(level) ?: return
        mainHandler.post {
            activeWebViewPool?.trimInactiveTabs(
                keepTabId = activeMediaTabId,
                keepRecentCount = keepRecentCount
            )
        }
    }

    companion object {
        @Suppress("DEPRECATION")
        internal fun trimKeepCountForLevel(level: Int): Int? {
            return when {
                level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> 1
                level >= android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE -> 2
                level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> 4
                level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> 1
                else -> null
            }
        }
    }
}
