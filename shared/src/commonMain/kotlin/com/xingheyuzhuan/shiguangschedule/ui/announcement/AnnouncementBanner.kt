package com.xingheyuzhuan.shiguangschedule.ui.announcement

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.data.announcement.AnnouncementClient
import com.xingheyuzhuan.shiguangschedule.data.announcement.CampusAnnouncement
import com.xingheyuzhuan.shiguangschedule.data.campus.device.rememberCampusCredentialStore
import com.xingheyuzhuan.shiguangschedule.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.launch

private const val PREF_NAMESPACE = "announcement.dismissed"

/**
 * 首页奶油 INS 公告横幅：
 * - 自动从服务器拉取 announcement.json
 * - 没公告或已全部关闭时不占任何高度
 * - 点击横幅可展开查看完整公告弹窗 & 可选外链跳转
 */
@Composable
internal fun TodayAnnouncementBanner(
    modifier: Modifier = Modifier,
) {
    val store = rememberCampusCredentialStore()
    var announcements by remember { mutableStateOf<List<CampusAnnouncement>>(emptyList()) }
    var dismissedIds by remember {
        mutableStateOf(store.read(PREF_NAMESPACE).keys.toSet())
    }
    var detailTarget by remember { mutableStateOf<CampusAnnouncement?>(null) }

    LaunchedEffect(Unit) {
        val client = io.ktor.client.HttpClient(io.ktor.client.engine.okhttp.OkHttp)
        announcements = runCatching { AnnouncementClient.fetch(client) }.getOrDefault(emptyList())
        runCatching { client.close() }
    }

    val visible = remember(announcements, dismissedIds) {
        announcements.firstOrNull { ann -> ann.pinned || ann.id !in dismissedIds }
    }

    if (visible != null) {
        val isDark = LocalIsDarkTheme.current
        val colors = MaterialTheme.colorScheme
        val accentBg = when {
            visible.isUrgent -> if (isDark) Color(0xFF3B2422) else Color(0xFFFBF0EC)
            visible.isWarn -> if (isDark) Color(0xFF382F21) else Color(0xFFFAF3E4)
            else -> colors.surface
        }
        val badgeBg = when {
            visible.isUrgent -> if (isDark) Color(0xFF6E3530) else Color(0xFFEBD2CA)
            visible.isWarn -> if (isDark) Color(0xFF5D4B2D) else Color(0xFFEFE1C2)
            else -> colors.primaryContainer
        }
        val badgeFg = when {
            visible.isUrgent -> if (isDark) Color(0xFFFFD8D2) else Color(0xFF7A2D24)
            visible.isWarn -> if (isDark) Color(0xFFF8E5BD) else Color(0xFF6B4E16)
            else -> colors.onPrimaryContainer
        }
        val badgeLabel = when {
            visible.isUrgent -> "重要"
            visible.isWarn -> "提醒"
            visible.pinned -> "置顶"
            else -> "公告"
        }

        Surface(
            onClick = { detailTarget = visible },
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = accentBg,
            border = BorderStroke(0.85.dp, colors.outlineVariant.copy(alpha = 0.78f)),
            shadowElevation = 0.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(badgeBg)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = badgeLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeFg
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = visible.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (visible.content.isNotBlank()) {
                        Text(
                            text = visible.content.replace("\n", " "),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!visible.pinned) {
                    Text(
                        text = "×",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.outline,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                store.write(PREF_NAMESPACE, mapOf(visible.id to "1"))
                                dismissedIds = dismissedIds + visible.id
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }

    detailTarget?.let { ann ->
        AnnouncementDetailDialog(
            announcement = ann,
            onDismiss = { detailTarget = null },
            onMarkRead = if (!ann.pinned) {
                {
                    store.write(PREF_NAMESPACE, mapOf(ann.id to "1"))
                    dismissedIds = dismissedIds + ann.id
                    detailTarget = null
                }
            } else null
        )
    }
}

@Composable
internal fun AnnouncementDetailDialog(
    announcement: CampusAnnouncement,
    onDismiss: () -> Unit,
    onMarkRead: (() -> Unit)? = null,
) {
    val uriHandler = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(24.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = announcement.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                if (announcement.date.isNotBlank()) {
                    Text(
                        text = announcement.date,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.outline
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = announcement.content.ifBlank { announcement.title },
                    style = MaterialTheme.typography.bodyMedium,
                    lineHeight = 22.sp,
                    color = colors.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (announcement.actionUrl.isNotBlank()) {
                    Button(
                        onClick = {
                            runCatching { uriHandler.openUri(announcement.actionUrl) }
                            onDismiss()
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(announcement.actionText.ifBlank { "查看详情" }, fontSize = 13.sp)
                    }
                }
                TextButton(onClick = onMarkRead ?: onDismiss) {
                    Text(if (onMarkRead != null) "知道了" else "关闭")
                }
            }
        }
    )
}

/**
 * 「我的」页面可随时打开的公告中心弹窗，支持查看全部历史/在线公告并手动刷新。
 */
@Composable
internal fun AnnouncementCenterDialog(
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme
    var loading by remember { mutableStateOf(true) }
    var list by remember { mutableStateOf<List<CampusAnnouncement>>(emptyList()) }

    fun reload(force: Boolean) {
        scope.launch {
            loading = true
            val client = io.ktor.client.HttpClient(io.ktor.client.engine.okhttp.OkHttp)
            list = runCatching { AnnouncementClient.fetch(client, forceRefresh = force) }
                .getOrDefault(emptyList())
            runCatching { client.close() }
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload(force = false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(24.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "校园公告",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = { reload(force = true) }) {
                    Text(if (loading) "刷新中…" else "刷新", fontSize = 13.sp)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (loading && list.isEmpty()) {
                    Text(
                        "正在获取最新公告…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                } else if (list.isEmpty()) {
                    Text(
                        "暂无新公告，祝学习生活愉快。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                } else {
                    list.forEach { ann ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surfaceContainerLow,
                            border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.7f))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = ann.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (ann.date.isNotBlank()) {
                                        Text(
                                            text = ann.date,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.outline
                                        )
                                    }
                                }
                                if (ann.content.isNotBlank()) {
                                    Text(
                                        text = ann.content,
                                        style = MaterialTheme.typography.bodySmall,
                                        lineHeight = 19.sp,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                                if (ann.actionUrl.isNotBlank()) {
                                    Text(
                                        text = "${ann.actionText.ifBlank { "查看详情" }} →",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.primary,
                                        modifier = Modifier
                                            .clickable {
                                                runCatching { uriHandler.openUri(ann.actionUrl) }
                                            }
                                            .padding(top = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}
