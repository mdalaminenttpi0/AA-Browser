package com.example.ui.components

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

internal data class AdaptiveVideoNdcScale(
    val scaleX: Float,
    val scaleY: Float
)

internal fun computeAdaptiveVideoNdcScale(
    viewWidth: Int,
    viewHeight: Int,
    videoWidth: Int,
    videoHeight: Int
): AdaptiveVideoNdcScale {
    if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) {
        return AdaptiveVideoNdcScale(1f, 1f)
    }
    val viewW = viewWidth.toFloat()
    val viewH = viewHeight.toFloat()
    val vidW = videoWidth.toFloat()
    val vidH = videoHeight.toFloat()

    val scaleXFit = viewW / vidW
    val scaleYFit = viewH / vidH
    val fitScale = minOf(scaleXFit, scaleYFit)
    val fillScale = maxOf(scaleXFit, scaleYFit)

    val targetScale = if (viewH >= viewW && (fillScale / scaleXFit) <= 1.12f) {
        fillScale
    } else {
        fitScale
    }

    return AdaptiveVideoNdcScale(
        scaleX = (vidW * targetScale) / viewW,
        scaleY = (vidH * targetScale) / viewH
    )
}

/**
 * Renders an external video stream into a transparent RGBA_8888 [TextureView] [SurfaceTexture]
 * using OpenGL ES 2.0 to key out the dark video background while keeping foreground text,
 * artwork, and glowing particles vivid over the Compose content behind it.
 */
