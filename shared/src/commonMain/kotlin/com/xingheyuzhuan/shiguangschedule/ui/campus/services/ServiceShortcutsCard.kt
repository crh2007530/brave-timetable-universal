package com.xingheyuzhuan.shiguangschedule.ui.campus.services

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.data.campus.device.rememberCampusCredentialStore
import com.xingheyuzhuan.shiguangschedule.ui.campus.diagnostic.CampusUiTestTags
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.CampusSchoolProfile
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.CampusSchoolProfileStore
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.SchoolConfigBundle
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.applySchoolConfigBundle
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.collectCurrentSchoolBundle
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.normalizeSchoolUrl
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.parseSchoolConfigBundle
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.saveTimeSlotsToActiveTable
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.serializeSchoolConfigBundle
import kotlinx.coroutines.launch

internal const val KEY_CUSTOM_SERVICES = "_custom_services"
internal const val KEY_HIDDEN_IDS = "_hidden_ids"

internal fun serviceStoreKey(school: CampusSchoolProfile): String =
    if (school.isCustom) {
        "quicklinks_custom_${school.jwxtUrl.trim().lowercase().hashCode().toUInt().toString(16)}"
    } else {
        "quicklinks_${school.id}"
    }

/**
 * 通用常用服务宫格：
 *   - 随当前学校配置自动适配，长按可修改网址 / 隐藏不用的默认项 / 删除自定义项；
 *   - 支持点「+ 定制」手动添加本校特有服务（如请销假、体测预约、第二课堂），
 *     或一键粘贴豆包根据本校教务/办事大厅生成的服务 JSON，并可导出分享给同校同学。
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ServiceShortcutsCard(
    school: CampusSchoolProfile? = null,
    onOpenFreeRoom: (() -> Unit)? = null,
) {
    val store = rememberCampusCredentialStore()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val schoolRevision = CampusSchoolProfileStore.revision.intValue
    val activeSchool = school ?: remember(schoolRevision) { CampusSchoolProfileStore.load(store) }
    val storeKey = serviceStoreKey(activeSchool)

    var savedMap by remember(storeKey, schoolRevision) { mutableStateOf(store.read(storeKey)) }

    val hiddenIds = remember(savedMap) {
        savedMap[KEY_HIDDEN_IDS]
            .orEmpty()
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    val userCustomServices = remember(savedMap) {
        parseCustomServicesJson(savedMap[KEY_CUSTOM_SERVICES].orEmpty())
    }

    val shortcuts = remember(activeSchool, savedMap, hiddenIds, userCustomServices) {
        val baseList = shortcutsForSchool(activeSchool)
            .filter { it.id !in hiddenIds }
            .map { item ->
                val customUrl = savedMap[item.id]
                if (customUrl.isNullOrBlank()) item else item.copy(url = customUrl)
            }
        val existingIds = baseList.map { it.id }.toSet()
        val extraList = userCustomServices.filter { it.id !in existingIds }
        baseList + extraList
    }

    fun persist(updates: Map<String, String>) {
        store.write(storeKey, updates)
        savedMap = savedMap + updates
    }

    val launchApp = com.xingheyuzhuan.shiguangschedule.ui.campus.rememberCampusAppLauncher()
    var opening by remember { mutableStateOf<ServiceShortcut?>(null) }
    var showLocalFreeRoom by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ServiceShortcut?>(null) }
    var draftName by remember { mutableStateOf("") }
    var draftEmoji by remember { mutableStateOf("🔗") }
    var draftUrl by remember { mutableStateOf("") }
    var showCustomizeDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.testTag(CampusUiTestTags.SHORTCUTS_CARD),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("常用服务", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "　长按编辑/隐藏",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
            Spacer(Modifier.weight(1f))
            Surface(
                onClick = { showCustomizeDialog = true },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            ) {
                Text(
                    "+ 定制",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
        Text(
            "当前学校：${activeSchool.name}，可按本校功能自由增删",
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
                                draftName = item.name
                                draftEmoji = item.emoji
                                draftUrl = ""
                            } else {
                                opening = item
                            }
                        },
                        onLongClick = {
                            editing = item
                            draftName = item.name
                            draftEmoji = item.emoji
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
            Surface(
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
        val isUserAdded = userCustomServices.any { it.id == item.id }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (isUserAdded) "编辑「${item.name}」" else "设置「${item.name}」") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isUserAdded) {
                        OutlinedTextField(
                            value = draftName,
                            onValueChange = { draftName = it.take(12) },
                            label = { Text("服务名称（2-6字）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        IconPickerRow(
                            selectedEmoji = draftEmoji,
                            onSelect = { draftEmoji = it }
                        )
                    } else {
                        Text(
                            "填写 ${activeSchool.name} 对应的系统网址；留空则恢复默认。如果本校没有此功能，可直接隐藏。",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    OutlinedTextField(
                        value = draftUrl,
                        onValueChange = { draftUrl = it },
                        label = { Text("https://…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cleanUrl = normalizeSchoolUrl(draftUrl)
                    if (isUserAdded) {
                        val safeName = draftName.trim().ifBlank { item.name }
                        if (cleanUrl.isNotBlank()) {
                            val updated = userCustomServices.map {
                                if (it.id == item.id) it.copy(name = safeName, emoji = draftEmoji, url = cleanUrl) else it
                            }
                            persist(mapOf(KEY_CUSTOM_SERVICES to serializeCustomServicesJson(updated)))
                        }
                    } else {
                        persist(mapOf(item.id to cleanUrl))
                    }
                    editing = null
                }) { Text("保存") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (isUserAdded) {
                        TextButton(onClick = {
                            val updated = userCustomServices.filterNot { it.id == item.id }
                            persist(mapOf(KEY_CUSTOM_SERVICES to serializeCustomServicesJson(updated)))
                            editing = null
                        }) { Text("删除", color = MaterialTheme.colorScheme.error) }
                    } else if (item.id != "jwxt") {
                        TextButton(onClick = {
                            val nextHidden = (hiddenIds + item.id).joinToString(",")
                            persist(mapOf(KEY_HIDDEN_IDS to nextHidden))
                            editing = null
                        }) { Text("隐藏此项", color = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(onClick = { editing = null }) { Text("取消") }
                }
            }
        )
    }

    if (showCustomizeDialog) {
        CustomizeServicesDialog(
            schoolName = activeSchool.name,
            existingCustom = userCustomServices,
            hasHiddenOrCustom = hiddenIds.isNotEmpty() || userCustomServices.isNotEmpty(),
            onCopyPrompt = {
                clipboard.setText(AnnotatedString(DOUBAO_SERVICES_PROMPT))
            },
            onCopyShareJson = {
                scope.launch {
                    val bundle = collectCurrentSchoolBundle(store, activeSchool)
                    clipboard.setText(AnnotatedString(serializeSchoolConfigBundle(bundle)))
                }
            },
            onImportBundle = { bundle ->
                scope.launch {
                    applySchoolConfigBundle(
                        store = store,
                        bundle = bundle,
                        applyTimeSlots = { slots -> saveTimeSlotsToActiveTable(slots) }
                    )
                    savedMap = store.read(serviceStoreKey(bundle.school))
                    showCustomizeDialog = false
                }
            },
            onAddManual = { title, emoji, url ->
                val newItem = ServiceShortcut(
                    id = "c_${kotlin.time.Clock.System.now().toEpochMilliseconds()}",
                    name = title,
                    url = url,
                    emoji = emoji,
                    isCustom = true,
                )
                val updated = (userCustomServices + newItem).takeLast(16)
                persist(mapOf(KEY_CUSTOM_SERVICES to serializeCustomServicesJson(updated)))
                showCustomizeDialog = false
            },
            onImportParsed = { parsed, replaceExisting ->
                val merged = if (replaceExisting) {
                    parsed.take(16)
                } else {
                    val existingKeys = userCustomServices.map { "${it.name}|${it.url}" }.toSet()
                    (userCustomServices + parsed.filterNot { "${it.name}|${it.url}" in existingKeys }).take(16)
                }
                persist(mapOf(KEY_CUSTOM_SERVICES to serializeCustomServicesJson(merged)))
                showCustomizeDialog = false
            },
            onResetDefaults = {
                persist(mapOf(KEY_HIDDEN_IDS to "", KEY_CUSTOM_SERVICES to ""))
                showCustomizeDialog = false
            },
            onDismiss = { showCustomizeDialog = false },
        )
    }
}

@Composable
private fun CustomizeServicesDialog(
    schoolName: String,
    existingCustom: List<ServiceShortcut>,
    hasHiddenOrCustom: Boolean,
    onCopyPrompt: () -> Unit,
    onCopyShareJson: () -> Unit,
    onImportBundle: (SchoolConfigBundle) -> Unit,
    onAddManual: (title: String, emoji: String, url: String) -> Unit,
    onImportParsed: (parsed: List<ServiceShortcut>, replaceExisting: Boolean) -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by remember { mutableStateOf(0) } // 0 = 手动添加, 1 = 豆包/JSON 导入
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var manualIconPicked by remember { mutableStateOf(false) }
    var selectedEmoji by remember { mutableStateOf("📝") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var jsonInput by remember { mutableStateOf("") }
    var tipMsg by remember { mutableStateOf<String?>(null) }
    val bundlePreview = remember(jsonInput) { parseSchoolConfigBundle(jsonInput) }
    val parsedPreview = remember(jsonInput, bundlePreview) {
        if (bundlePreview != null) emptyList() else parseCustomServicesJson(jsonInput)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("定制 $schoolName 服务图标") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mode == 0,
                        onClick = { mode = 0; errorMsg = null },
                        label = { Text("手动添加") }
                    )
                    FilterChip(
                        selected = mode == 1,
                        onClick = { mode = 1; errorMsg = null },
                        label = { Text("豆包 / JSON 导入") }
                    )
                }

                if (mode == 0) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { next ->
                            title = next.take(12)
                            if (!manualIconPicked && title.isNotBlank()) {
                                selectedEmoji = CampusServiceIcons.resolve(null, title)
                            }
                            errorMsg = null
                        },
                        label = { Text("功能名称（如：请销假、体测预约）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it; errorMsg = null },
                        label = { Text("对应网址（https://…）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("选择图标（已自动匹配，可点选更换）", style = MaterialTheme.typography.labelSmall)
                    IconPickerRow(
                        selectedEmoji = selectedEmoji,
                        onSelect = {
                            selectedEmoji = it
                            manualIconPicked = true
                        }
                    )
                    errorMsg?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    Text(
                        "把本校教务/办事大厅网址或截图发给豆包，粘贴它返回的 JSON 即可自动生成本校专属图标。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                onCopyPrompt()
                                tipMsg = "已复制豆包提示词！发给豆包后再把回复粘到下方。"
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) { Text("复制豆包提示词", fontSize = 12.sp) }
                        OutlinedButton(
                            onClick = {
                                onCopyShareJson()
                                tipMsg = "已复制整套本校配置（含学校网址、常用服务和作息时间），发群给同学一键导入！"
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) { Text("分享整套本校配置", fontSize = 12.sp) }
                    }
                    tipMsg?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    OutlinedTextField(
                        value = jsonInput,
                        onValueChange = { jsonInput = it; errorMsg = null },
                        label = { Text("粘贴整套本校配置或豆包服务 JSON") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (jsonInput.isNotBlank()) {
                        if (bundlePreview != null) {
                            Text(
                                "已识别整套本校配置：${bundlePreview.school.name}（教务 ${bundlePreview.school.jwxtUrl}，${bundlePreview.services.size} 项服务，${bundlePreview.timeSlots.size} 节作息）",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else if (parsedPreview.isNotEmpty()) {
                            val previewText = parsedPreview.take(5).joinToString("、") { "${it.emoji}${it.name}" }
                            Text(
                                "已识别 ${parsedPreview.size} 项：$previewText" +
                                    if (parsedPreview.size > 5) "…" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Text(
                                "未识别到有效配置（需包含本校配置或名称+http/https网址）",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                if (hasHiddenOrCustom) {
                    TextButton(
                        onClick = onResetDefaults,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                    ) {
                        Text("恢复默认宫格（显示已隐藏项）", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            if (mode == 0) {
                Button(onClick = {
                    val cleanTitle = title.trim()
                    val cleanUrl = normalizeSchoolUrl(url)
                    when {
                        cleanTitle.isBlank() -> errorMsg = "请先填写功能名称（如：请销假）"
                        cleanUrl.isBlank() -> errorMsg = "请填写有效的 http:// 或 https:// 网址"
                        else -> onAddManual(cleanTitle, selectedEmoji, cleanUrl)
                    }
                }) { Text("添加") }
            } else if (bundlePreview != null) {
                Button(
                    onClick = { onImportBundle(bundlePreview) }
                ) { Text("确认导入本校配置") }
            } else {
                Button(
                    enabled = parsedPreview.isNotEmpty(),
                    onClick = { onImportParsed(parsedPreview, existingCustom.isEmpty()) }
                ) { Text("导入 ${parsedPreview.size} 项") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

@Composable
private fun IconPickerRow(
    selectedEmoji: String,
    onSelect: (String) -> Unit,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(CampusServiceIcons.ALL, key = { it.key }) { opt ->
            val picked = opt.emoji == selectedEmoji
            Surface(
                onClick = { onSelect(opt.emoji) },
                shape = RoundedCornerShape(10.dp),
                color = if (picked) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(opt.emoji, fontSize = 17.sp)
                    Text(
                        opt.label,
                        fontSize = 9.sp,
                        color = if (picked) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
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
        modifier = modifier.height(84.dp),
        shape = RoundedCornerShape(14.dp),
        color = if (configured) MaterialTheme.colorScheme.surfaceContainerHigh
        else MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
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
            Spacer(Modifier.height(4.dp))
            Text(
                item.name,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                color = if (configured) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.outline
            )
            if (!configured) {
                Text("待设置", fontSize = 8.sp, color = MaterialTheme.colorScheme.outline)
            }
        }
    }
}
