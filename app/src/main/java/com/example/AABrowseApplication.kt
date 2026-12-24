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
        sanitizeCorruptWebViewSeeds()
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

    private fun sanitizeCorruptWebViewSeeds() {
        runCatching {
            val dataDirPath = applicationInfo?.dataDir ?: filesDir?.parentFile?.absolutePath ?: return
            val dataDir = java.io.File(dataDirPath)
            val candidates = linkedSetOf<java.io.File>()
            candidates += java.io.File(dataDir, "app_webview")
            dataDir.listFiles()?.forEach { child ->
                if (child.isDirectory && child.name.startsWith("app_webview")) {
                    candidates += child
                }
            }
            candidates.forEach { webViewDir ->
                sanitizeCorruptVariationsSeeds(webViewDir)
            }
        }
    }

    companion object {
        private const val MAX_VARIATIONS_SEED_BYTES = 2 * 1024 * 1024L

        internal fun sanitizeCorruptVariationsSeeds(webViewDir: java.io.File) {
            if (!webViewDir.isDirectory) return
            val seedFile = java.io.File(webViewDir, "variations_seed")
            val newSeedFile = java.io.File(webViewDir, "variations_seed_new")
            val stampFile = java.io.File(webViewDir, "variations_seed_stamp")

            var removedPrimarySeed = false
            if (seedFile.isFile && !isSeedFileValid(seedFile)) {
                runCatching { seedFile.delete() }
                removedPrimarySeed = true
            }
            if (newSeedFile.isFile && !isSeedFileValid(newSeedFile)) {
                runCatching { newSeedFile.delete() }
            }
            if (stampFile.isFile && (removedPrimarySeed || !seedFile.isFile || stampFile.length() == 0L)) {
                runCatching { stampFile.delete() }
            }
        }

        private fun isSeedFileValid(file: java.io.File): Boolean {
            val len = runCatching { file.length() }.getOrDefault(0L)
            if (len <= 0L || len > MAX_VARIATIONS_SEED_BYTES) return false
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: return false
            return hasValidVariationsSeedSignature(bytes)
        }

        /**
         * Minimal protobuf wire-format validation for Chromium AwVariationsSeed:
         * field 1 (`signature`, wire type 2) must be present and non-empty, and all
         * top-level field framing must be well-formed.
         */
        internal fun hasValidVariationsSeedSignature(bytes: ByteArray): Boolean {
            if (bytes.isEmpty()) return false
            var pos = 0
            var hasNonEmptySignature = false

            fun readVarint(): Long? {
                var result = 0L
                var shift = 0
                while (pos < bytes.size && shift < 64) {
                    val b = bytes[pos++].toInt() and 0xFF
                    result = result or ((b and 0x7F).toLong() shl shift)
                    if ((b and 0x80) == 0) return result
                    shift += 7
                }
                return null
            }

            while (pos < bytes.size) {
                val tag = readVarint() ?: return false
                val fieldNumber = (tag ushr 3).toInt()
                val wireType = (tag and 0x07L).toInt()
                if (fieldNumber <= 0) return false
                when (wireType) {
                    0 -> {
                        if (readVarint() == null) return false
                    }
                    1 -> {
                        if (pos + 8 > bytes.size) return false
                        pos += 8
                    }
                    2 -> {
                        val lengthLong = readVarint() ?: return false
                        if (lengthLong < 0L || lengthLong > (bytes.size - pos).toLong()) return false
                        val length = lengthLong.toInt()
                        if (fieldNumber == 1 && length > 0) {
                            hasNonEmptySignature = true
                        }
                        pos += length
                    }
                    5 -> {
                        if (pos + 4 > bytes.size) return false
                        pos += 4
                    }
                    else -> return false
                }
            }
            return hasNonEmptySignature
        }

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
