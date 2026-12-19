package com.stereoxr.depth3d.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.stereoxr.depth3d.MainActivity
import com.stereoxr.depth3d.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Android 14+ compliant MediaProjection foreground service.
 * - Uses each single-use MediaProjection consent token exactly once.
 * - Calls createVirtualDisplay() exactly once per MediaProjection instance.
 * - Handles onStop() and onCapturedContentResize() cleanly for rotations/app switches.
 * - Uses WindowMetrics on API 30+ (no deprecated getRealMetrics).
 * - Center-crops every captured frame to exact 16:9 BEFORE AI depth and GL rendering.
 */
class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var targetFps: Int = 60
    private var lastFrameEmitMs: Long = 0L
    private var densityDpi: Int = 320
    private var virtualDisplayCreated: Boolean = false

    // Reusable bitmaps & rects for zero-alloc 16:9 cropping
    private var rawBufferBitmap: Bitmap? = null
    private var crop16x9Bitmap: Bitmap? = null
    private var crop16x9Canvas: Canvas? = null
    private val srcRect = Rect()
    private val dstRect = Rect(0, 0, OUTPUT_WIDTH_16_9, OUTPUT_HEIGHT_16_9)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopCapture()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                targetFps = intent.getIntExtra(EXTRA_TARGET_FPS, 60).coerceIn(15, 60)

                startForeground(NOTIFICATION_ID, buildNotification())
                if (resultCode == Activity.RESULT_OK && resultData != null) {
                    startProjection(resultCode, resultData)
                } else {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startProjection(resultCode: Int, resultData: Intent) {
        stopCapture()

        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = projectionManager.getMediaProjection(resultCode, resultData) ?: run {
            stopSelf()
            return
        }
        mediaProjection = projection
        virtualDisplayCreated = false

        val thread = HandlerThread("StereoXRCaptureThread").also { it.start() }
        val handler = Handler(thread.looper)
        captureThread = thread
        captureHandler = handler

        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopCapture()
                stopSelf()
            }

            override fun onCapturedContentResize(width: Int, height: Int) {
                if (width > 0 && height > 0) {
                    resizeCaptureSurface(width, height)
                }
            }
        }, handler)

        val (rawW, rawH, density) = queryDisplaySizeAndDensity()
        densityDpi = density
        val (captureW, captureH) = computeScaledSize(rawW, rawH)

        val out16x9 = Bitmap.createBitmap(OUTPUT_WIDTH_16_9, OUTPUT_HEIGHT_16_9, Bitmap.Config.ARGB_8888)
        crop16x9Bitmap = out16x9
        crop16x9Canvas = Canvas(out16x9)

        val reader = createConfiguredImageReader(captureW, captureH, handler)
        imageReader = reader

        // Android 14+ rule: createVirtualDisplay() may only be called ONCE per MediaProjection instance
        if (!virtualDisplayCreated) {
            virtualDisplay = projection.createVirtualDisplay(
                "StereoXR-Capture",
                captureW,
                captureH,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler
            )
            virtualDisplayCreated = true
        }
        _isRunning.value = true
    }

    private fun resizeCaptureSurface(contentWidth: Int, contentHeight: Int) {
        val handler = captureHandler ?: return
        val vd = virtualDisplay ?: return
        val (newW, newH) = computeScaledSize(contentWidth, contentHeight)
        val newReader = createConfiguredImageReader(newW, newH, handler)
        val oldReader = imageReader
        imageReader = newReader
        runCatching {
            vd.resize(newW, newH, densityDpi)
            vd.surface = newReader.surface
        }
        runCatching { oldReader?.close() }
    }

    private fun createConfiguredImageReader(width: Int, height: Int, handler: Handler): ImageReader {
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        reader.setOnImageAvailableListener({ imgReader ->
            val image = imgReader.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val now = SystemClock.elapsedRealtime()
                val minIntervalMs = (1000L / targetFps).coerceAtLeast(16L)
                if (now - lastFrameEmitMs < minIntervalMs) {
                    return@setOnImageAvailableListener
                }
                lastFrameEmitMs = now

                val plane = image.planes.firstOrNull() ?: return@setOnImageAvailableListener
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride.coerceAtLeast(1)
                val rowStride = plane.rowStride
                val rowPadding = (rowStride - pixelStride * image.width).coerceAtLeast(0)
                val paddedWidth = image.width + rowPadding / pixelStride

                val raw = rawBufferBitmap?.takeIf {
                    !it.isRecycled && it.width == paddedWidth && it.height == image.height
                } ?: Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888).also {
                    rawBufferBitmap?.recycle()
                    rawBufferBitmap = it
                }
                buffer.rewind()
                raw.copyPixelsFromBuffer(buffer)

                // Crop valid region (excluding GPU row padding) to exact 16:9 BEFORE AI depth and GL rendering
                val srcW = image.width
                val srcH = image.height
                val targetAspect = 16f / 9f
                val srcAspect = srcW.toFloat() / srcH.coerceAtLeast(1).toFloat()

                val cropLeft: Int
                val cropTop: Int
                val cropW: Int
                val cropH: Int
                if (srcAspect > targetAspect) {
                    cropH = srcH
                    cropW = (srcH * targetAspect).toInt().coerceIn(1, srcW)
                    cropLeft = (srcW - cropW) / 2
                    cropTop = 0
                } else {
                    cropW = srcW
                    cropH = (srcW / targetAspect).toInt().coerceIn(1, srcH)
                    cropLeft = 0
                    val maxTop = (srcH - cropH).coerceAtLeast(0)
                    cropTop = (maxTop * cropYFraction.coerceIn(0f, 1f)).toInt()
                }

                srcRect.set(cropLeft, cropTop, cropLeft + cropW, cropTop + cropH)
                val outBmp = crop16x9Bitmap ?: return@setOnImageAvailableListener
                val outCanvas = crop16x9Canvas ?: return@setOnImageAvailableListener
                outCanvas.drawBitmap(raw, srcRect, dstRect, null)

                frameListener?.invoke(outBmp)
            } catch (_: Throwable) {
                // Ignore transient surface resize frames
            } finally {
                image.close()
            }
        }, handler)
        return reader
    }

    private fun queryDisplaySizeAndDensity(): Triple<Int, Int, Int> {
        val windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            Triple(bounds.width().coerceAtLeast(320), bounds.height().coerceAtLeast(180), density)
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            Triple(metrics.widthPixels.coerceAtLeast(320), metrics.heightPixels.coerceAtLeast(180), metrics.densityDpi)
        }
    }

    private fun computeScaledSize(srcW: Int, srcH: Int): Pair<Int, Int> {
        val maxEdge = 960
        val longest = maxOf(srcW, srcH).coerceAtLeast(1)
        val scale = (maxEdge.toFloat() / longest).coerceAtMost(1f)
        val w = (srcW * scale).toInt().coerceAtLeast(320)
        val h = (srcH * scale).toInt().coerceAtLeast(180)
        return w to h
    }

    private fun stopCapture() {
        _isRunning.value = false
        virtualDisplayCreated = false
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        runCatching { captureThread?.quitSafely() }
        captureThread = null
        captureHandler = null
        rawBufferBitmap?.recycle()
        rawBufferBitmap = null
        crop16x9Bitmap?.recycle()
        crop16x9Bitmap = null
        crop16x9Canvas = null
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_capture),
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.notification_capture_title))
            .setContentText(getString(R.string.notification_capture_text))
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(0, getString(R.string.action_stop), stopIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "stereoxr_capture_channel"
        private const val NOTIFICATION_ID = 9001
        private const val OUTPUT_WIDTH_16_9 = 960
        private const val OUTPUT_HEIGHT_16_9 = 540

        const val ACTION_START = "com.stereoxr.depth3d.action.START_CAPTURE"
        const val ACTION_STOP = "com.stereoxr.depth3d.action.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_TARGET_FPS = "extra_target_fps"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        @Volatile
        var cropYFraction: Float = 0.5f

        @Volatile
        var frameListener: ((Bitmap) -> Unit)? = null

        fun start(context: Context, resultCode: Int, data: Intent, targetFps: Int) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
                putExtra(EXTRA_TARGET_FPS, targetFps)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
