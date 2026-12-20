package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Generates a rich full-spectrum stereo musical loop (sub-bass + harmonic pad + panning 3D chimes)
 * on its own AudioTrack and explicitly binds its audioSessionId to [SystemAudioEffectManager]
 * so users can audition EQ bands, Bass Boost, and 8-Speaker 3D Sound live inside Equalizer Studio.
 */
class AudioPreviewPlayer(
    private val effectManager: SystemAudioEffectManager
) {
    private val lock = Any()
    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    @Volatile
    private var playingFlag = false
    private var workerThread: Thread? = null
    private var activeSessionId: Int = -1

    fun toggle() {
        if (_isPlaying.value) stop() else start()
    }

    fun start() {
        synchronized(lock) {
            if (playingFlag) return
            playingFlag = true
            _isPlaying.value = true
            workerThread = thread(start = true, isDaemon = true, name = "aa_eq_preview") {
                runPlaybackLoop()
            }
        }
    }

    fun stop() {
        val threadToJoin: Thread?
        synchronized(lock) {
            if (!playingFlag) return
            playingFlag = false
            _isPlaying.value = false
            threadToJoin = workerThread
            workerThread = null
        }
        runCatching { threadToJoin?.join(250L) }
    }

    private fun runPlaybackLoop() {
        val sampleRate = 44100
        val channelConfig = AudioFormat.CHANNEL_OUT_STEREO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBufBytes = AudioTrack.getMinBufferSize(sampleRate, channelConfig, encoding)
            .coerceAtLeast(sampleRate / 4 * 4)
        val bufferBytes = (minBufBytes * 2).coerceAtLeast(sampleRate / 4 * 4)
        val frameSamples = 2048
        val pcmBuffer = ShortArray(frameSamples * 2)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(encoding)
                        .setSampleRate(sampleRate)
                        .setChannelMask(channelConfig)
                        .build()
                )
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull()

        if (track == null || track.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { track?.release() }
            playingFlag = false
            _isPlaying.value = false
            return
        }

        val sessionId = track.audioSessionId
        activeSessionId = sessionId
        effectManager.attachAudioSession(sessionId, isExplicitAppTrack = true)

        var sampleCursor = 0L
        val invRate = 1.0 / sampleRate
        val twoPi = 2.0 * PI
        var kickPhase = 0.0
        var arpPhase = 0.0
        var prevBeatIdx = -1L
        var prevStepIdx = -1L

        try {
            track.play()
            while (playingFlag) {
                for (i in 0 until frameSamples) {
                    val t = sampleCursor * invRate
                    sampleCursor++

                    // Phase-continuous warm bass kick + sub drone
                    val beatIdx = (t * 2.0).toLong()
                    if (beatIdx != prevBeatIdx) {
                        kickPhase = 0.0
                        prevBeatIdx = beatIdx
                    }
                    val beatPos = t - beatIdx * 0.5
                    val kickEnv = exp(-beatPos * 9.0) * (beatPos / 0.006).coerceAtMost(1.0)
                    val kickFreq = 52.0 + 68.0 * exp(-beatPos * 26.0)
                    kickPhase += twoPi * kickFreq * invRate
                    if (kickPhase > twoPi) kickPhase -= twoPi
                    val subBass = sin(kickPhase) * kickEnv * 0.34 +
                        sin(twoPi * 55.0 * t) * 0.16

                    // Warm stereo pad (220Hz A3, 277.18Hz C#4, 329.63Hz E4, 440Hz A4)
                    val padL = sin(twoPi * 220.0 * t) * 0.12 +
                        sin(twoPi * 277.18 * t + 0.35) * 0.09 +
                        sin(twoPi * 440.0 * t) * 0.06
                    val padR = sin(twoPi * 220.0 * t + 0.25) * 0.12 +
                        sin(twoPi * 329.63 * t) * 0.09 +
                        sin(twoPi * 659.25 * t) * 0.05

                    // Smooth phase-continuous 3D stereo chime (A4, C#5, E5, A5)
                    val stepIdx = (t * 2.0).toLong()
                    if (stepIdx != prevStepIdx) {
                        arpPhase = 0.0
                        prevStepIdx = stepIdx
                    }
                    val noteIndex = (stepIdx % 4).toInt()
                    val arpFreq = when (noteIndex) {
                        0 -> 440.0
                        1 -> 554.37
                        2 -> 659.25
                        else -> 880.0
                    }
                    val stepPos = t - stepIdx * 0.5
                    val attack = (stepPos / 0.012).coerceIn(0.0, 1.0)
                    val release = ((0.5 - stepPos) / 0.025).coerceIn(0.0, 1.0)
                    val bellEnv = attack * release * exp(-stepPos * 5.2) * 0.14
                    arpPhase += twoPi * arpFreq * invRate
                    if (arpPhase > twoPi) arpPhase -= twoPi
                    val bellSample = (sin(arpPhase) + 0.28 * sin(arpPhase * 2.0)) * bellEnv

                    val panAngle = ((t % 4.0) / 4.0) * twoPi
                    val panL = 0.5 + 0.42 * cos(panAngle)
                    val panR = 0.5 - 0.42 * cos(panAngle)

                    val outL = (subBass * 0.85 + padL + bellSample * panL).coerceIn(-0.85, 0.85)
                    val outR = (subBass * 0.85 + padR + bellSample * panR).coerceIn(-0.85, 0.85)

                    val idx = i * 2
                    pcmBuffer[idx] = (outL * 26000.0).toInt().toShort()
                    pcmBuffer[idx + 1] = (outR * 26000.0).toInt().toShort()
                }
                val written = track.write(pcmBuffer, 0, pcmBuffer.size, AudioTrack.WRITE_BLOCKING)
                if (written < 0) break
            }
        } catch (_: Throwable) {
            // Best-effort preview loop
        } finally {
            runCatching {
                track.pause()
                track.flush()
                track.stop()
                track.release()
            }
            if (activeSessionId > 0) {
                effectManager.detachAudioSession(activeSessionId)
                activeSessionId = -1
            }
            playingFlag = false
            _isPlaying.value = false
        }
    }
}
