package com.xingheyuzhuan.shiguangschedule.ui.campus.pickup

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.data.campus.pickup.PickupCode
import com.xingheyuzhuan.shiguangschedule.data.campus.pickup.PickupCodeBoard
import com.xingheyuzhuan.shiguangschedule.data.campus.pickup.PickupCodeParser

/**
 * 快递取件：取件码直接显示在这里，身份码需要时再跳转对方 App。
 *
 * 取件码来源：
 *   1. 通知监听（菜鸟 / 拼多多 / 淘宝 / 抖音 / 京东）
 *   2. 驿站短信（用户主动开启后才申请权限）
 *   3. 剪贴板
 * 全部本地处理，不联网、不上传。
 *
 * 视觉按 Apple HIG：22sp 标题 / 17sp 正文 / 13sp 辅助，44dp 点击区，8pt 间距，
 * 只用主题色，附带无障碍语义。
 */
@Composable
internal actual fun PickupIdentityCard(modifier: Modifier) {
    val identity = rememberPickupIdentity()
    val context = LocalContext.current

    var message by remember { mutableStateOf<String?>(null) }
    var codes by remember { mutableStateOf(PickupCodeBoard.recent(3)) }
    var lastUsed by remember { mutableStateOf(PickupCodeBoard.recent(1).firstOrNull()?.platform.orEmpty()) }
    var askSmsPermission by remember { mutableStateOf(false) }
    var smsGranted by remember {
        mutableStateOf(
            context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
        )
    }

    fun refresh() {
        codes = PickupCodeBoard.recent(3)
    }

    val smsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        smsGranted = granted || context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
        message = if (smsGranted) "短信读取已开启，驿站短信到达时会自动出现取件码" else "没拿到短信权限，可以只用通知和剪贴板"
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                "快递取件",
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                if (codes.isEmpty()) "还没有取件码" else "共 ${codes.size} 个待取",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(16.dp))

            if (codes.isEmpty()) {
                EmptyPickup()
            } else {
                codes.forEachIndexed { index, entry ->
                    if (index > 0) Spacer(Modifier.height(8.dp))
                    PickupCodeCard(
                        entry = entry,
                        onCopy = {
                            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            manager?.setPrimaryClip(android.content.ClipData.newPlainText("取件码", entry.code))
                            message = "已复制 ${entry.code}"
                        },
                        onOpen = {
                            val shop = PickupShop.entries.firstOrNull { it.label == entry.platform }
                            if (shop != null && identity.open(shop)) message = null
                            else message = "打开${entry.platform}失败，可手动打开 App"
                        },
                        onDone = {
                            PickupCodeBoard.remove(entry.code)
                            refresh()
                            message = "已标记取件：${entry.code}"
                        }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // 读取方式：短信按需开启
            Text(
                "读取方式",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.BuildSchoolConfig.STORE_DISTRIBUTION) {
                    SourceButton(
                        label = if (smsGranted) "短信已开" else "开短信",
                        active = smsGranted,
                        desc = "开关驿站短信读取",
                        onClick = {
                            if (smsGranted) message = "短信读取已开启" else askSmsPermission = true
                        }
                    )
                }
                SourceButton(
                    label = "读剪贴板",
                    active = false,
                    desc = "从剪贴板读取取件码",
                    onClick = {
                        val raw = readClipboard(context)
                        val parsed = PickupCodeParser.parse(raw)
                        if (parsed == null) {
                            message = "剪贴板里没找到取件码"
                        } else {
                            PickupCodeBoard.push(
                                PickupCode(
                                    code = parsed,
                                    platform = PickupCodeParser.platformOf(raw),
                                    station = PickupCodeParser.station(raw),
                                    at = System.currentTimeMillis(),
                                )
                            )
                            refresh()
                            message = "已记录 $parsed"
                        }
                    }
                )
                SourceButton(
                    label = "通知读取",
                    active = false,
                    desc = "打开通知读取设置",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }.onFailure { message = "打不开通知读取设置，请到系统设置里手动开启" }
                    }
                )
            }

            Spacer(Modifier.height(16.dp))

            Text(
                "身份码",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val ordered = remember(lastUsed) {
                    PickupShop.entries.sortedByDescending { it.label == lastUsed }
                }
                ordered.forEach { shop ->
                    val installed = remember(shop, identity) { identity.installed(shop) }
                    SourceButton(
                        label = if (installed) shop.label else "${shop.label}·未装",
                        active = shop.label == lastUsed,
                        desc = "打开 ${shop.label} 身份码",
                        enabled = installed,
                        onClick = {
                            if (identity.open(shop)) {
                                lastUsed = shop.label
                                message = null
                            } else {
                                message = "${shop.label}唤起失败，手动打开 App 点「身份码」即可"
                            }
                        }
                    )
                }
            }

            if (identity.alipayAvailable()) {
                TextButton(
                    modifier = Modifier.heightIn(min = 44.dp),
                    onClick = {
                        if (identity.openAlipay()) message = "已在支付宝打开，搜「菜鸟」进身份码"
                        else message = "支付宝唤起失败"
                    }
                ) { Text("用支付宝打开", fontSize = 15.sp) }
            }

            message?.let {
                Spacer(Modifier.height(8.dp))
                Text(
                    it,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (askSmsPermission) {
            AlertDialog(
                onDismissRequest = { askSmsPermission = false },
                title = { Text("为什么需要读短信", fontSize = 20.sp) },
                text = {
                    Text(
                        "驿站会用短信发取件码。授权后，只有含「取件码 / 驿站 / 出库码」这类关键词的短信会被识别，" +
                            "把码提取出来显示在这一页。\n\n" +
                            "其它短信一律不读取、不保存；所有数据只存在本机，不联网、不上传，随时可以关掉。",
                        fontSize = 15.sp
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        askSmsPermission = false
                        smsLauncher.launch(Manifest.permission.RECEIVE_SMS)
                    }) { Text("允许读取", fontSize = 17.sp) }
                },
                dismissButton = {
                    TextButton(onClick = { askSmsPermission = false }) { Text("不用短信", fontSize = 17.sp) }
                }
            )
        }
    }
}

