package com.xingheyuzhuan.shiguangschedule.ui.campus.services

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xingheyuzhuan.shiguangschedule.ui.campus.attachUniversalPopupChromeClient
import com.xingheyuzhuan.shiguangschedule.ui.campus.certificateErrorHost
import com.xingheyuzhuan.shiguangschedule.ui.schoolselection.web.WebCertificateErrorDialog
import com.xingheyuzhuan.shiguangschedule.ui.schoolselection.list.SchoolImportUrl
import java.net.URLEncoder

private const val SERVICE_DESKTOP_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

private fun resolveServiceAddress(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return "https://www.baidu.com"
    SchoolImportUrl.parse(trimmed)?.let { return it.fullUrl }
    return "https://www.baidu.com/s?wd=${URLEncoder.encode(trimmed, "UTF-8")}"
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal actual fun ServiceWebViewDialog(
    title: String,
    url: String,
    onDismiss: () -> Unit,
) {
    val initialUrl = url.ifBlank { "https://www.baidu.com" }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var addressText by remember { mutableStateOf(initialUrl) }
    var desktopMode by remember { mutableStateOf(false) }
    var mobileUa by remember { mutableStateOf("") }
    var canGoBack by remember { mutableStateOf(false) }
    var certificateError by remember { mutableStateOf<String?>(null) }

    fun navigateToInput() {
        val target = resolveServiceAddress(addressText)
        addressText = target
        webView?.loadUrl(target)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .padding(top = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (canGoBack) {
                    TextButton(onClick = { webView?.goBack() }) { Text("返回", fontSize = 13.sp) }
                }
                TextButton(onClick = {
                    desktopMode = !desktopMode
                    webView?.let { wv ->
                        wv.settings.userAgentString = if (desktopMode) SERVICE_DESKTOP_UA else mobileUa
                        wv.reload()
                    }
                }) { Text(if (desktopMode) "手机版" else "电脑版", fontSize = 13.sp) }
                TextButton(onClick = { webView?.reload() }) { Text("刷新", fontSize = 13.sp) }
                TextButton(onClick = onDismiss) { Text("关闭", fontSize = 13.sp) }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = addressText,
                    onValueChange = { addressText = it },
                    placeholder = { Text("输入网址或学校名搜索…", fontSize = 13.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { navigateToInput() }),
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { navigateToInput() }) { Text("前往") }
            }

            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x22888888)))

            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        clearSslPreferences()
                        settings.javaScriptEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        val cleanedUa = settings.userAgentString.replace("; wv", "")
                        mobileUa = cleanedUa
                        settings.userAgentString = cleanedUa
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        attachUniversalPopupChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val scheme = request?.url?.scheme?.lowercase()
                                return scheme != "http" && scheme != "https"
                            }

                            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                                addressText = url
                                canGoBack = view.canGoBack()
                            }

                            override fun onPageFinished(view: WebView, url: String) {
                                addressText = url
                                canGoBack = view.canGoBack()
                            }

                            override fun onReceivedSslError(
                                view: WebView?,
                                handler: SslErrorHandler?,
                                error: SslError?,
                            ) {
                                handler?.cancel()
                                certificateError = certificateErrorHost(view, error?.url)
                            }
                        }
                        loadUrl(initialUrl)
                        webView = this
                    }
                },
                onReset = null,
                onRelease = { view ->
                    if (webView === view) webView = null
                    view.stopLoading()
                    view.destroy()
                },
            )
        }
    }

    WebCertificateErrorDialog(certificateError) { certificateError = null }
}
