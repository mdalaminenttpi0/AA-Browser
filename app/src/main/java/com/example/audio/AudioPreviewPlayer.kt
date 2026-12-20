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
            .coerceAtLeast(sampleRate / 10 * 4)
        val bufferBytes = (minBufBytes * 2).coerceAtLeast(8192)
        val frameSamples = 1024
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
        effectManager.attachAudioSession(sessionId)

        var sampleCursor = 0L
        val invRate = 1.0 / sampleRate
        val twoPi = 2.0 * PI

        try {
            track.play()
            while (playingFlag) {
                for (i in 0 until frameSamples) {
                    val t = sampleCursor * invRate
                    sampleCursor++

                    // 4-second musical phrase: bass pulse + warm stereo chord + 3D orbiting sparkle
                    val barPos = t % 4.0
                    val beatPos = t % 0.5
                    val kickEnv = exp(-beatPos * 9.5)
                    val kickPitch = 48.0 + 75.0 * exp(-beatPos * 28.0)
                    val subBass = sin(twoPi * kickPitch * beatPos) * kickEnv * 0.42 +
                        sin(twoPi * 58.0 * t) * 0.22

                    // Warm mid chord (220Hz A3, 277.2Hz C#4, 329.6Hz E4, 440Hz A4)
                    val padL = (sin(twoPi * 220.0 * t) * 0.14 +
                        sin(twoPi * 277.18 * t + 0.4) * 0.10 +
                        sin(twoPi * 659.25 * t) * 0.06)
                    val padR = (sin(twoPi * 220.0 * t + 0.3) * 0.14 +
                        sin(twoPi * 329.63 * t) * 0.10 +
                        sin(twoPi * 880.0 * t) * 0.06)

                    // 3D spatial arpeggio bell rotating L <-> R with crisp highs (2.4kHz - 6.4kHz)
                    val stepIdx = (t * 2.0).toInt() % 4
                    val arpFreq = when (stepIdx) {
                        0 -> 1318.5
                        1 -> 1760.0
                        2 -> 2637.0
                        else -> 5274.0
                    }
                    val stepFrac = (t * 2.0) % 1.0
                    val bellEnv = exp(-stepFrac * 6.5) * 0.15
                    val panAngle = (barPos / 4.0) * twoPi
                    val panL = 0.5 + 0.45 * cos(panAngle)
                    val panR = 0.5 - 0.45 * cos(panAngle)
                    val bell = (sin(twoPi * arpFreq * t) + 0.35 * sin(twoPi * (arpFreq * 1.5) * t)) * bellEnv

                    val outL = (subBass * 0.85 + padL + bell * panL).coerceIn(-0.95, 0.95)
                    val outR = (subBass * 0.85 + padR + bell * panR).coerceIn(-0.95, 0.95)

                    val idx = i * 2
                    pcmBuffer[idx] = (outL * 32000.0).toInt().toShort()
                    pcmBuffer[idx + 1] = (outR * 32000.0).toInt().toShort()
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
