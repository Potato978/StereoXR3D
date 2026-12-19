package com.stereoxr.depth3d.gl

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.Display
import android.view.WindowManager
import com.stereoxr.depth3d.core.model.StereoInputFormat
import com.stereoxr.depth3d.core.model.StereoSettings
import com.stereoxr.depth3d.depth.DepthMap

/**
 * External USB-C display output Presentation for XREAL Air 2 / Air 2 Pro / XREAL One glasses.
 * Renders the full-resolution Half-SBS (1920x1080) or Full-SBS (3840x1080) GL surface directly
 * onto the connected DisplayManager external display.
 */
class SbsPresentation(
    outerContext: Context,
    display: Display
) : Presentation(outerContext, display) {

    private var glSurfaceView: GLSurfaceView? = null
    private var renderer: StereoDibrRenderer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val dibrRenderer = StereoDibrRenderer(context)
        val view = GLSurfaceView(context).apply {
            setEGLContextClientVersion(2)
            preserveEGLContextOnPause = true
            setRenderer(dibrRenderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }

        renderer = dibrRenderer
        glSurfaceView = view
        setContentView(view)
    }

    fun updateSettings(settings: StereoSettings) {
        renderer?.updateSettings(settings)
        glSurfaceView?.holder?.setFixedSize(
            settings.sbsOutputMode.outputWidth,
            settings.sbsOutputMode.outputHeight
        )
    }

    fun updateResolvedFormat(format: StereoInputFormat) {
        renderer?.updateResolvedFormat(format)
    }

    fun submitFrame(colorBitmap: Bitmap, depthMap: DepthMap) {
        renderer?.submitFrame(colorBitmap, depthMap)
    }

    override fun onStop() {
        glSurfaceView?.onPause()
        super.onStop()
    }
}
