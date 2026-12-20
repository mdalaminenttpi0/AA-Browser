package com.example.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt

/**
 * Applies real-time 8/16/20-band Equalization, Bass Boost, 3D Surround Virtualizer,
 * and Loudness Enhancement onto Android's global output mix (session 0), explicitly
 * attached in-app audio tracks, and any third-party player sessions exposed via
 * ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION broadcasts or AudioPlaybackCallback.
 */
class SystemAudioEffectManager(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    private val sessionBundles = LinkedHashMap<Int, SessionEffectBundle>()
    private val externalBroadcastSessions = LinkedHashSet<Int>()
    private var currentConfig: AudioEffectConfig = AudioEffectConfig()
    private var playbackCallback: AudioManager.AudioPlaybackCallback? = null
    private var sessionBroadcastReceiver: BroadcastReceiver? = null
    @Volatile
    private var released = false

    private val _status = MutableStateFlow(AudioDspStatus())
    val status: StateFlow<AudioDspStatus> = _status.asStateFlow()

    init {
        registerPlaybackWatcherIfSupported()
        registerAudioSessionControlReceiver()
    }

    fun applyConfig(config: AudioEffectConfig) {
        synchronized(lock) {
            if (released) return
            currentConfig = config
            if (!config.enabled) {
                sessionBundles.values.forEach { it.setBypassed() }
                _status.value = AudioDspStatus(
                    isAttached = false,
                    backendLabel = "Standby (Bypass)",
                    activeSessionsCount = currentActiveStreamCount(),
                    hardwareBandCount = config.bandCount.count,
                    lastError = null
                )
                return
            }

            val targets = LinkedHashSet<Int>().apply {
                add(0)
                addAll(externalBroadcastSessions)
                addAll(sessionBundles.keys)
            }

            val profile = AudioDspMath.computeSpatialDspProfile(config)
            val headphonesConnected = isHeadphonesOrBluetoothConnected()
            var activeBackend = "Hardware DSP"
            var maxBands = 0
            var anyAttached = false
            var lastErr: String? = null

            targets.forEach { sessionId ->
                val bundle = sessionBundles.getOrPut(sessionId) { SessionEffectBundle(sessionId) }
                val res = bundle.apply(config, profile, headphonesConnected)
                if (res.isAttached) {
                    anyAttached = true
                    if (res.bandsCount >= maxBands) {
                        maxBands = res.bandsCount
                        activeBackend = res.backendLabel
                    }
                } else if (lastErr == null && res.error != null) {
                    lastErr = res.error
                }
            }

            val activeCount = currentActiveStreamCount().coerceAtLeast(externalBroadcastSessions.size)
            _status.value = AudioDspStatus(
                isAttached = anyAttached,
                backendLabel = if (anyAttached) activeBackend else "WebView / Hardware Fallback",
                activeSessionsCount = activeCount.coerceAtLeast(if (anyAttached) 1 else 0),
                hardwareBandCount = if (anyAttached && maxBands > 0) maxBands else config.bandCount.count,
                lastError = if (anyAttached) null else lastErr
            )
        }
    }

    fun attachAudioSession(sessionId: Int) {
        if (sessionId < 0) return
        synchronized(lock) {
            if (released) return
            if (sessionId > 0) {
                externalBroadcastSessions.add(sessionId)
            }
            val bundle = sessionBundles.getOrPut(sessionId) { SessionEffectBundle(sessionId) }
            if (currentConfig.enabled) {
                val profile = AudioDspMath.computeSpatialDspProfile(currentConfig)
                val res = bundle.apply(currentConfig, profile, isHeadphonesOrBluetoothConnected())
                if (res.isAttached) {
                    _status.value = _status.value.copy(
                        isAttached = true,
                        backendLabel = res.backendLabel,
                        hardwareBandCount = res.bandsCount.coerceAtLeast(1),
                        activeSessionsCount = (_status.value.activeSessionsCount).coerceAtLeast(1),
                        lastError = null
                    )
                }
            }
        }
    }

    fun detachAudioSession(sessionId: Int) {
        if (sessionId <= 0) return
        synchronized(lock) {
            externalBroadcastSessions.remove(sessionId)
            sessionBundles.remove(sessionId)?.release()
        }
    }

    fun refreshActivePlayback() {
        synchronized(lock) {
            if (released) return
            if (currentConfig.enabled) {
                applyConfig(currentConfig)
            } else {
                _status.value = _status.value.copy(activeSessionsCount = currentActiveStreamCount())
            }
        }
    }

    fun release() {
        synchronized(lock) {
            released = true
            sessionBroadcastReceiver?.let { receiver ->
                runCatching { appContext.unregisterReceiver(receiver) }
            }
            sessionBroadcastReceiver = null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                playbackCallback?.let { cb ->
                    runCatching { audioManager?.unregisterAudioPlaybackCallback(cb) }
                }
            }
            playbackCallback = null
            externalBroadcastSessions.clear()
            sessionBundles.values.forEach { it.release() }
            sessionBundles.clear()
        }
    }

    private fun currentActiveStreamCount(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return 0
        return runCatching { audioManager?.activePlaybackConfigurations?.size ?: 0 }.getOrDefault(0)
    }

    private fun isHeadphonesOrBluetoothConnected(): Boolean {
        val am = audioManager ?: return false
        return runCatching {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { dev ->
                when (dev.type) {
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_USB_HEADSET,
                    AudioDeviceInfo.TYPE_USB_DEVICE,
                    AudioDeviceInfo.TYPE_HEARING_AID -> true
                    else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        (dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
                }
            }
        }.getOrDefault(false)
    }

    private fun registerAudioSessionControlReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                val sessionId = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioEffect.ERROR)
                if (sessionId <= 0) return
                when (action) {
                    AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> attachAudioSession(sessionId)
                    AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> detachAudioSession(sessionId)
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        sessionBroadcastReceiver = receiver
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                receiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        }
    }

    private fun registerPlaybackWatcherIfSupported() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val am = audioManager ?: return
        val cb = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
                val count = configs?.size ?: 0
                synchronized(lock) {
                    if (released) return
                    val discoveredIds = LinkedHashSet<Int>().apply {
                        add(0)
                        addAll(externalBroadcastSessions)
                        configs?.forEach { cfg ->
                            extractSessionIdCompat(cfg)?.let { sid ->
                                if (sid > 0) add(sid)
                            }
                        }
                    }

                    val staleIds = sessionBundles.keys.filter {
                        it != 0 && it !in discoveredIds && it !in externalBroadcastSessions
                    }
                    staleIds.forEach { id ->
                        sessionBundles.remove(id)?.release()
                    }

                    if (currentConfig.enabled) {
                        val profile = AudioDspMath.computeSpatialDspProfile(currentConfig)
                        val headphones = isHeadphonesOrBluetoothConnected()
                        var anyAttached = false
                        var latestBackend = _status.value.backendLabel
                        discoveredIds.forEach { sid ->
                            val bundle = sessionBundles.getOrPut(sid) { SessionEffectBundle(sid) }
                            val res = bundle.apply(currentConfig, profile, headphones)
                            if (res.isAttached) {
                                anyAttached = true
                                latestBackend = res.backendLabel
                            }
                        }
                        _status.value = _status.value.copy(
                            isAttached = anyAttached,
                            backendLabel = if (anyAttached) latestBackend else _status.value.backendLabel,
                            activeSessionsCount = count.coerceAtLeast(if (anyAttached) 1 else 0)
                        )
                    } else {
                        _status.value = _status.value.copy(activeSessionsCount = count)
                    }
                }
            }
        }
        playbackCallback = cb
        runCatching { am.registerAudioPlaybackCallback(cb, mainHandler) }
    }

    private fun extractSessionIdCompat(cfg: AudioPlaybackConfiguration): Int? {
        return runCatching {
            val method = cfg.javaClass.getMethod("getClientAudioSessionId")
            (method.invoke(cfg) as? Int)?.takeIf { it > 0 }
        }.getOrNull()
    }

    private data class ApplyResult(
        val isAttached: Boolean,
        val backendLabel: String,
        val bandsCount: Int,
        val error: String? = null
    )

    private class SessionEffectBundle(private val sessionId: Int) {
        private var dynamicsProcessing: DynamicsProcessing? = null
        private var dpBandCount: Int = -1
        private var dpVariant: Int = -1
        private var fallbackEqualizer: Equalizer? = null
        private var bassBoost: BassBoost? = null
        private var virtualizer: Virtualizer? = null
        private var loudnessEnhancer: LoudnessEnhancer? = null

        fun setBypassed() {
            runCatching { dynamicsProcessing?.enabled = false }
            runCatching { fallbackEqualizer?.enabled = false }
            runCatching { bassBoost?.enabled = false }
            runCatching { virtualizer?.enabled = false }
            runCatching { loudnessEnhancer?.enabled = false }
        }

        fun apply(
            config: AudioEffectConfig,
            profile: SpatialDspProfile,
            headphonesConnected: Boolean
        ): ApplyResult {
            var eqAttached = false
            var backend = "Standby"
            var bandsCount = config.bandCount.count
            var errMsg: String? = null

            val tryDynamics = config.dspEngine != EqDspEngine.CLASSIC_HW &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                isDynamicsProcessingAvailable()

            if (!tryDynamics) {
                releaseDynamicsProcessing()
            }

            // 1. Multi-band per-channel DynamicsProcessing (Android 9+)
            if (tryDynamics) {
                val dpSuccess = runCatching {
                    applyDynamicsProcessing(config.bandCount, profile)
                }.onFailure { err ->
                    errMsg = err.localizedMessage
                    releaseDynamicsProcessing()
                }.getOrDefault(false)

                if (dpSuccess) {
                    eqAttached = true
                    bandsCount = config.bandCount.count
                    backend = "Studio ${bandsCount}-Band 3D DSP"
                    releaseFallbackEqualizer()
                } else {
                    releaseDynamicsProcessing()
                }
            }

            // 2. Classic Hardware Equalizer fallback (or explicit CLASSIC_HW engine choice)
            if (!eqAttached) {
                val eqSuccess = runCatching {
                    applyFallbackEqualizer(config.bandCount, profile)
                }.onFailure { err ->
                    if (errMsg == null) errMsg = err.localizedMessage
                    releaseFallbackEqualizer()
                }.getOrDefault(0)

                if (eqSuccess > 0) {
                    eqAttached = true
                    bandsCount = eqSuccess
                    backend = "HW ${config.bandCount.count}->${eqSuccess}-Band EQ"
                } else {
                    releaseFallbackEqualizer()
                }
            }

            // 3. Hardware BassBoost
            val bassOk = runCatching {
                val strength = profile.effectiveBassStrength
                val existing = bassBoost
                if (strength <= 0 && existing == null) {
                    false
                } else {
                    val bb = existing ?: BassBoost(EFFECT_PRIORITY, sessionId).also { bassBoost = it }
                    if (bb.strengthSupported && strength > 0) {
                        bb.setStrength(strength.toShort())
                    }
                    if (strength > 0) bb.enableSafely() else {
                        bb.enabled = false
                        false
                    }
                }
            }.getOrDefault(false)

            // 4. Hardware 3D Virtualizer with explicit Binaural / Transaural routing hint
            val virtOk = runCatching {
                val strength = profile.effectiveVirtualizerStrength
                val existing = virtualizer
                if (strength <= 0 && existing == null) {
                    false
                } else {
                    val v = existing ?: Virtualizer(EFFECT_PRIORITY, sessionId).also { virtualizer = it }
                    val targetMode = if (headphonesConnected) {
                        Virtualizer.VIRTUALIZATION_MODE_BINAURAL
                    } else {
                        Virtualizer.VIRTUALIZATION_MODE_TRANSAURAL
                    }
                    runCatching {
                        if (v.canVirtualize(AudioFormat.CHANNEL_OUT_STEREO, targetMode)) {
                            v.forceVirtualizationMode(targetMode)
                        } else {
                            v.forceVirtualizationMode(Virtualizer.VIRTUALIZATION_MODE_AUTO)
                        }
                    }
                    if (v.strengthSupported && strength > 0) {
                        v.setStrength(strength.toShort())
                    }
                    if (strength > 0) v.enableSafely() else {
                        v.enabled = false
                        false
                    }
                }
            }.getOrDefault(false)

            // 5. System Loudness Enhancer
            val loudOk = runCatching {
                val gainMb = profile.effectiveLoudnessMb
                val existing = loudnessEnhancer
                if (gainMb <= 0 && existing == null) {
                    false
                } else {
                    val le = existing ?: LoudnessEnhancer(sessionId).also { loudnessEnhancer = it }
                    if (gainMb > 0) {
                        le.setTargetGain(gainMb)
                        le.enableSafely()
                    } else {
                        le.enabled = false
                        false
                    }
                }
            }.getOrDefault(false)

            val anyAttached = eqAttached || bassOk || virtOk || loudOk
            if (!eqAttached && anyAttached) {
                backend = buildString {
                    if (bassOk) append("Bass")
                    if (virtOk) {
                        if (isNotEmpty()) append(" + ")
                        append("3D")
                    }
                    if (loudOk) {
                        if (isNotEmpty()) append(" + ")
                        append("Loudness")
                    }
                }.ifBlank { "Hardware DSP" }
            }
            return ApplyResult(
                isAttached = anyAttached,
                backendLabel = backend,
                bandsCount = bandsCount,
                error = errMsg
            )
        }

        private fun applyDynamicsProcessing(mode: EqBandCount, profile: SpatialDspProfile): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
            val variantsToTry = listOf(
                DynamicsProcessing.VARIANT_FAVOR_TIME_RESOLUTION,
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION
            )
            val existing = dynamicsProcessing
            if (existing != null && dpBandCount == mode.count) {
                if (updateAndEnableDynamicsProcessing(existing, mode, profile)) {
                    return true
                }
                releaseDynamicsProcessing()
            }

            for (variant in variantsToTry) {
                val candidate = runCatching {
                    createDynamicsProcessing(variant, mode, profile)
                }.getOrNull() ?: continue
                if (candidate.enableSafely()) {
                    dynamicsProcessing = candidate
                    dpBandCount = mode.count
                    dpVariant = variant
                    return true
                }
                runCatching {
                    candidate.enabled = false
                    candidate.release()
                }
            }
            return false
        }

        private fun createDynamicsProcessing(
            variant: Int,
            mode: EqBandCount,
            profile: SpatialDspProfile
        ): DynamicsProcessing {
            val targetBands = mode.count
            val cutoffs = computeUpperCutoffsHz(mode.frequenciesHz)
            val cfg = DynamicsProcessing.Config.Builder(
                variant,
                2,
                false,
                0,
                false,
                0,
                true,
                targetBands,
                false // Keep limiter disabled so EQ & Bass boosts hit at full audible headroom
            ).apply {
                val leftEq = DynamicsProcessing.Eq(true, true, targetBands)
                val rightEq = DynamicsProcessing.Eq(true, true, targetBands)
                for (i in 0 until targetBands) {
                    val cf = cutoffs[i]
                    leftEq.setBand(
                        i,
                        DynamicsProcessing.EqBand(true, cf, profile.leftChannelGainsDb.getOrElse(i) { 0f })
                    )
                    rightEq.setBand(
                        i,
                        DynamicsProcessing.EqBand(true, cf, profile.rightChannelGainsDb.getOrElse(i) { 0f })
                    )
                }
                setInputGainByChannelIndex(0, profile.leftInputGainDb)
                setInputGainByChannelIndex(1, profile.rightInputGainDb)
                setPostEqByChannelIndex(0, leftEq)
                setPostEqByChannelIndex(1, rightEq)
            }.build()
            return DynamicsProcessing(EFFECT_PRIORITY, sessionId, cfg)
        }

        private fun updateAndEnableDynamicsProcessing(
            dp: DynamicsProcessing,
            mode: EqBandCount,
            profile: SpatialDspProfile
        ): Boolean {
            val targetBands = mode.count
            val cutoffs = computeUpperCutoffsHz(mode.frequenciesHz)
            dp.setInputGainbyChannel(0, profile.leftInputGainDb)
            dp.setInputGainbyChannel(1, profile.rightInputGainDb)
            for (i in 0 until targetBands) {
                val cf = cutoffs[i]
                dp.setPostEqBandByChannelIndex(
                    0,
                    i,
                    DynamicsProcessing.EqBand(true, cf, profile.leftChannelGainsDb.getOrElse(i) { 0f })
                )
                dp.setPostEqBandByChannelIndex(
                    1,
                    i,
                    DynamicsProcessing.EqBand(true, cf, profile.rightChannelGainsDb.getOrElse(i) { 0f })
                )
            }
            return dp.enableSafely()
        }

        private fun applyFallbackEqualizer(mode: EqBandCount, profile: SpatialDspProfile): Int {
            val eq = fallbackEqualizer ?: Equalizer(EFFECT_PRIORITY, sessionId).also { fallbackEqualizer = it }
            val hwBands = eq.numberOfBands.toInt()
            if (hwBands <= 0) return 0

            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            val hwCenterFreqsHz = List(hwBands) { bandIdx ->
                (eq.getCenterFreq(bandIdx.toShort()) / 1000).coerceAtLeast(20)
            }
            val averagedDb = profile.leftChannelGainsDb.indices.map { i ->
                (profile.leftChannelGainsDb[i] + profile.rightChannelGainsDb.getOrElse(i) { 0f }) * 0.5f
            }
            val resampledDb = AudioDspMath.resampleCurveForFrequencies(
                sourceFreqsHz = mode.frequenciesHz,
                sourceGainsDb = averagedDb,
                targetFreqsHz = hwCenterFreqsHz
            )
            for (i in 0 until hwBands) {
                val targetMb = (resampledDb[i] * 100f).toInt().coerceIn(minMb, maxMb)
                eq.setBandLevel(i.toShort(), targetMb.toShort())
            }
            return if (eq.enableSafely()) hwBands else 0
        }

        private fun AudioEffect.enableSafely(): Boolean {
            val result = runCatching { setEnabled(true) }.getOrDefault(AudioEffect.ERROR)
            if (result != AudioEffect.SUCCESS) return false
            val isOn = runCatching { enabled }.getOrDefault(false)
            val control = runCatching { hasControl() }.getOrDefault(true)
            return isOn && control
        }

        private fun isDynamicsProcessingAvailable(): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
            return runCatching {
                val descriptors = AudioEffect.queryEffects() ?: return@runCatching true
                descriptors.any { desc ->
                    desc.type == AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING
                }
            }.getOrDefault(true)
        }

        private fun computeUpperCutoffsHz(centersHz: List<Int>): FloatArray {
            if (centersHz.isEmpty()) return floatArrayOf(20000f)
            return FloatArray(centersHz.size) { i ->
                if (i == centersHz.lastIndex) {
                    20000f
                } else {
                    val a = centersHz[i].toDouble().coerceAtLeast(20.0)
                    val b = centersHz[i + 1].toDouble().coerceAtLeast(a + 1.0)
                    sqrt(a * b).toFloat()
                }
            }
        }

        private fun releaseDynamicsProcessing() {
            runCatching {
                dynamicsProcessing?.enabled = false
                dynamicsProcessing?.release()
            }
            dynamicsProcessing = null
            dpBandCount = -1
            dpVariant = -1
        }

        private fun releaseFallbackEqualizer() {
            runCatching {
                fallbackEqualizer?.enabled = false
                fallbackEqualizer?.release()
            }
            fallbackEqualizer = null
        }

        fun release() {
            releaseDynamicsProcessing()
            releaseFallbackEqualizer()
            runCatching {
                bassBoost?.enabled = false
                bassBoost?.release()
            }
            bassBoost = null
            runCatching {
                virtualizer?.enabled = false
                virtualizer?.release()
            }
            virtualizer = null
            runCatching {
                loudnessEnhancer?.enabled = false
                loudnessEnhancer?.release()
            }
            loudnessEnhancer = null
        }
    }

    companion object {
        private const val EFFECT_PRIORITY = 100_000
    }
}
