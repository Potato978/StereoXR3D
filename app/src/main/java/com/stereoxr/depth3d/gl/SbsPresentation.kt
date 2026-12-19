package com.stereoxr.depth3d.gl

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import com.stereoxr.depth3d.core.model.StereoInputFormat
import com.stereoxr.depth3d.core.model.StereoSettings
import com.stereoxr.depth3d.depth.DepthMap

/**
 * Fullscreen borderless external USB-C display Presentation for XREAL Air 2 / Air 2 Pro / One.
 * Fills 100% of the external display panel with zero margins or system bars.
 */
class SbsPresentation(
    outerContext: Context,
    display: Display
) : Presentation(outerContext, display) {

    private var glSurfaceView: GLSurfaceView? = null
    private var renderer: StereoDibrRenderer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window?.apply {
            addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_FULLSCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            )
            setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT
            )
            setBackgroundDrawableResource(android.R.color.black)
            decorView.setPadding(0, 0, 0, 0)
        }

        val dibrRenderer = StereoDibrRenderer(context)
        val view = GLSurfaceView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setEGLContextClientVersion(2)
            preserveEGLContextOnPause = true
            setRenderer(dibrRenderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }

        renderer = dibrRenderer
        glSurfaceView = view
        setContentView(view)
        hideSystemBars()
    }

    private fun hideSystemBars() {
        val win = window ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            win.setDecorFitsSystemWindows(false)
            win.insetsController?.let { controller ->
                controller.hide(WindowInsets.Type.systemBars())
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            win.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                )
        }
    }

    fun updateSettings(settings: StereoSettings) {
        renderer?.updateSettings(settings)
    }

    fun updateResolvedFormat(format: StereoInputFormat) {
        renderer?.updateResolvedFormat(format)
    }

    fun submitColorFrame(colorBitmap: Bitmap) {
        renderer?.submitColorFrame(colorBitmap)
    }

    fun submitDepthMap(depthMap: DepthMap) {
        renderer?.submitDepthMap(depthMap)
    }

    override fun onStop() {
        glSurfaceView?.onPause()
        super.onStop()
    }
}
