package com.xingheyuzhuan.shiguangschedule.ui.campus.services

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.data.campus.device.rememberCampusCredentialStore
import com.xingheyuzhuan.shiguangschedule.ui.campus.diagnostic.CampusUiTestTags
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.CampusSchoolProfile
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.CampusSchoolProfileStore
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.normalizeSchoolUrl

/**
 * 通用常用服务宫格：随当前学校配置自动适配，任意磁贴均可长按修改网址。
 *
 * 已移除所有特定高校专属的电费/水控入口，保持全国高校通用。
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ServiceShortcutsCard(
    school: CampusSchoolProfile? = null,
    onOpenFreeRoom: (() -> Unit)? = null,
) {
    val store = rememberCampusCredentialStore()
    val activeSchool = school ?: remember { CampusSchoolProfileStore.load(store) }
    val storeKey = if (activeSchool.isCustom) {
        "quicklinks_custom_${activeSchool.jwxtUrl.trim().lowercase().hashCode().toUInt().toString(16)}"
    } else {
        "quicklinks_${activeSchool.id}"
    }

    var customOverrides by remember(storeKey) { mutableStateOf(store.read(storeKey)) }
    val shortcuts = remember(activeSchool, customOverrides) {
        shortcutsForSchool(activeSchool).map { item ->
            val custom = customOverrides[item.id]
            if (custom.isNullOrBlank()) item else item.copy(url = custom)
        }
    }

    val launchApp = com.xingheyuzhuan.shiguangschedule.ui.campus.rememberCampusAppLauncher()
    var opening by remember { mutableStateOf<ServiceShortcut?>(null) }
    var showLocalFreeRoom by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ServiceShortcut?>(null) }
    var draftUrl by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.testTag(CampusUiTestTags.SHORTCUTS_CARD),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("常用服务", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "　长按可改本校网址",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }
        Text(
            "当前学校：${activeSchool.name}，可在上方切换学校",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        shortcuts.chunked(4).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { item ->
                    ServiceTile(
                        item = item,
                        modifier = Modifier.weight(1f).testTag(CampusUiTestTags.shortcut(item.id)),
                        onClick = {
                            val pkg = item.packageName
                            if (item.id == "free") {
                                if (onOpenFreeRoom != null) onOpenFreeRoom() else showLocalFreeRoom = true
                            } else if (pkg != null && launchApp(listOf(pkg))) {
                                // 已拉起对应 App
                            } else if (item.url.isBlank()) {
                                editing = item
                                draftUrl = ""
                            } else {
                                opening = item
                            }
                        },
                        onLongClick = {
                            editing = item
                            draftUrl = item.url
                        }
                    )
                }
                repeat(4 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }

    if (showLocalFreeRoom) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showLocalFreeRoom = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            androidx.compose.material3.Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.FreeRoomScreen()
                    TextButton(
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                        onClick = { showLocalFreeRoom = false }
                    ) { Text("关闭") }
                }
            }
        }
    }

    opening?.let { item ->
        ServiceWebViewDialog(
            title = item.name,
            url = item.url,
            onDismiss = { opening = null }
        )
    }

    editing?.let { item ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("设置「${item.name}」网址") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "填写 ${activeSchool.name} 对应的系统网址；留空则恢复默认。",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = draftUrl,
                        onValueChange = { draftUrl = it },
                        label = { Text("https://…") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val url = normalizeSchoolUrl(draftUrl)
                    store.write(storeKey, mapOf(item.id to url))
                    customOverrides = customOverrides + (item.id to url)
                    editing = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) { Text("取消") }
            }
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ServiceTile(
    item: ServiceShortcut,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val configured = item.id == "free" || item.url.isNotBlank() || item.packageName != null
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (configured) MaterialTheme.colorScheme.surfaceContainerHigh
        else MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(vertical = 10.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(
                        if (configured) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.10f),
                        RoundedCornerShape(10.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(item.emoji, fontSize = 17.sp)
            }
            Text(
                item.name,
                fontSize = 10.sp,
                maxLines = 2,
                color = if (configured) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.outline
            )
            if (!configured) {
                Text("待设置", fontSize = 8.sp, color = MaterialTheme.colorScheme.outline)
            }
        }
    }
}
