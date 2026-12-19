package com.stereoxr.depth3d.media

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import java.io.Closeable

/**
 * Manages Media3 ExoPlayer playback for local 2D video files and native SBS 3D videos
 * (paired with the AI bypass toggle), extracting live frames from a TextureView for the
 * stereo depth/DIBR pipeline.
 */
class LocalVideoPlayerController(
    context: Context,
    private val onFrameCaptured: (Bitmap) -> Unit
) : Closeable {

    val player: ExoPlayer = ExoPlayer.Builder(context).build().apply {
        playWhenReady = true
    }

    private val handler = Handler(Looper.getMainLooper())
    private var textureView: TextureView? = null
    private var capturing = false
    private var targetFps = 30

    private val frameLoop = object : Runnable {
        override fun run() {
            if (!capturing) return
            val tv = textureView
            if (tv != null && tv.isAvailable && tv.width > 0 && tv.height > 0) {
                val frame = tv.getBitmap(640, 360)
                if (frame != null) {
                    onFrameCaptured(frame)
                }
            }
            val delayMs = (1000L / targetFps.coerceIn(10, 60)).coerceAtLeast(16L)
            handler.postDelayed(this, delayMs)
        }
    }

    fun attachTextureView(view: TextureView) {
        textureView = view
        player.setVideoTextureView(view)
    }

    fun loadUri(uri: Uri) {
        val mediaItem = MediaItem.fromUri(uri)
        player.setMediaItem(mediaItem)
        player.prepare()
        player.play()
    }

    fun startCapture(fps: Int) {
        targetFps = fps
        if (capturing) return
        capturing = true
        handler.post(frameLoop)
    }

    fun stopCapture() {
        capturing = false
        handler.removeCallbacks(frameLoop)
    }

    override fun close() {
        stopCapture()
        player.release()
    }
}
