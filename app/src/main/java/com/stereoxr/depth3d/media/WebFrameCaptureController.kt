package com.stereoxr.depth3d.media

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * Configures WebView for streaming sites (Crunchyroll, YouTube, etc.) with persistent login
 * cookies, desktop-site user agent toggle, fullscreen video hook (WebChromeClient),
 * one-tap Clear Cookies & Site Data, and throttled frame capture into the 3D depth pipeline.
 */
class WebFrameCaptureController(
    private val onFrameCaptured: (Bitmap) -> Unit,
    private val onCustomViewChanged: (View?) -> Unit = {}
) {

    private val handler = Handler(Looper.getMainLooper())
    private var attachedWebView: WebView? = null
    private var captureTargetView: View? = null
    private var capturing = false
    private var targetFps = 30
    private var desktopMode = true

    private val captureRunnable = object : Runnable {
        override fun run() {
            if (!capturing) return
            val target = captureTargetView ?: attachedWebView
            if (target != null && target.width > 0 && target.height > 0) {
                captureViewFrame(target)?.let(onFrameCaptured)
            }
            val delayMs = (1000L / targetFps.coerceIn(10, 60)).coerceAtLeast(16L)
            handler.postDelayed(this, delayMs)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configure(webView: WebView, initialUrl: String, enableDesktop: Boolean) {
        attachedWebView = webView
        desktopMode = enableDesktop

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = if (enableDesktop) DESKTOP_USER_AGENT else MOBILE_USER_AGENT
        }

        webView.webViewClient = object : WebViewClient() {}
        webView.webChromeClient = object : WebChromeClient() {
            private var customView: View? = null

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                customView = view
                captureTargetView = view
                onCustomViewChanged(view)
            }

            override fun onHideCustomView() {
                customView = null
                captureTargetView = attachedWebView
                onCustomViewChanged(null)
            }
        }

        if (webView.url == null) {
            webView.loadUrl(initialUrl)
        }
    }

    fun setDesktopMode(enableDesktop: Boolean) {
        if (desktopMode == enableDesktop) return
        desktopMode = enableDesktop
        val webView = attachedWebView ?: return
        webView.settings.userAgentString = if (enableDesktop) DESKTOP_USER_AGENT else MOBILE_USER_AGENT
        webView.reload()
    }

    fun clearCookiesAndSiteData() {
        CookieManager.getInstance().apply {
            removeAllCookies(null)
            flush()
        }
        WebStorage.getInstance().deleteAllData()
        attachedWebView?.apply {
            clearCache(true)
            clearHistory()
            reload()
        }
    }

    fun startCapture(fps: Int) {
        targetFps = fps
        if (capturing) return
        capturing = true
        handler.post(captureRunnable)
    }

    fun stopCapture() {
        capturing = false
        handler.removeCallbacks(captureRunnable)
    }

    private fun captureViewFrame(view: View): Bitmap? {
        return runCatching {
            val maxW = 640
            val scale = (maxW.toFloat() / view.width.coerceAtLeast(1)).coerceAtMost(1f)
            val w = (view.width * scale).toInt().coerceAtLeast(64)
            val h = (view.height * scale).toInt().coerceAtLeast(64)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            view.draw(canvas)
            bitmap
        }.getOrNull()
    }

    companion object {
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val MOBILE_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}
