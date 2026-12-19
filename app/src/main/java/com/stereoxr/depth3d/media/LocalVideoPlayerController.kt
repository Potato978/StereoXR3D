package com.stereoxr.depth3d.media

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.Closeable

data class PlaybackUiState(
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val currentMediaKey: String = ""
)

/**
 * Manages Media3 ExoPlayer playback for local 2D/SBS/OU videos and network streams
 * (HTTP/HTTPS/HLS/DASH), configured with EXTENSION_RENDERER_MODE_PREFER for wide audio
 * codec support. Exposes live playback state for the Touchpad Remote & resume memory.
 */
@OptIn(UnstableApi::class)
class LocalVideoPlayerController(
    context: Context,
    private val onFrameCaptured: (Bitmap) -> Unit,
    private val onVideoSizeDetected: (width: Int, height: Int) -> Unit = { _, _ -> }
) : Closeable {

    private val renderersFactory = DefaultRenderersFactory(context)
        .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
        .setEnableDecoderFallback(true)

    val player: ExoPlayer = ExoPlayer.Builder(context, renderersFactory).build().apply {
        playWhenReady = true
    }

    private val _playbackState = MutableStateFlow(PlaybackUiState())
    val playbackState: StateFlow<PlaybackUiState> = _playbackState.asStateFlow()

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

    private val progressLoop = object : Runnable {
        override fun run() {
            val dur = player.duration.takeIf { it > 0L } ?: 0L
            _playbackState.update {
                it.copy(
                    isPlaying = player.isPlaying,
                    positionMs = player.currentPosition.coerceAtLeast(0L),
                    durationMs = dur
                )
            }
            handler.postDelayed(this, 250L)
        }
    }

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _playbackState.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    _playbackState.update {
                        it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
                    }
                    onVideoSizeDetected(videoSize.width, videoSize.height)
                }
            }
        })
        handler.post(progressLoop)
    }

    fun attachTextureView(view: TextureView) {
        textureView = view
        player.setVideoTextureView(view)
    }

    fun loadUri(uri: Uri, startPositionMs: Long = 0L) {
        val key = uri.toString()
        _playbackState.update { it.copy(currentMediaKey = key) }
        val mediaItem = MediaItem.fromUri(uri)
        player.setMediaItem(mediaItem)
        if (startPositionMs > 1000L) {
            player.seekTo(startPositionMs)
        }
        player.prepare()
        player.play()
    }

    fun loadNetworkStream(url: String, startPositionMs: Long = 0L) {
        loadUri(Uri.parse(url.trim()), startPositionMs)
    }

    fun togglePlayPause() {
        if (player.isPlaying) {
            player.pause()
        } else {
            player.play()
        }
    }

    fun seekBy(deltaMs: Long) {
        val dur = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = (player.currentPosition + deltaMs).coerceIn(0L, dur)
        player.seekTo(target)
        _playbackState.update { it.copy(positionMs = target) }
    }

    fun seekTo(positionMs: Long) {
        val dur = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = positionMs.coerceIn(0L, dur)
        player.seekTo(target)
        _playbackState.update { it.copy(positionMs = target) }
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
        handler.removeCallbacks(progressLoop)
        player.release()
    }
}
