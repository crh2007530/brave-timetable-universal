package com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.data.campus.device.rememberCampusCredentialStore
import com.xingheyuzhuan.shiguangschedule.data.repository.SchoolRepository
import org.koin.mp.KoinPlatform
import school_index.AdapterCategory
import school_index.School

/**
 * 通用学校配置弹窗：
 *   1. 支持一键选择预置高校
 *   2. 支持直接搜索内置 500+ 所高校离线教务索引，点选即自动带出真实教务网址
 *   3. 也支持任意高校手动自定义教务地址（自动识别新正方 / 树维 / 强智 / 通用网页）
 */
@Composable
internal fun SchoolProfilePickerDialog(
    current: CampusSchoolProfile,
    onSelect: (CampusSchoolProfile) -> Unit,
    onDismiss: () -> Unit,
) {
    val store = rememberCampusCredentialStore()
    var showCustomForm by remember { mutableStateOf(current.isCustom) }
    var showBundleDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(if (current.isCustom) current.name else "") }
    var jwxtUrl by remember { mutableStateOf(if (current.isCustom) current.jwxtUrl else "") }
    var freeRoomUrl by remember { mutableStateOf(if (current.isCustom) current.freeRoomUrl else "") }
    var portalUrl by remember { mutableStateOf(if (current.isCustom) current.portalUrl else "") }
    var engine by remember { mutableStateOf(if (current.isCustom) current.engine else AcademicEngine.AUTO) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val offlineSchools by produceState<List<School>>(emptyList()) {
        value = runCatching {
            KoinPlatform.getKoin().get<SchoolRepository>().getSchools()
        }.getOrDefault(emptyList())
    }

    val matchedFromIndex = remember(searchQuery, offlineSchools) {
        val q = searchQuery.trim()
        if (q.isEmpty()) emptyList()
        else {
            val presetNames = PresetSchools.ALL.map { it.name }.toSet()
            offlineSchools
                .asSequence()
                .filter { s ->
                    s.name !in presetNames &&
                        (s.name.contains(q, ignoreCase = true) || s.initial.equals(q, ignoreCase = true))
                }
                .mapNotNull { s -> schoolToProfile(s) }
                .take(15)
                .toList()
        }
    }

    val matchedPresets = remember(searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) PresetSchools.ALL
        else PresetSchools.ALL.filter { it.name.contains(q, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (showCustomForm) "自定义学校教务" else "选择我的学校",
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!showCustomForm) {
                    Text(
                        "搜学校名可直接从内置 500+ 高校库带出教务网址；切换后空教室、考试和常用服务会自动联动。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("搜索学校名（如：南昌、武汉、中医药…）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    matchedPresets.forEach { preset ->
                        val active = !current.isCustom && current.id == preset.id
                        SchoolOptionCard(
                            profile = preset,
                            active = active,
                            onClick = { onSelect(preset) }
                        )
                    }

                    if (matchedFromIndex.isNotEmpty()) {
                        Text(
                            "从内置高校库匹配（${matchedFromIndex.size}）",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        matchedFromIndex.forEach { prof ->
                            SchoolOptionCard(
                                profile = prof,
                                active = current.jwxtUrl == prof.jwxtUrl,
                                onClick = { onSelect(prof) }
                            )
                        }
                    } else if (searchQuery.isNotBlank() && matchedPresets.isEmpty()) {
                        Text(
                            "内置库暂未找到「$searchQuery」，点下方添加并填入你校教务网址即可（或在浏览器里直接搜）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    Surface(
                        onClick = { showBundleDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                "📦 一键导入 / 分享整套本校配置",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                "粘贴同校同学分享的配置，一次同步教务网址、常用服务和节次作息",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            if (searchQuery.isNotBlank() && name.isBlank()) name = searchQuery.trim()
                            showCustomForm = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                "➕ 添加其他学校（全国高校通用）",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "只需填本校教务网址，自动识别新正方 / 树维 / 强智 / 网页模式",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Text(
                        "粘贴你们学校的教务登录网址（例如 https://jwxt.xxx.edu.cn/jwglxt），引擎默认选「自动识别」即可。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("学校名称") },
                        placeholder = { Text("例如：南昌大学") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = jwxtUrl,
                        onValueChange = {
                            jwxtUrl = it
                            errorMsg = null
                        },
                        label = { Text("教务系统网址（必填）") },
                        placeholder = { Text("https://jwxt.xxx.edu.cn/jwglxt") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = freeRoomUrl,
                        onValueChange = { freeRoomUrl = it },
                        label = { Text("空教室页网址（可选，留空自动推导）") },
                        placeholder = { Text("也可登录后在网页里一键收藏") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = portalUrl,
                        onValueChange = { portalUrl = it },
                        label = { Text("一网通办 / 信息门户网址（可选）") },
                        placeholder = { Text("https://ehall.xxx.edu.cn") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        "教务内核（当前：${engine.label}）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AcademicEngine.entries.forEach { item ->
                            val selected = item == engine
                            TextButton(
                                onClick = { engine = item },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    (if (selected) "● " else "○ ") + item.label,
                                    modifier = Modifier.fillMaxWidth(),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }

                    if (errorMsg != null) {
                        Text(
                            errorMsg!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (showCustomForm) {
                Button(onClick = {
                    val cleanJwxt = normalizeSchoolUrl(jwxtUrl)
                    if (cleanJwxt.isBlank()) {
                        errorMsg = "请输入有效的 HTTP 或 HTTPS 教务网址"
                        return@Button
                    }
                    val cleanFreeRoom = normalizeSchoolUrl(freeRoomUrl)
                    val cleanPortal = normalizeSchoolUrl(portalUrl)
                    if ((freeRoomUrl.isNotBlank() && cleanFreeRoom.isEmpty()) ||
                        (portalUrl.isNotBlank() && cleanPortal.isEmpty())
                    ) {
                        errorMsg = "空教室或信息门户网址格式不正确"
                        return@Button
                    }
                    onSelect(
                        CampusSchoolProfile(
                            id = "custom",
                            name = name.trim().ifBlank { "我的学校" },
                            jwxtUrl = cleanJwxt,
                            freeRoomUrl = cleanFreeRoom,
                            portalUrl = cleanPortal,
                            engine = engine,
                            isCustom = true,
                        )
                    )
                }) { Text("保存并使用") }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (showCustomForm) {
                    TextButton(onClick = { showCustomForm = false }) { Text("搜高校库") }
                }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        }
    )

    if (showBundleDialog) {
        SchoolBundleShareDialog(
            store = store,
            currentSchool = current,
            onApplied = { appliedSchool ->
                showBundleDialog = false
                onSelect(appliedSchool)
            },
            onDismiss = { showBundleDialog = false },
        )
    }
}

@Composable
private fun SchoolOptionCard(
    profile: CampusSchoolProfile,
    active: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = if (active) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    profile.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    "${profile.engine.label} · ${extractOrigin(profile.jwxtUrl)}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (active) {
                Text(
                    "当前",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

private fun schoolToProfile(school: School): CampusSchoolProfile? {
    val adapter = school.adapters.firstOrNull {
        (it.category == AdapterCategory.BACHELOR_AND_ASSOCIATE ||
            it.category == AdapterCategory.POSTGRADUATE) &&
            !it.import_url.isNullOrBlank()
    } ?: return null
    val cleanUrl = normalizeSchoolUrl(adapter.import_url.orEmpty())
    if (cleanUrl.isBlank()) return null
    return CampusSchoolProfile(
        id = "idx_${school.id.lowercase()}",
        name = school.name,
        jwxtUrl = cleanUrl,
        engine = detectAcademicEngine(cleanUrl, AcademicEngine.AUTO),
        isCustom = true,
    )
}
