package com.example.ui.components

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import kotlinx.coroutines.delay

private val IntroBackdropColor = Color(0xFF160B0E)

@Composable
fun LaunchIntroOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnFinished by rememberUpdatedState(onFinished)

    var completed by remember { mutableStateOf(false) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var surfaceRef by remember { mutableStateOf<Surface?>(null) }
    var videoWidth by remember { mutableIntStateOf(0) }
    var videoHeight by remember { mutableIntStateOf(0) }

    fun finishOnce() {
        if (!completed) {
            completed = true
            latestOnFinished()
        }
    }

    // Failsafe timeout so slow/broken video decoders never block entry to the home page
    LaunchedEffect(Unit) {
        delay(12_000L)
        finishOnce()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val mp = mediaPlayer ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_PAUSE -> runCatching {
                    if (mp.isPlaying) mp.pause()
                }
                Lifecycle.Event.ON_RESUME -> runCatching {
                    if (!completed && !mp.isPlaying) mp.start()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { mediaPlayer?.stop() }
            runCatching { mediaPlayer?.release() }
            mediaPlayer = null
            runCatching { surfaceRef?.release() }
            surfaceRef = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF1D0E12),
                        IntroBackdropColor,
                        Color(0xFF12080B)
                    )
                )
            )
            // Absorb taps while splash intro is active
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .testTag("launch_intro_overlay")
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                TextureView(ctx).apply {
                    val textureView = this
                    isOpaque = false
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            surfaceTexture: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) {
                            val surface = Surface(surfaceTexture)
                            surfaceRef = surface
                            runCatching {
                                val afd = context.resources.openRawResourceFd(R.raw.launch_intro)
                                val mp = MediaPlayer().apply {
                                    setAudioAttributes(
                                        AudioAttributes.Builder()
                                            .setUsage(AudioAttributes.USAGE_MEDIA)
                                            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                                            .build()
                                    )
                                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                                    afd.close()
                                    setSurface(surface)
                                    setOnVideoSizeChangedListener { _, vw, vh ->
                                        videoWidth = vw
                                        videoHeight = vh
                                        applyAdaptiveVideoMatrix(textureView, vw, vh)
                                    }
                                    setOnPreparedListener { prepared ->
                                        videoWidth = prepared.videoWidth
                                        videoHeight = prepared.videoHeight
                                        applyAdaptiveVideoMatrix(
                                            textureView,
                                            prepared.videoWidth,
                                            prepared.videoHeight
                                        )
                                        prepared.start()
                                    }
                                    setOnCompletionListener {
                                        finishOnce()
                                    }
                                    setOnErrorListener { _, _, _ ->
                                        finishOnce()
                                        true
                                    }
                                    prepareAsync()
                                }
                                mediaPlayer = mp
                            }.onFailure {
                                finishOnce()
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(
                            surfaceTexture: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) {
                            if (videoWidth > 0 && videoHeight > 0) {
                                applyAdaptiveVideoMatrix(textureView, videoWidth, videoHeight)
                            }
                        }

                        override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                            runCatching { mediaPlayer?.stop() }
                            runCatching { mediaPlayer?.release() }
                            mediaPlayer = null
                            runCatching { surfaceRef?.release() }
                            surfaceRef = null
                            return true
                        }

                        override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
                    }
                }
            },
            update = { view ->
                if (videoWidth > 0 && videoHeight > 0) {
                    applyAdaptiveVideoMatrix(view, videoWidth, videoHeight)
                }
            }
        )

        Surface(
            onClick = { finishOnce() },
            shape = RoundedCornerShape(50),
            color = Color.Black.copy(alpha = 0.42f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 12.dp, end = 16.dp)
                .minimumInteractiveComponentSize()
                .testTag("skip_intro_button")
        ) {
            Text(
                text = "Skip",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.92f),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
    }
}

private fun applyAdaptiveVideoMatrix(
    textureView: TextureView,
    videoWidth: Int,
    videoHeight: Int
) {
    val viewW = textureView.width.toFloat()
    val viewH = textureView.height.toFloat()
    if (viewW <= 0f || viewH <= 0f || videoWidth <= 0 || videoHeight <= 0) return

    val vidW = videoWidth.toFloat()
    val vidH = videoHeight.toFloat()

    val scaleXFit = viewW / vidW
    val scaleYFit = viewH / vidH
    val fitScale = minOf(scaleXFit, scaleYFit)
    val fillScale = maxOf(scaleXFit, scaleYFit)

    // Fill edge-to-edge on portrait screens with <=12% crop so couple names never clip;
    // adapt cleanly with aspect-fit on taller/wider/landscape screens.
    val targetScale = if (viewH >= viewW && (fillScale / scaleXFit) <= 1.12f) {
        fillScale
    } else {
        fitScale
    }

    val sx = (vidW * targetScale) / viewW
    val sy = (vidH * targetScale) / viewH
    val matrix = Matrix().apply {
        setScale(sx, sy, viewW / 2f, viewH / 2f)
    }
    textureView.setTransform(matrix)
}