internal class TransparentVideoSurfaceRenderer(
    private val outputSurfaceTexture: SurfaceTexture,
    initialWidth: Int,
    initialHeight: Int,
    private val onVideoSurfaceReady: (Surface) -> Unit,
    private val onGlError: () -> Unit
) {
    private val renderThread = HandlerThread("AABrowseIntroGL").apply { start() }
    private val glHandler = Handler(renderThread.looper)

    @Volatile
    private var released = false

    @Volatile
    private var viewWidth = initialWidth.coerceAtLeast(1)

    @Volatile
    private var viewHeight = initialHeight.coerceAtLeast(1)

    @Volatile
    private var videoWidth = 0

    @Volatile
    private var videoHeight = 0

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var programId = 0
    private var oesTextureId = 0
    private var positionHandle = 0
    private var texCoordHandle = 0
    private var texMatrixHandle = 0
    private var samplerHandle = 0

    private var videoSurfaceTexture: SurfaceTexture? = null
    private var videoSurface: Surface? = null
    private var hasFrame = false

    private val stMatrix = FloatArray(16).apply {
        android.opengl.Matrix.setIdentityM(this, 0)
    }

    private val quadVertices = FloatArray(8)
    private val vertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    private val texCoordBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(
                floatArrayOf(
                    0f, 0f,
                    1f, 0f,
                    0f, 1f,
                    1f, 1f
                )
            )
            position(0)
        }

    init {
        glHandler.post { initGlOnThread() }
    }

    fun updateViewSize(width: Int, height: Int) {
        if (released) return
        viewWidth = width.coerceAtLeast(1)
        viewHeight = height.coerceAtLeast(1)
        glHandler.post {
            if (!released && hasFrame) {
                drawCurrentFrame()
            }
        }
    }

    fun updateVideoSize(width: Int, height: Int) {
        if (released) return
        videoWidth = width
        videoHeight = height
        glHandler.post {
            if (!released && hasFrame) {
                drawCurrentFrame()
            }
        }
    }

    fun release() {
        if (released) return
        released = true
        val latch = CountDownLatch(1)
        val posted = glHandler.post {
            teardownGlOnThread()
            latch.countDown()
        }
        if (posted) {
            runCatching { latch.await(350L, TimeUnit.MILLISECONDS) }
        }
        runCatching { renderThread.quitSafely() }
    }

    private fun initGlOnThread() {
        if (released) return
        val ok = runCatching {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            check(eglDisplay != EGL14.EGL_NO_DISPLAY) { "Unable to get EGLDisplay" }

            val version = IntArray(2)
            check(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) { "Unable to initialize EGL14" }

            val configAttribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            check(EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0) && numConfigs[0] > 0) {
                "Unable to choose RGBA8888 EGLConfig"
            }
            val eglConfig = configs[0]!!

            val contextAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                EGL14.EGL_NONE
            )
            eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
            check(eglContext != EGL14.EGL_NO_CONTEXT) { "Unable to create EGLContext" }

            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, outputSurfaceTexture, surfaceAttribs, 0)
            check(eglSurface != EGL14.EGL_NO_SURFACE) { "Unable to create EGLSurface" }

            check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                "Unable to make EGL context current"
            }

            // Clear to full transparency immediately before first video frame decodes
            GLES20.glViewport(0, 0, viewWidth, viewHeight)
            GLES20.glClearColor(0f, 0f, 0f, 0f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)

            programId = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER)
            positionHandle = GLES20.glGetAttribLocation(programId, "aPosition")
            texCoordHandle = GLES20.glGetAttribLocation(programId, "aTexCoord")
            texMatrixHandle = GLES20.glGetUniformLocation(programId, "uTexMatrix")
            samplerHandle = GLES20.glGetUniformLocation(programId, "uTexture")

            val textures = IntArray(1)
            GLES20.glGenTextures(1, textures, 0)
            oesTextureId = textures[0]
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
            GLES20.glTexParameteri(
                GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                GLES20.GL_TEXTURE_MIN_FILTER,
                GLES20.GL_LINEAR
            )
            GLES20.glTexParameteri(
                GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                GLES20.GL_TEXTURE_MAG_FILTER,
                GLES20.GL_LINEAR
            )
            GLES20.glTexParameteri(
                GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                GLES20.GL_TEXTURE_WRAP_S,
                GLES20.GL_CLAMP_TO_EDGE
            )
            GLES20.glTexParameteri(
                GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                GLES20.GL_TEXTURE_WRAP_T,
                GLES20.GL_CLAMP_TO_EDGE
            )

            val inputSt = SurfaceTexture(oesTextureId).apply {
                setOnFrameAvailableListener({
                    if (!released) {
                        runCatching {
                            updateTexImage()
                            getTransformMatrix(stMatrix)
                            hasFrame = true
                            drawCurrentFrame()
                        }
                    }
                }, glHandler)
            }
            videoSurfaceTexture = inputSt
            val surface = Surface(inputSt)
            videoSurface = surface
            onVideoSurfaceReady(surface)
        }.isSuccess

        if (!ok && !released) {
            teardownGlOnThread()
            onGlError()
        }
    }

    private fun drawCurrentFrame() {
        if (released || eglDisplay == EGL14.EGL_NO_DISPLAY || eglSurface == EGL14.EGL_NO_SURFACE) return
        if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) return

        GLES20.glViewport(0, 0, viewWidth, viewHeight)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        val ndc = computeAdaptiveVideoNdcScale(viewWidth, viewHeight, videoWidth, videoHeight)
        quadVertices[0] = -ndc.scaleX
        quadVertices[1] = -ndc.scaleY
        quadVertices[2] = ndc.scaleX
        quadVertices[3] = -ndc.scaleY
        quadVertices[4] = -ndc.scaleX
        quadVertices[5] = ndc.scaleY
        quadVertices[6] = ndc.scaleX
        quadVertices[7] = ndc.scaleY

        vertexBuffer.clear()
        vertexBuffer.put(quadVertices)
        vertexBuffer.position(0)
        texCoordBuffer.position(0)

        GLES20.glUseProgram(programId)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES20.glUniform1i(samplerHandle, 0)
        GLES20.glUniformMatrix4fv(texMatrixHandle, 1, false, stMatrix, 0)

        GLES20.glEnableVertexAttribArray(positionHandle)
        GLES20.glVertexAttribPointer(positionHandle, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)

        GLES20.glEnableVertexAttribArray(texCoordHandle)
        GLES20.glVertexAttribPointer(texCoordHandle, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(positionHandle)
        GLES20.glDisableVertexAttribArray(texCoordHandle)

        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
    }

    private fun teardownGlOnThread() {
        runCatching { videoSurfaceTexture?.setOnFrameAvailableListener(null) }
        runCatching { videoSurface?.release() }
        videoSurface = null
        runCatching { videoSurfaceTexture?.release() }
        videoSurfaceTexture = null

        if (eglDisplay != EGL14.EGL_NO_DISPLAY && eglContext != EGL14.EGL_NO_CONTEXT) {
            runCatching {
                if (eglSurface != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
                }
                if (oesTextureId != 0) {
                    GLES20.glDeleteTextures(1, intArrayOf(oesTextureId), 0)
                    oesTextureId = 0
                }
                if (programId != 0) {
                    GLES20.glDeleteProgram(programId)
                    programId = 0
                }
            }
        }

        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            runCatching {
                EGL14.eglMakeCurrent(
                    eglDisplay,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_CONTEXT
                )
            }
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                runCatching { EGL14.eglDestroySurface(eglDisplay, eglSurface) }
                eglSurface = EGL14.EGL_NO_SURFACE
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                runCatching { EGL14.eglDestroyContext(eglDisplay, eglContext) }
                eglContext = EGL14.EGL_NO_CONTEXT
            }
            runCatching { EGL14.eglTerminate(eglDisplay) }
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
    }

    private fun buildProgram(vertexSource: String, fragmentSource: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        val prog = GLES20.glCreateProgram()
        check(prog != 0) { "Failed to create GL program" }
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        check(linkStatus[0] == GLES20.GL_TRUE) {
            val log = GLES20.glGetProgramInfoLog(prog)
            GLES20.glDeleteProgram(prog)
            "GL link failed: $log"
        }
        return prog
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        check(shader != 0) { "Failed to create GL shader" }
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            "GL compile failed: $log"
        }
        return shader
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            uniform mat4 uTexMatrix;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vTexCoord = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
            }
        """

        private const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTexCoord;
            uniform samplerExternalOES uTexture;
            void main() {
                vec4 tex = texture2D(uTexture, vTexCoord);
                float luma = dot(tex.rgb, vec3(0.299, 0.587, 0.114));
                float peak = max(tex.r, max(tex.g, tex.b));
                float intensity = luma * 0.65 + peak * 0.35;
                float alpha = smoothstep(0.22, 0.40, intensity);
                vec3 cleanGlow = max(tex.rgb - vec3(0.14, 0.06, 0.06), vec3(0.0)) * 1.25;
                vec3 finalRgb = mix(cleanGlow, tex.rgb, alpha);
                gl_FragColor = vec4(clamp(finalRgb, 0.0, 1.0) * alpha, alpha);
            }
        """
    }
}
