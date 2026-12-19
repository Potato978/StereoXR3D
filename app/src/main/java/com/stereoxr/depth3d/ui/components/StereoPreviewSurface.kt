package com.stereoxr.depth3d.ui.components

import android.opengl.GLSurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.stereoxr.depth3d.core.model.StereoSettings
import com.stereoxr.depth3d.gl.StereoDibrRenderer

@Composable
fun StereoPreviewSurface(
    renderer: StereoDibrRenderer,
    settings: StereoSettings,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val glView = remember(renderer) {
        GLSurfaceView(context).apply {
            setEGLContextClientVersion(2)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
    }

    LaunchedEffect(settings) {
        renderer.updateSettings(settings)
    }

    DisposableEffect(glView) {
        glView.onResume()
        onDispose {
            glView.onPause()
        }
    }

    AndroidView(
        factory = { glView },
        modifier = modifier
    )
}
