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
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors
import kotlin.math.sqrt

/**
 * Applies real-time 8/16/20-band Equalization, Bass Boost, 3D Surround Virtualizer,
 * and Loudness Enhancement onto Android's global output mix (session 0), explicitly
 * attached in-app audio tracks, and third-party player sessions.
 *
 * Uses a dedicated single-thread DSP executor, signature deduplication, phase-linear
 * DynamicsProcessing with an anti-clipping Limiter, and WebAudio double-DSP avoidance
 * so playback remains crisp, artifact-free, and stutter-free.
 */
class SystemAudioEffectManager(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val dspExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "aa_audio_dsp").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY + 1
        }
    }
    private val lock = Any()

    private val sessionBundles = LinkedHashMap<Int, SessionEffectBundle>()
    private val externalBroadcastSessions = LinkedHashSet<Int>()
    private val explicitAppSessions = LinkedHashSet<Int>()
    private val discoveredPlaybackSessions = LinkedHashSet<Int>()
    private val webAudioActiveTabs = LinkedHashSet<String>()

    private var currentConfig: AudioEffectConfig = AudioEffectConfig()
    private var playbackCallback: AudioManager.AudioPlaybackCallback? = null
    private var sessionBroadcastReceiver: BroadcastReceiver? = null
    private var playbackSyncScheduled = false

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
        }
        enqueueSync()
    }

    fun attachAudioSession(sessionId: Int, isExplicitAppTrack: Boolean = false) {
        if (sessionId < 0) return
        synchronized(lock) {
            if (released) return
            if (sessionId > 0) {
                externalBroadcastSessions.add(sessionId)
                if (isExplicitAppTrack) {
                    explicitAppSessions.add(sessionId)
                }
            }
        }
        enqueueSync()
    }

    fun detachAudioSession(sessionId: Int) {
        if (sessionId <= 0) return
        synchronized(lock) {
            externalBroadcastSessions.remove(sessionId)
            explicitAppSessions.remove(sessionId)
            discoveredPlaybackSessions.remove(sessionId)
            sessionBundles.remove(sessionId)?.release()
        }
        enqueueSync()
    }

    fun setWebAudioDspActive(tabId: String, active: Boolean) {
        if (tabId.isBlank()) return
        val changed = synchronized(lock) {
            if (released) return
            if (active) webAudioActiveTabs.add(tabId) else webAudioActiveTabs.remove(tabId)
        }
        if (changed) {
            enqueueSync()
        }
    }

    fun refreshActivePlayback() {
        enqueueSync()
    }

    private fun enqueueSync() {
        if (released) return
        runCatching {
            dspExecutor.execute { syncAllSessionsNow() }
        }
    }

    private fun syncAllSessionsNow() {
        synchronized(lock) {
            if (released) return
            val config = currentConfig
            val webAudioActive = webAudioActiveTabs.isNotEmpty()
            val activeStreams = currentActiveStreamCount()

            if (!config.enabled) {
                sessionBundles.values.forEach { it.setBypassed() }
                _status.value = AudioDspStatus(
                    isAttached = false,
                    backendLabel = "Standby (Bypass)",
                    activeSessionsCount = activeStreams,
                    hardwareBandCount = config.bandCount.count,
                    lastError = null
                )
                return
            }

            val targets = LinkedHashSet<Int>().apply {
                add(0)
                addAll(externalBroadcastSessions)
                addAll(explicitAppSessions)
                addAll(discoveredPlaybackSessions)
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
                // Avoid double-processing WebView audio when WebView's 32-bit float Web Audio DSP is streaming;
                // explicit app tracks (e.g. AudioPreviewPlayer) continue using Android DSP directly.
                val suppressForWebAudio = webAudioActive && sessionId !in explicitAppSessions
                if (suppressForWebAudio) {
                    bundle.setBypassed()
                    return@forEach
                }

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

            if (webAudioActive && explicitAppSessions.isEmpty()) {
                _status.value = AudioDspStatus(
                    isAttached = true,
                    backendLabel = "WebView ${config.bandCount.count}-Band 3D DSP",
                    activeSessionsCount = activeStreams.coerceAtLeast(1),
                    hardwareBandCount = config.bandCount.count,
                    lastError = null
                )
                return
            }

            val activeCount = activeStreams.coerceAtLeast(externalBroadcastSessions.size)
            _status.value = AudioDspStatus(
                isAttached = anyAttached,
                backendLabel = if (anyAttached) activeBackend else "WebView / Hardware Fallback",
                activeSessionsCount = activeCount.coerceAtLeast(if (anyAttached) 1 else 0),
                hardwareBandCount = if (anyAttached && maxBands > 0) maxBands else config.bandCount.count,
                lastError = if (anyAttached) null else lastErr
            )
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
            explicitAppSessions.clear()
            discoveredPlaybackSessions.clear()
            webAudioActiveTabs.clear()
            sessionBundles.values.forEach { it.release() }
            sessionBundles.clear()
        }
        runCatching { dspExecutor.shutdownNow() }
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
                    AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> attachAudioSession(sessionId, isExplicitAppTrack = false)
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
                synchronized(lock) {
                    if (released) return
                    discoveredPlaybackSessions.clear()
                    configs?.forEach { cfg ->
                        extractSessionIdCompat(cfg)?.let { sid ->
                            if (sid > 0) discoveredPlaybackSessions.add(sid)
                        }
                    }

                    val keepIds = LinkedHashSet<Int>().apply {
                        add(0)
                        addAll(externalBroadcastSessions)
                        addAll(explicitAppSessions)
                        addAll(discoveredPlaybackSessions)
                    }
                    val staleIds = sessionBundles.keys.filter { it !in keepIds }
                    staleIds.forEach { id ->
                        sessionBundles.remove(id)?.release()
                    }

                    if (!playbackSyncScheduled) {
                        playbackSyncScheduled = true
                        mainHandler.postDelayed({
                            synchronized(lock) { playbackSyncScheduled = false }
                            enqueueSync()
                        }, 140L)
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

    private data class BundleStateKey(
        val bandCount: EqBandCount,
        val bands20Db: List<Float>,
        val bassBoost: Float,
        val virtualizer3D: Float,
        val loudnessGain: Float,
        val speakerMask: Int,
        val dspEngine: EqDspEngine,
        val headphonesConnected: Boolean
    )

    private class SessionEffectBundle(private val sessionId: Int) {
        private var dynamicsProcessing: DynamicsProcessing? = null
        private var dpBandCount: Int = -1
        private var fallbackEqualizer: Equalizer? = null
        private var bassBoost: BassBoost? = null
        private var virtualizer: Virtualizer? = null
        private var lastVirtMode: Int = Int.MIN_VALUE
        private var loudnessEnhancer: LoudnessEnhancer? = null

        private var isCurrentlyBypassed: Boolean = false
        private var lastAppliedKey: BundleStateKey? = null
        private var lastResult: ApplyResult? = null

        fun setBypassed() {
            if (isCurrentlyBypassed) return
            isCurrentlyBypassed = true
            lastAppliedKey = null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { dynamicsProcessing?.enabled = false }
            }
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
            val stateKey = BundleStateKey(
                bandCount = config.bandCount,
                bands20Db = config.bands20Db,
                bassBoost = config.bassBoost,
                virtualizer3D = config.virtualizer3D,
                loudnessGain = config.loudnessGain,
                speakerMask = config.speakerMask,
                dspEngine = config.dspEngine,
                headphonesConnected = headphonesConnected
            )
            val prevResult = lastResult
            if (!isCurrentlyBypassed && lastAppliedKey == stateKey && prevResult != null && prevResult.isAttached) {
                return prevResult
            }

            isCurrentlyBypassed = false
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

            var usingDynamicsProcessing = false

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
                    usingDynamicsProcessing = true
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

            // 3. Hardware BassBoost: when DynamicsProcessing is active, bass shelf is already folded
            // cleanly in phase-linear FFT so we avoid OEM libbundlewrapper low-mid mud.
            val bassOk = runCatching {
                val strength = if (usingDynamicsProcessing) 0 else profile.effectiveBassStrength
                val existing = bassBoost
                if (strength <= 0) {
                    existing?.enabled = false
                    false
                } else {
                    val bb = existing ?: BassBoost(EFFECT_PRIORITY, sessionId).also { bassBoost = it }
                    if (bb.strengthSupported) {
                        bb.setStrength(strength.toShort())
                    }
                    bb.enableSafely()
                }
            }.getOrDefault(false)

            // 4. Hardware 3D Virtualizer: binaural on headphones only; phone speakers stay 100% comb-free
            val virtOk = runCatching {
                val rawStrength = profile.effectiveVirtualizerStrength
                val strength = if (headphonesConnected) (rawStrength * 0.65f).toInt() else 0
                val existing = virtualizer
                if (strength <= 0) {
                    existing?.enabled = false
                    false
                } else {
                    val v = existing ?: Virtualizer(EFFECT_PRIORITY, sessionId).also { virtualizer = it }
                    val targetMode = Virtualizer.VIRTUALIZATION_MODE_BINAURAL
                    if (lastVirtMode != targetMode) {
                        runCatching {
                            if (v.canVirtualize(AudioFormat.CHANNEL_OUT_STEREO, targetMode)) {
                                v.forceVirtualizationMode(targetMode)
                            } else {
                                v.forceVirtualizationMode(Virtualizer.VIRTUALIZATION_MODE_AUTO)
                            }
                        }
                        lastVirtMode = targetMode
                    }
                    if (v.strengthSupported) {
                        v.setStrength(strength.toShort())
                    }
                    v.enableSafely()
                }
            }.getOrDefault(false)

            // 5. System Loudness Enhancer (gentle headroom-safe cap to avoid noise-floor pumping)
            val loudOk = runCatching {
                val rawGainMb = (profile.effectiveLoudnessMb * 0.58f).toInt().coerceIn(0, 400)
                val gainMb = if (rawGainMb < 60) 0 else rawGainMb
                val existing = loudnessEnhancer
                if (gainMb <= 0) {
                    existing?.enabled = false
                    false
                } else {
                    val le = existing ?: LoudnessEnhancer(sessionId).also { loudnessEnhancer = it }
                    le.setTargetGain(gainMb)
                    le.enableSafely()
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
            val result = ApplyResult(
                isAttached = anyAttached,
                backendLabel = backend,
                bandsCount = bandsCount,
                error = errMsg
            )
            lastAppliedKey = stateKey
            lastResult = result
            return result
        }

        private fun bassShelfDbFor(hz: Int, bassBoostPeakDb: Float): Float {
            if (bassBoostPeakDb <= 0.01f) return 0f
            val slope = when {
                hz <= 65 -> 1.0f
                hz <= 105 -> 0.70f
                hz <= 150 -> 0.35f
                else -> 0f
            }
            return bassBoostPeakDb * slope
        }

        private fun computeHeadroomTrimDb(leftGains: List<Float>, rightGains: List<Float>): Float {
            val maxL = leftGains.maxOrNull() ?: 0f
            val maxR = rightGains.maxOrNull() ?: 0f
            val peakDb = maxOf(maxL, maxR)
            return if (peakDb > 2.0f) {
                -((peakDb - 2.0f) * 0.45f).coerceIn(0f, 5.5f)
            } else {
                0f
            }
        }

        @RequiresApi(Build.VERSION_CODES.P)
        private fun applyDynamicsProcessing(mode: EqBandCount, profile: SpatialDspProfile): Boolean {
            // FAVOR_FREQUENCY_RESOLUTION uses phase-linear overlap-add FFT without IIR wavelet phase bubbling
            val variantsToTry = listOf(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                DynamicsProcessing.VARIANT_FAVOR_TIME_RESOLUTION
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
                    return true
                }
                runCatching {
                    candidate.enabled = false
                    candidate.release()
                }
            }
            return false
        }

        @RequiresApi(Build.VERSION_CODES.P)
        private fun createDynamicsProcessing(
            variant: Int,
            mode: EqBandCount,
            profile: SpatialDspProfile
        ): DynamicsProcessing {
            val targetBands = mode.count
            val freqs = mode.frequenciesHz
            val cutoffs = computeUpperCutoffsHz(freqs)
            val bassBoostPeakDb = (profile.effectiveBassStrength / 1000f) * 5.5f
            val leftBands = List(targetBands) { i ->
                val hz = freqs.getOrElse(i) { 1000 }
                clampEqDb(profile.leftChannelGainsDb.getOrElse(i) { 0f } + bassShelfDbFor(hz, bassBoostPeakDb))
            }
            val rightBands = List(targetBands) { i ->
                val hz = freqs.getOrElse(i) { 1000 }
                clampEqDb(profile.rightChannelGainsDb.getOrElse(i) { 0f } + bassShelfDbFor(hz, bassBoostPeakDb))
            }
            val trimDb = computeHeadroomTrimDb(leftBands, rightBands)
            val cfg = DynamicsProcessing.Config.Builder(
                variant,
                2,
                false,
                0,
                false,
                0,
                true,
                targetBands,
                true // Enable soft anti-clipping limiter so boosted EQ/Bass stays clean and noise-free
            ).apply {
                val leftEq = DynamicsProcessing.Eq(true, true, targetBands)
                val rightEq = DynamicsProcessing.Eq(true, true, targetBands)
                for (i in 0 until targetBands) {
                    val cf = cutoffs[i]
                    leftEq.setBand(i, DynamicsProcessing.EqBand(true, cf, leftBands[i]))
                    rightEq.setBand(i, DynamicsProcessing.EqBand(true, cf, rightBands[i]))
                }
                setInputGainByChannelIndex(0, profile.leftInputGainDb + trimDb)
                setInputGainByChannelIndex(1, profile.rightInputGainDb + trimDb)
                setPostEqByChannelIndex(0, leftEq)
                setPostEqByChannelIndex(1, rightEq)
                setLimiterAllChannelsTo(
                    DynamicsProcessing.Limiter(
                        true,
                        true,
                        0,
                        1.5f,
                        60.0f,
                        6.0f,
                        -1.0f,
                        0.0f
                    )
                )
            }.build()
            return DynamicsProcessing(EFFECT_PRIORITY, sessionId, cfg)
        }

        @RequiresApi(Build.VERSION_CODES.P)
        private fun updateAndEnableDynamicsProcessing(
            dp: DynamicsProcessing,
            mode: EqBandCount,
            profile: SpatialDspProfile
        ): Boolean {
            val targetBands = mode.count
            val freqs = mode.frequenciesHz
            val cutoffs = computeUpperCutoffsHz(freqs)
            val bassBoostPeakDb = (profile.effectiveBassStrength / 1000f) * 5.5f
            val leftBands = List(targetBands) { i ->
                val hz = freqs.getOrElse(i) { 1000 }
                clampEqDb(profile.leftChannelGainsDb.getOrElse(i) { 0f } + bassShelfDbFor(hz, bassBoostPeakDb))
            }
            val rightBands = List(targetBands) { i ->
                val hz = freqs.getOrElse(i) { 1000 }
                clampEqDb(profile.rightChannelGainsDb.getOrElse(i) { 0f } + bassShelfDbFor(hz, bassBoostPeakDb))
            }
            val trimDb = computeHeadroomTrimDb(leftBands, rightBands)
            dp.setInputGainbyChannel(0, profile.leftInputGainDb + trimDb)
            dp.setInputGainbyChannel(1, profile.rightInputGainDb + trimDb)
            for (i in 0 until targetBands) {
                val cf = cutoffs[i]
                dp.setPostEqBandByChannelIndex(
                    0,
                    i,
                    DynamicsProcessing.EqBand(true, cf, leftBands[i])
                )
                dp.setPostEqBandByChannelIndex(
                    1,
                    i,
                    DynamicsProcessing.EqBand(true, cf, rightBands[i])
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching {
                    dynamicsProcessing?.enabled = false
                    dynamicsProcessing?.release()
                }
            }
            dynamicsProcessing = null
            dpBandCount = -1
        }

        private fun releaseFallbackEqualizer() {
            runCatching {
                fallbackEqualizer?.enabled = false
                fallbackEqualizer?.release()
            }
            fallbackEqualizer = null
        }

        fun release() {
            lastAppliedKey = null
            lastResult = null
            lastVirtMode = Int.MIN_VALUE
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