private fun readClipboard(context: Context): String? {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    val clip = manager?.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}

/** 空状态：说清下一步。 */
@Composable
private fun EmptyPickup() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                RoundedCornerShape(12.dp)
            )
            .padding(16.dp)
    ) {
        Text("📦", fontSize = 24.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            "开启下面的读取方式后，驿站短信和快递 App 的推送会自动出现在这里。",
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** 一条取件码：大号码 + 来源 + 三个动作。 */
@Composable
private fun PickupCodeCard(
    entry: PickupCode,
    onCopy: () -> Unit,
    onOpen: () -> Unit,
    onDone: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { contentDescription = "${entry.code}，${entry.platform}，待取" }
    ) {
        Text(
            entry.code,
            fontSize = 28.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            buildString {
                append(entry.platform)
                if (entry.station.isNotBlank()) append(" · ").append(entry.station)
                if (entry.at > 0) {
                    val minutes = ((System.currentTimeMillis() - entry.at) / 60000).coerceAtLeast(0)
                    append(" · ")
                    append(if (minutes < 60) "${minutes}分钟前" else "${minutes / 60}小时前")
                }
            },
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(
                modifier = Modifier.heightIn(min = 44.dp),
                onClick = onCopy
            ) { Text("复制", fontSize = 15.sp) }
            TextButton(
                modifier = Modifier.heightIn(min = 44.dp),
                onClick = onDone
            ) { Text("已取", fontSize = 15.sp) }
            TextButton(
                modifier = Modifier.heightIn(min = 44.dp),
                onClick = onOpen
            ) { Text("打开", fontSize = 15.sp) }
        }
    }
}

/** 读取方式/平台按钮：44dp 热区，选中态用主色。 */
@Composable
private fun SourceButton(
    label: String,
    active: Boolean,
    desc: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    TextButton(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .semantics { contentDescription = desc },
        enabled = enabled,
        onClick = onClick
    ) {
        Text(
            label,
            fontSize = 15.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (enabled) {
                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            }
        )
    }
}
