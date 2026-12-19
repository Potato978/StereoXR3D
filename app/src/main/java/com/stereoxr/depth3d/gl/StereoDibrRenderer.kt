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

    private data class PendingFrame(
        val colorBitmap: Bitmap,
        val depthMap: DepthMap
    )

    private val pendingFrame = AtomicReference<PendingFrame?>(null)
    private val settingsRef = AtomicReference(StereoSettings())
    private val resolvedFormatRef = AtomicReference(StereoInputFormat.AI_2D_TO_3D)

    private var program = 0
    private var colorTexId = 0
    private var depthTexId = 0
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

    fun submitFrame(colorBitmap: Bitmap, depthMap: DepthMap) {
        pendingFrame.set(PendingFrame(colorBitmap, depthMap))
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.02f, 0.03f, 0.05f, 1.0f)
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
        placeholder.recycle()

        val gray = ByteBuffer.allocateDirect(4).apply {
            put(byteArrayOf(127, 127, 127, 127))
            position(0)
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, depthTexId)
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D,
            0,
            GLES20.GL_LUMINANCE,
            2,
            2,
            0,
            GLES20.GL_LUMINANCE,
            GLES20.GL_UNSIGNED_BYTE,
            gray
        )
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        val latest = pendingFrame.getAndSet(null)
        if (latest != null && !latest.colorBitmap.isRecycled) {
            uploadColorFrame(latest.colorBitmap)
            uploadDepthMap(latest.depthMap)
            sourceAspect = latest.colorBitmap.width.toFloat() /
                latest.colorBitmap.height.coerceAtLeast(1).toFloat()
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

        // Single eye viewport aspect ratio
        val eyeAspect = (viewportWidth * 0.5f) / viewportHeight.coerceAtLeast(1).toFloat()
        GLES20.glUniform1f(uTargetEyeAspectLoc, eyeAspect)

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
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
    }

    private fun uploadDepthMap(depthMap: DepthMap) {
        val total = depthMap.width * depthMap.height
        if (total <= 0) return
        val buffer = depthByteBuffer?.takeIf { it.capacity() >= total }
            ?: ByteBuffer.allocateDirect(total).also { depthByteBuffer = it }
        buffer.clear()
        val vals = depthMap.values
        for (i in 0 until total) {
            val v = if (i < vals.size) vals[i] else 0.5f
            val byteVal = (v.coerceIn(0f, 1f) * 255f).toInt().toByte()
            buffer.put(byteVal)
        }
        buffer.position(0)

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, depthTexId)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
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
