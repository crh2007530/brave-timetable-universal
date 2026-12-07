package com.xingheyuzhuan.shiguangschedule.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.data.feedback.FeedbackClient
import com.xingheyuzhuan.shiguangschedule.data.update.deviceName
import com.xingheyuzhuan.shiguangschedule.data.update.currentAppVersion
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.launch

/**
 * 意见反馈：写一段话发到作者的小服务。
 *
 * 只带内容 + 版本号，不带账号、课表、位置。
 */
@Composable
internal fun FeedbackButton(modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var contact by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val version = remember { currentAppVersion() }

    TextButton(
        modifier = modifier.heightIn(min = 44.dp),
        onClick = { open = true; result = null }
    ) {
        Text("意见反馈", fontSize = 17.sp, fontWeight = FontWeight.Normal)
    }

    if (open) {
        AlertDialog(
            onDismissRequest = { if (!sending) open = false },
            title = { Text("意见反馈", fontSize = 20.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "遇到 bug、想要什么功能，写在这里。只有开发者能看到。",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.take(2000) },
                        label = { Text("内容") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp)
                    )
                    OutlinedTextField(
                        value = contact,
                        onValueChange = { contact = it.take(60) },
                        label = { Text("联系方式（可留空）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "会带上版本号 ${version.name}，不带你的账号和课表。",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    result?.let {
                        Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !sending && text.isNotBlank(),
                    onClick = {
                        scope.launch {
                            sending = true
                            val client = HttpClient(OkHttp)
                            val ok = runCatching {
                                FeedbackClient.send(
                                    client = client,
                                    text = text,
                                    version = version.name,
                                    device = deviceName(),
                                    contact = contact,
                                )
                            }.getOrDefault(false)
                            runCatching { client.close() }
                            sending = false
                            result = if (ok) "已发送，谢谢！" else "发送失败，稍后再试"
                            if (ok) {
                                text = ""
                                contact = ""
                            }
                        }
                    }
                ) { Text(if (sending) "发送中…" else "发送", fontSize = 17.sp) }
            },
            dismissButton = {
                TextButton(onClick = { open = false }) { Text("关闭", fontSize = 17.sp) }
            }
        )
    }
}
