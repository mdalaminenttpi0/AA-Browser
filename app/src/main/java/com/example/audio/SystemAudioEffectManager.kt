package com.example.audio

import android.content.Context
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt

/**
 * Applies real-time 8/16/20-band Equalization, Bass Boost, 3D Surround Virtualizer,
 * Room Reverb, and Loudness Enhancement onto Android's global system output mix (session 0)
 * as well as any newly started playback sessions when exposed by the platform.
 *
 * Processes media across in-app WebView playback, system media players, YouTube, Spotify,
 * and TTS with automatic fallback from DynamicsProcessing (API 28+) to hardware Equalizer.
 */
class SystemAudioEffectManager(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    private val sessionBundles = LinkedHashMap<Int, SessionEffectBundle>()
    private var currentConfig: AudioEffectConfig = AudioEffectConfig()
    private var playbackCallback: AudioManager.AudioPlaybackCallback? = null

    private val _status = MutableStateFlow(AudioDspStatus())
    val status: StateFlow<AudioDspStatus> = _status.asStateFlow()

    init {
        registerPlaybackWatcherIfSupported()
    }

    fun applyConfig(config: AudioEffectConfig) {
        synchronized(lock) {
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

            // Always ensure global system output mix (session 0) is attached first.
            val targets = LinkedHashSet<Int>().apply {
                add(0)
                addAll(sessionBundles.keys)
            }

            val profile = AudioDspMath.computeSpatialDspProfile(config)
            var activeBackend = "Compat DSP"
            var maxBands = 5
            var anyAttached = false
            var lastErr: String? = null

            targets.forEach { sessionId ->
                val bundle = sessionBundles.getOrPut(sessionId) { SessionEffectBundle(sessionId) }
                val res = bundle.apply(config, profile)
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

            _status.value = AudioDspStatus(
                isAttached = anyAttached,
                backendLabel = if (anyAttached) activeBackend else "Device Audio Bypass",
                activeSessionsCount = currentActiveStreamCount().coerceAtLeast(if (anyAttached) 1 else 0),
                hardwareBandCount = if (anyAttached) maxBands else config.bandCount.count,
                lastError = if (anyAttached) null else lastErr
            )
        }
    }

    fun attachAudioSession(sessionId: Int) {
        if (sessionId < 0) return
        synchronized(lock) {
            if (!sessionBundles.containsKey(sessionId)) {
                sessionBundles[sessionId] = SessionEffectBundle(sessionId)
            }
            if (currentConfig.enabled) {
                val profile = AudioDspMath.computeSpatialDspProfile(currentConfig)
                sessionBundles[sessionId]?.apply(currentConfig, profile)
            }
        }
    }

    fun refreshActivePlayback() {
        synchronized(lock) {
            if (currentConfig.enabled) {
                applyConfig(currentConfig)
            } else {
                _status.value = _status.value.copy(activeSessionsCount = currentActiveStreamCount())
            }
        }
    }

    fun release() {
        synchronized(lock) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                playbackCallback?.let { cb ->
                    runCatching { audioManager?.unregisterAudioPlaybackCallback(cb) }
                }
            }
            playbackCallback = null
            sessionBundles.values.forEach { it.release() }
            sessionBundles.clear()
        }
    }

    private fun currentActiveStreamCount(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return 0
        return runCatching { audioManager?.activePlaybackConfigurations?.size ?: 0 }.getOrDefault(0)
    }

    private fun registerPlaybackWatcherIfSupported() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val am = audioManager ?: return
        val cb = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
                val count = configs?.size ?: 0
                synchronized(lock) {
                    val discoveredIds = LinkedHashSet<Int>()
                    discoveredIds.add(0)
                    configs?.forEach { cfg ->
                        extractSessionIdCompat(cfg)?.let { sid ->
                            if (sid > 0) discoveredIds.add(sid)
                        }
                    }

                    // Release old non-zero sessions no longer playing
                    val staleIds = sessionBundles.keys.filter { it != 0 && it !in discoveredIds }
                    staleIds.forEach { id ->
                        sessionBundles.remove(id)?.release()
                    }

                    if (currentConfig.enabled) {
                        val profile = AudioDspMath.computeSpatialDspProfile(currentConfig)
                        discoveredIds.forEach { sid ->
                            val bundle = sessionBundles.getOrPut(sid) { SessionEffectBundle(sid) }
                            bundle.apply(currentConfig, profile)
                        }
                        val globalRes = sessionBundles[0]
                        val attached = globalRes?.hasEq == true
                        _status.value = _status.value.copy(
                            isAttached = attached || sessionBundles.values.any { it.hasEq },
                            activeSessionsCount = count.coerceAtLeast(if (attached) 1 else 0)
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
        private var fallbackEqualizer: Equalizer? = null
        private var bassBoost: BassBoost? = null
        private var virtualizer: Virtualizer? = null
        private var presetReverb: PresetReverb? = null
        private var loudnessEnhancer: LoudnessEnhancer? = null

        val hasEq: Boolean
            get() = dynamicsProcessing != null || fallbackEqualizer != null

        fun setBypassed() {
            runCatching { dynamicsProcessing?.enabled = false }
            runCatching { fallbackEqualizer?.enabled = false }
            runCatching { bassBoost?.enabled = false }
            runCatching { virtualizer?.enabled = false }
            runCatching { presetReverb?.enabled = false }
            runCatching { loudnessEnhancer?.enabled = false }
        }

        fun apply(config: AudioEffectConfig, profile: SpatialDspProfile): ApplyResult {
            var eqAttached = false
            var backend = "Standby"
            var bandsCount = config.bandCount.count
            var errMsg: String? = null

            // 1. Primary multi-band EQ (true 8 / 16 / 20 band per-channel EQ on Android 9+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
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
                }
            }

            // 2. Fallback to Android hardware Equalizer (resamples 8/16/20 curve smoothly onto HW bands)
            if (!eqAttached) {
                val eqSuccess = runCatching {
                    applyFallbackEqualizer(config.bandCount, profile)
                }.onFailure { err ->
                    if (errMsg == null) errMsg = err.localizedMessage
                    releaseFallbackEqualizer()
                }.getOrNull()

                if (eqSuccess != null && eqSuccess > 0) {
                    eqAttached = true
                    bandsCount = eqSuccess
                    backend = "System ${config.bandCount.count}-Band DSP (${eqSuccess}ch HW)"
                }
            }

            // 3. Companion spatial & bass DSP (BassBoost, 3D Virtualizer, Room Reverb, Loudness)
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
                    bb.enabled = strength > 0
                    strength > 0
                }
            }.getOrDefault(false)

            val virtOk = runCatching {
                val strength = profile.effectiveVirtualizerStrength
                val existing = virtualizer
                if (strength <= 0 && existing == null) {
                    false
                } else {
                    val v = existing ?: Virtualizer(EFFECT_PRIORITY, sessionId).also { virtualizer = it }
                    if (v.strengthSupported && strength > 0) {
                        v.setStrength(strength.toShort())
                    }
                    v.enabled = strength > 0
                    strength > 0
                }
            }.getOrDefault(false)

            runCatching {
                if (config.reverbRoom == ReverbRoom.NONE || config.activeSpeakerCount() == 0) {
                    presetReverb?.let { rev ->
                        runCatching {
                            rev.enabled = false
                            rev.release()
                        }
                        presetReverb = null
                    }
                } else {
                    val rev = presetReverb ?: PresetReverb(EFFECT_PRIORITY, sessionId).also { presetReverb = it }
                    rev.preset = profile.effectiveReverbPreset
                    rev.enabled = true
                }
            }

            runCatching {
                val gainMb = profile.effectiveLoudnessMb
                val existing = loudnessEnhancer
                if (gainMb <= 0 && existing == null) {
                    // Lazy skip when loudness boost is 0
                } else {
                    val le = existing ?: LoudnessEnhancer(sessionId).also { loudnessEnhancer = it }
                    if (gainMb > 0) {
                        le.setTargetGain(gainMb)
                    }
                    le.enabled = gainMb > 0
                }
            }

            val anyAttached = eqAttached || bassOk || virtOk
            return ApplyResult(
                isAttached = anyAttached,
                backendLabel = backend,
                bandsCount = bandsCount,
                error = errMsg
            )
        }

        private fun applyDynamicsProcessing(mode: EqBandCount, profile: SpatialDspProfile): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
            val targetBands = mode.count
            val cutoffs = computeUpperCutoffsHz(mode.frequenciesHz)

            var dp = dynamicsProcessing
            if (dp == null || dpBandCount != targetBands) {
                releaseDynamicsProcessing()
                val dpConfig = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
                    false,
                    0,
                    false,
                    0,
                    true,
                    targetBands,
                    true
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
                    setPostEqByChannelIndex(0, leftEq)
                    setPostEqByChannelIndex(1, rightEq)
                    setLimiterAllChannelsTo(
                        DynamicsProcessing.Limiter(
                            true,
                            true,
                            0,
                            2.0f,
                            60.0f,
                            6.0f,
                            -0.8f,
                            0.0f
                        )
                    )
                }.build()

                dp = DynamicsProcessing(EFFECT_PRIORITY, sessionId, dpConfig)
                dynamicsProcessing = dp
                dpBandCount = targetBands
            } else {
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
            }
            dp.enabled = true
            return true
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
            eq.enabled = true
            return hwBands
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
                presetReverb?.enabled = false
                presetReverb?.release()
            }
            presetReverb = null
            runCatching {
                loudnessEnhancer?.enabled = false
                loudnessEnhancer?.release()
            }
            loudnessEnhancer = null
        }
    }

    companion object {
        private const val EFFECT_PRIORITY = 10
    }
}
