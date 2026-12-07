package com.xingheyuzhuan.shiguangschedule.ui.campus.deadline

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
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
import androidx.compose.material3.Button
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
import kotlinx.serialization.json.Json
import java.net.URLEncoder

private const val DESKTOP_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

private fun resolveAddressInput(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return "https://www.baidu.com"
    SchoolImportUrl.parse(trimmed)?.let { return it.fullUrl }
    val encoded = URLEncoder.encode(trimmed, "UTF-8")
    return "https://www.baidu.com/s?wd=$encoded"
}

/**
 * 通用内置浏览器 + 页面抓取弹窗：
 *   - 顶部可编辑地址栏（直接填网址，或输入学校名称自动搜索直达官网/教务）
 *   - 支持电脑版 / 手机版 UA 切换（解决多数高校教务手机端不显示表格/菜单的问题）
 *   - 登录态由 WebView 自己的 Cookie 维持，完全本地运行
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal actual fun DeadlineWebScrapeDialog(
    url: String,
    onDismiss: () -> Unit,
    onScraped: (String) -> Unit,
    extractionScript: String?,
    instruction: String,
    onScrapeContext: ((pageUrl: String, errorCode: Int?, desktopMode: Boolean) -> Unit)?,
) {
    val initialUrl = url.ifBlank { "https://www.baidu.com" }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var status by remember { mutableStateOf(instruction) }
    var addressText by remember { mutableStateOf(initialUrl) }
    var desktopMode by remember { mutableStateOf(false) }
    var mobileUa by remember { mutableStateOf("") }
    var canGoBack by remember { mutableStateOf(false) }
    var pageFailed by remember { mutableStateOf(false) }
    var lastErrorCode by remember { mutableStateOf<Int?>(null) }
    var certificateError by remember { mutableStateOf<String?>(null) }

    fun navigateToInput() {
        val target = resolveAddressInput(addressText)
        addressText = target
        pageFailed = false
        lastErrorCode = null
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
                Text(
                    status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    modifier = Modifier.weight(1f)
                )
                if (canGoBack) TextButton(onClick = { webView?.goBack() }) { Text("返回", fontSize = 13.sp) }
                TextButton(onClick = {
                    desktopMode = !desktopMode
                    webView?.let { wv ->
                        wv.settings.userAgentString = if (desktopMode) DESKTOP_UA else mobileUa
                        wv.reload()
                    }
                }) { Text(if (desktopMode) "手机版" else "电脑版", fontSize = 13.sp) }
                Button(
                    onClick = {
                        val view = webView
                        if (view == null) {
                            status = "页面还没准备好"
                            return@Button
                        }
                        if (pageFailed) {
                            if (onScrapeContext != null) {
                                val currentUrl = view.url?.takeIf { it.isNotBlank() } ?: addressText
                                onScrapeContext(currentUrl, lastErrorCode ?: -1, desktopMode)
                                onScraped("")
                                onDismiss()
                            } else {
                                view.reload()
                            }
                            return@Button
                        }
                        status = "正在抓取…"
                        val currentUrl = view.url?.takeIf { it.isNotBlank() } ?: addressText
                        view.evaluateJavascript(
                            extractionScript ?: "(function(){try{return document.body.innerText}catch(e){return ''}})()"
                        ) { result ->
                            if (webView !== view) return@evaluateJavascript
                            val text = result?.let { raw ->
                                runCatching { Json.decodeFromString<String>(raw) }.getOrNull()
                            }.orEmpty()
                            runCatching { CookieManager.getInstance().flush() }
                            if (onScrapeContext != null) {
                                onScrapeContext(currentUrl, lastErrorCode, desktopMode)
                                onScraped(text)
                                onDismiss()
                            } else if (text.isBlank() || text == "null") {
                                status = "没读到内容，请打开对应页面后重试（或切换电脑版）"
                            } else {
                                onScraped(text)
                                onDismiss()
                            }
                        }
                    }
                ) { Text(if (pageFailed) (if (onScrapeContext != null) "查看原因" else "重试") else "抓取本页", fontSize = 13.sp) }
                TextButton(onClick = onDismiss) { Text("取消", fontSize = 13.sp) }
            }

            // 可编辑地址栏：输网址直达，输学校名自动搜索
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
                    placeholder = { Text("输入网址或学校名搜索教务…", fontSize = 13.sp) },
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
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        val cleanedUa = settings.userAgentString.replace("; wv", "")
                        mobileUa = cleanedUa
                        settings.userAgentString = cleanedUa
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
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
                                pageFailed = false
                                lastErrorCode = null
                                status = instruction
                            }

                            override fun onPageFinished(view: WebView, url: String) {
                                addressText = url
                                canGoBack = view.canGoBack()
                            }

                            override fun onReceivedError(
                                view: WebView,
                                request: WebResourceRequest,
                                error: WebResourceError,
                            ) {
                                if (request.isForMainFrame) {
                                    pageFailed = true
                                    lastErrorCode = error.errorCode
                                    status = "网址打不开（错误码 ${error.errorCode}），可检查校园网/VPN 或点右侧查看原因"
                                }
                            }

                            override fun onReceivedSslError(
                                view: WebView?,
                                handler: SslErrorHandler?,
                                error: SslError?,
                            ) {
                                handler?.cancel()
                                certificateError = certificateErrorHost(view, error?.url)
                                pageFailed = true
                                lastErrorCode = error?.primaryError ?: -100
                                status = "网站证书验证失败，请核对学校官方入口"
                            }
                        }
                        webView = this
                        loadUrl(initialUrl)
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
