package com.xingheyuzhuan.shiguangschedule.ui.campus

import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient

internal fun certificateErrorHost(view: WebView?, failingUrl: String?): String =
    Uri.parse(failingUrl?.takeIf { it.isNotBlank() } ?: view?.url.orEmpty())
        .host.orEmpty()

/**
 * 将用户点击打开的新窗口中的 HTTP(S) 导航转到当前 WebView。
 */
internal fun WebView.attachUniversalPopupChromeClient() {
    settings.javaScriptCanOpenWindowsAutomatically = false
    settings.setSupportMultipleWindows(true)
    val handler = Handler(Looper.getMainLooper())
    var pendingPopup: WebView? = null
    var timeout: Runnable? = null

    fun closePopup(popup: WebView) {
        if (pendingPopup !== popup) return
        pendingPopup = null
        timeout?.let(handler::removeCallbacks)
        timeout = null
        popup.stopLoading()
        popup.destroy()
    }

    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = Unit

        override fun onViewDetachedFromWindow(v: View) {
            pendingPopup?.let(::closePopup)
        }
    })

    webChromeClient = object : WebChromeClient() {
        override fun onCreateWindow(
            view: WebView?,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message?,
        ): Boolean {
            if (!isUserGesture || pendingPopup != null) return false
            val hostView = view ?: return false
            val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
            val popup = WebView(hostView.context)
            popup.settings.allowFileAccess = false
            popup.settings.allowContentAccess = false
            pendingPopup = popup
            var queued = false
            fun redirect(targetUrl: String?) {
                if (pendingPopup !== popup || queued || targetUrl.isNullOrBlank() || targetUrl == "about:blank") return
                queued = true
                val target = Uri.parse(targetUrl)
                val scheme = target.scheme?.lowercase()
                handler.post {
                    if (pendingPopup !== popup) return@post
                    closePopup(popup)
                    if (hostView.isAttachedToWindow &&
                        (scheme == "https" || scheme == "http") &&
                        !target.host.isNullOrBlank() && target.userInfo == null
                    ) {
                        hostView.loadUrl(targetUrl)
                    }
                }
            }
            popup.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest?): Boolean {
                    if (request?.isForMainFrame == true && request.method.equals("GET", ignoreCase = true)) {
                        redirect(request.url.toString())
                    }
                    return true
                }

                override fun onPageStarted(v: WebView?, url: String?, favicon: Bitmap?) {
                    redirect(url)
                }
            }
            transport.webView = popup
            resultMsg.sendToTarget()
            timeout = Runnable { closePopup(popup) }.also { handler.postDelayed(it, 5_000L) }
            return true
        }

        override fun onCloseWindow(window: WebView?) {
            window?.let(::closePopup)
        }
    }
}
