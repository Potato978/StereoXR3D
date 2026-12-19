package com.stereoxr.depth3d.gl

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.os.SystemClock
import com.stereoxr.depth3d.R
import com.stereoxr.depth3d.core.model.StereoInputFormat
import com.stereoxr.depth3d.core.model.StereoSettings
import com.stereoxr.depth3d.depth.DepthMap
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class StereoDibrRenderer(
    private val context: Context,
    private val onFpsUpdated: (Float) -> Unit = {}
) : GLSurfaceView.Renderer {

    private val pendingColor = AtomicReference<Bitmap?>(null)
    private val pendingDepth = AtomicReference<DepthMap?>(null)
    private val settingsRef = AtomicReference(StereoSettings())
    private val resolvedFormatRef = AtomicReference(StereoInputFormat.AI_2D_TO_3D)

    private var program = 0
    private var colorTexId = 0
    private var depthTexId = 0
    private var colorTexW = 0
    private var colorTexH = 0
    private var depthTexW = 0
    private var depthTexH = 0
    private var depthByteBuffer: ByteBuffer? = null
    private var sourceAspect = 16f / 9f
    private var viewportWidth = 1
    private var viewportHeight = 1

    private var aPositionLoc = -1
    private var aTexCoordLoc = -1
    private var uColorTexLoc = -1
    private var uDepthTexLoc = -1
    private var uDepthStrengthLoc = -1
    private var uConvergenceLoc = -1
    private var uEdgeBlurStrengthLoc = -1
    private var uInvertDepthLoc = -1
    private var uSwapEyesLoc = -1
    private var uInputFormatModeLoc = -1
    private var uStereoShiftLoc = -1
    private var uAspectModeLoc = -1
    private var uSourceAspectLoc = -1
    private var uTargetEyeAspectLoc = -1

    private var frameCounter = 0
    private var lastFpsSampleMs = 0L

    private val quadVertices: FloatBuffer = ByteBuffer
        .allocateDirect(QUAD_COORDS.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(QUAD_COORDS)
            position(0)
        }

    fun updateSettings(settings: StereoSettings) {
        settingsRef.set(settings)
    }

    fun updateResolvedFormat(format: StereoInputFormat) {
        resolvedFormatRef.set(format)
    }

    /** Non-blocking latest-frame-wins color submission (runs at full 60fps). */
    fun submitColorFrame(colorBitmap: Bitmap) {
        pendingColor.set(colorBitmap)
    }

    /** Non-blocking latest-depth-wins submission (decoupled from GL render loop). */
    fun submitDepthMap(depthMap: DepthMap) {
        pendingDepth.set(depthMap)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.0f, 0.0f, 0.0f, 1.0f)
        val vert = ShaderLoader.loadRawText(context, R.raw.dibr_vertex)
        val frag = ShaderLoader.loadRawText(context, R.raw.dibr_fragment)
        program = ShaderLoader.linkProgram(vert, frag)

        aPositionLoc = GLES20.glGetAttribLocation(program, "aPosition")
        aTexCoordLoc = GLES20.glGetAttribLocation(program, "aTexCoord")
        uColorTexLoc = GLES20.glGetUniformLocation(program, "uColorTex")
        uDepthTexLoc = GLES20.glGetUniformLocation(program, "uDepthTex")
        uDepthStrengthLoc = GLES20.glGetUniformLocation(program, "uDepthStrength")
        uConvergenceLoc = GLES20.glGetUniformLocation(program, "uConvergence")
        uEdgeBlurStrengthLoc = GLES20.glGetUniformLocation(program, "uEdgeBlurStrength")
        uInvertDepthLoc = GLES20.glGetUniformLocation(program, "uInvertDepth")
        uSwapEyesLoc = GLES20.glGetUniformLocation(program, "uSwapEyes")
        uInputFormatModeLoc = GLES20.glGetUniformLocation(program, "uInputFormatMode")
        uStereoShiftLoc = GLES20.glGetUniformLocation(program, "uStereoShift")
        uAspectModeLoc = GLES20.glGetUniformLocation(program, "uAspectMode")
        uSourceAspectLoc = GLES20.glGetUniformLocation(program, "uSourceAspect")
        uTargetEyeAspectLoc = GLES20.glGetUniformLocation(program, "uTargetEyeAspect")

        val textures = IntArray(2)
        GLES20.glGenTextures(2, textures, 0)
        colorTexId = textures[0]
        depthTexId = textures[1]

        configureTexture(colorTexId)
        configureTexture(depthTexId)
        uploadInitialPlaceholders()

        lastFpsSampleMs = SystemClock.elapsedRealtime()
        frameCounter = 0
    }

    private fun configureTexture(textureId: Int) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    private fun uploadInitialPlaceholders() {
        val placeholder = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply {
            eraseColor(0xFF0A0E17.toInt())
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, colorTexId)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, placeholder, 0)
        colorTexW = 2
        colorTexH = 2
        placeholder.recycle()

        val gradient = ByteBuffer.allocateDirect(4).apply {
            put(byteArrayOf(40, 40, 215.toByte(), 215.toByte()))
            position(0)
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, depthTexId)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D,
            0,
            GLES20.GL_LUMINANCE,
            2,
            2,
            0,
            GLES20.GL_LUMINANCE,
            GLES20.GL_UNSIGNED_BYTE,
            gradient
        )
        depthTexW = 2
        depthTexH = 2
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        val latestColor = pendingColor.getAndSet(null)
        if (latestColor != null && !latestColor.isRecycled) {
            uploadColorFrame(latestColor)
            sourceAspect = latestColor.width.toFloat() /
                latestColor.height.coerceAtLeast(1).toFloat()
        }

        val latestDepth = pendingDepth.getAndSet(null)
        if (latestDepth != null) {
            uploadDepthMap(latestDepth)
        }

        val s = settingsRef.get()
        val mode = s.effectiveShaderMode(resolvedFormatRef.get())

        GLES20.glUseProgram(program)

        quadVertices.position(0)
        GLES20.glVertexAttribPointer(aPositionLoc, 2, GLES20.GL_FLOAT, false, 16, quadVertices)
        GLES20.glEnableVertexAttribArray(aPositionLoc)

        quadVertices.position(2)
        GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, 16, quadVertices)
        GLES20.glEnableVertexAttribArray(aTexCoordLoc)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, colorTexId)
        GLES20.glUniform1i(uColorTexLoc, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, depthTexId)
        GLES20.glUniform1i(uDepthTexLoc, 1)

        GLES20.glUniform1f(uDepthStrengthLoc, (s.depthStrengthPercent / 100f).coerceIn(0f, 2f))
        GLES20.glUniform1f(uConvergenceLoc, s.convergence.coerceIn(-0.5f, 0.5f))
        GLES20.glUniform1f(uEdgeBlurStrengthLoc, s.edgeBlurStrength.coerceIn(0f, 1f))
        GLES20.glUniform1f(uInvertDepthLoc, if (s.invertDepth) 1f else 0f)
        GLES20.glUniform1f(uSwapEyesLoc, if (s.swapEyes) 1f else 0f)
        GLES20.glUniform1i(uInputFormatModeLoc, mode)
        GLES20.glUniform1f(uStereoShiftLoc, s.stereoShift.coerceIn(-0.15f, 0.15f))
        GLES20.glUniform1i(uAspectModeLoc, s.aspectMode.shaderValue)
        GLES20.glUniform1f(uSourceAspectLoc, sourceAspect)

        // XREAL Air 2 stretches each half of Half-SBS (960x1080) to a full 16:9 eye (1920x1080).
        // Full-SBS (3840x1080) also has a 16:9 aspect ratio per eye.
        GLES20.glUniform1f(uTargetEyeAspectLoc, 16f / 9f)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        frameCounter++
        val now = SystemClock.elapsedRealtime()
        val elapsed = now - lastFpsSampleMs
        if (elapsed >= 500L) {
            val fps = frameCounter * 1000f / elapsed.coerceAtLeast(1L)
            onFpsUpdated(fps)
            frameCounter = 0
            lastFpsSampleMs = now
        }
    }

    private fun uploadColorFrame(bitmap: Bitmap) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, colorTexId)
        if (bitmap.width == colorTexW && bitmap.height == colorTexH) {
            GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bitmap)
        } else {
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
            colorTexW = bitmap.width
            colorTexH = bitmap.height
        }
    }

    private fun uploadDepthMap(depthMap: DepthMap) {
        val total = depthMap.width * depthMap.height
        if (total <= 0) return
        val buffer = depthByteBuffer?.takeIf { it.capacity() >= total }
            ?: ByteBuffer.allocateDirect(total).also { depthByteBuffer = it }
        buffer.clear()
        val vals = depthMap.values
        val limit = minOf(total, vals.size)
        for (i in 0 until limit) {
            val v = vals[i]
            val byteVal = (if (v < 0f) 0 else if (v > 1f) 255 else (v * 255f).toInt()).toByte()
            buffer.put(byteVal)
        }
        while (buffer.position() < total) {
            buffer.put(127.toByte())
        }
        buffer.position(0)

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, depthTexId)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        if (depthMap.width == depthTexW && depthMap.height == depthTexH) {
            GLES20.glTexSubImage2D(
                GLES20.GL_TEXTURE_2D,
                0,
                0,
                0,
                depthMap.width,
                depthMap.height,
                GLES20.GL_LUMINANCE,
                GLES20.GL_UNSIGNED_BYTE,
                buffer
            )
        } else {
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D,
                0,
                GLES20.GL_LUMINANCE,
                depthMap.width,
                depthMap.height,
                0,
                GLES20.GL_LUMINANCE,
                GLES20.GL_UNSIGNED_BYTE,
                buffer
            )
            depthTexW = depthMap.width
            depthTexH = depthMap.height
        }
    }

    companion object {
        // X, Y, U, V (V flipped so Android Bitmaps render upright)
        private val QUAD_COORDS = floatArrayOf(
            -1f, -1f, 0f, 1f,
             1f, -1f, 1f, 1f,
            -1f,  1f, 0f, 0f,
             1f,  1f, 1f, 0f
        )
    }
}
