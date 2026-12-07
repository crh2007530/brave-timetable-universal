package com.xingheyuzhuan.shiguangschedule.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.xingheyuzhuan.shiguangschedule.data.update.ReleaseInfo
import com.xingheyuzhuan.shiguangschedule.data.update.UpdateChecker
import com.xingheyuzhuan.shiguangschedule.data.update.currentAppVersion
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.launch

/**
 * 检查更新的按钮 + 结果弹窗。
 *
 * 只请求一个 version.json，比较 versionCode；有新版就给出下载入口。
 */
@Composable
internal fun UpdateCheckButton(
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    var remote by remember { mutableStateOf<ReleaseInfo?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    val local = remember { currentAppVersion() }

    fun check() {
        if (checking) return
        checking = true
        scope.launch {
            val client = HttpClient(OkHttp)
            val info = runCatching { UpdateChecker.check(client) }.getOrNull()
            runCatching { client.close() }
            checking = false
            when {
                info == null -> message = "检查失败，网络或服务器暂时不可用"
                UpdateChecker.hasUpdate(local, info) -> remote = info
                else -> message = "已经是最新版（${local.name}）"
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        TextButton(onClick = { check() }) {
            Text(if (checking) "正在检查…" else "检查更新", style = MaterialTheme.typography.bodyMedium)
        }
        message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
    }

    remote?.let { info ->
        AlertDialog(
            onDismissRequest = { remote = null },
            title = { Text("发现新版本 ${info.versionName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "当前 ${local.name} → 最新 ${info.versionName}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (info.notes.isNotEmpty()) {
                        info.notes.forEach { line ->
                            Text("· $line", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (info.sha256.isNotBlank()) {
                        Text(
                            "SHA-256：${info.sha256.take(16)}…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = info.url
                    remote = null
                    if (target.isBlank()) return@TextButton
                    scope.launch {
                        busy = true
                        message = "正在下载新版本…"
                        val ok = runCatching {
                            com.xingheyuzhuan.shiguangschedule.data.update
                                .downloadAndInstallUpdate(target)
                        }.getOrDefault(false)
                        busy = false
                        message = if (ok) "已开始安装，按系统提示点「安装」即可"
                        else "下载失败，可以点下面用浏览器打开下载页"
                    }
                }) { Text(if (busy) "下载中…" else "下载并安装") }
            },
            dismissButton = {
                TextButton(onClick = {
                    if (info.url.isNotBlank()) runCatching { uriHandler.openUri(info.url) }
                    remote = null
                }) { Text("浏览器打开") }
            }
        )
    }
}
