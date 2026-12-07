package com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.data.campus.device.CampusCredentialStore
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeSlot
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeTable
import com.xingheyuzhuan.shiguangschedule.data.repository.AppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.TimeScheduleRepository
import com.xingheyuzhuan.shiguangschedule.ui.campus.services.KEY_CUSTOM_SERVICES
import com.xingheyuzhuan.shiguangschedule.ui.campus.services.KEY_HIDDEN_IDS
import com.xingheyuzhuan.shiguangschedule.ui.campus.services.ServiceShortcut
import com.xingheyuzhuan.shiguangschedule.ui.campus.services.parseCustomServicesJson
import com.xingheyuzhuan.shiguangschedule.ui.campus.services.serializeCustomServicesJson
import com.xingheyuzhuan.shiguangschedule.ui.campus.services.serviceStoreKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import org.koin.mp.KoinPlatform
import kotlin.time.Clock

private const val BUNDLE_TYPE = "brave_school_bundle"
private const val BUNDLE_MAX_CHARS = 80_000
private val HH_MM_PATTERN = Regex("""^([01]\d|2[0-3]):([0-5]\d)$""")
private val HIDEABLE_BUILTIN_IDS = setOf("free", "ehall", "lib", "score", "card", "net", "cpdaily")

/** 可分享的作息节次项（不含本地课表 ID，确保跨设备通用）。 */
internal data class BundleTimeSlot(
    val number: Int,
    val startTime: String,
    val endTime: String,
    val alias: String? = null,
)

/** 整套本校配置包：学校基础信息 + 常用服务宫格 + 隐藏项 + 节次作息。 */
internal data class SchoolConfigBundle(
    val school: CampusSchoolProfile,
    val services: List<ServiceShortcut> = emptyList(),
    val hiddenServiceIds: Set<String> = emptySet(),
    val timeSlots: List<BundleTimeSlot> = emptyList(),
)

/** 解析同学或豆包分享的整套本校配置 JSON（支持纯 JSON、```json 代码块及前后中文说明）。 */
internal fun parseSchoolConfigBundle(raw: String): SchoolConfigBundle? {
    if (raw.isBlank() || raw.length > BUNDLE_MAX_CHARS) return null
    val payload = extractBundleJsonObject(raw) ?: return null
    val root = runCatching { Json.parseToJsonElement(payload) }.getOrNull() as? JsonObject ?: return null

    val schoolObj = (root["school"] as? JsonObject) ?: root
    val name = schoolObj.str("schoolName", "name", "学校名称", "学校").take(40)
    val rawJwxt = schoolObj.str("jwxtUrl", "academicUrl", "教务网址", "教务地址")
    val cleanJwxt = normalizeSchoolUrl(rawJwxt)
    if (name.isBlank() || cleanJwxt.isBlank()) return null

    val cleanFreeRoom = normalizeSchoolUrl(schoolObj.str("freeRoomUrl", "空教室网址"))
    val cleanPortal = normalizeSchoolUrl(schoolObj.str("portalUrl", "门户网址"))
    val cleanLibrary = normalizeSchoolUrl(schoolObj.str("libraryUrl", "图书馆网址"))
    val engine = AcademicEngine.fromId(schoolObj.str("engine", "教务内核").ifBlank { "auto" })

    val rawId = schoolObj.str("id").lowercase().replace(Regex("[^a-z0-9_]"), "")
    val safeId = rawId.ifBlank { "bundle_${cleanJwxt.lowercase().hashCode().toUInt().toString(16)}" }.take(32)
    val profile = CampusSchoolProfile(
        id = safeId,
        name = name,
        jwxtUrl = cleanJwxt,
        freeRoomUrl = cleanFreeRoom,
        portalUrl = cleanPortal,
        libraryUrl = cleanLibrary,
        engine = engine,
        isCustom = true,
    )

    val servicesElement = root["services"] ?: root["shortcuts"]
    val services = if (servicesElement is JsonArray) {
        parseCustomServicesJson(servicesElement.toString())
    } else {
        emptyList()
    }

    val hiddenIds = (root["hiddenServiceIds"] as? JsonArray)
        ?.mapNotNull { (it as? JsonPrimitive)?.content?.trim() }
        ?.filter { it in HIDEABLE_BUILTIN_IDS }
        ?.toSet()
        .orEmpty()

    val timeSlots = parseBundleTimeSlots(root["timeSlots"] as? JsonArray)

    return SchoolConfigBundle(
        school = profile,
        services = services,
        hiddenServiceIds = hiddenIds,
        timeSlots = timeSlots,
    )
}

/** 将当前本校配置（学校信息 + 自定义服务 + 隐藏项 + 当前节次作息）序列化为可分享 JSON。 */
internal fun serializeSchoolConfigBundle(bundle: SchoolConfigBundle): String {
    val obj = buildJsonObject {
        put("type", BUNDLE_TYPE)
        put("version", 1)
        put("id", bundle.school.id)
        put("schoolName", bundle.school.name)
        put("jwxtUrl", bundle.school.jwxtUrl)
        if (bundle.school.freeRoomUrl.isNotBlank()) put("freeRoomUrl", bundle.school.freeRoomUrl)
        if (bundle.school.portalUrl.isNotBlank()) put("portalUrl", bundle.school.portalUrl)
        if (bundle.school.libraryUrl.isNotBlank()) put("libraryUrl", bundle.school.libraryUrl)
        put("engine", bundle.school.engine.id)
        if (bundle.services.isNotEmpty()) {
            put(
                "services",
                buildJsonArray {
                    bundle.services.take(16).forEach { s ->
                        add(
                            buildJsonObject {
                                put("id", s.id)
                                put("title", s.name)
                                put("icon", s.emoji)
                                put("url", s.url)
                                if (!s.packageName.isNullOrBlank()) put("packageName", s.packageName)
                            }
                        )
                    }
                }
            )
        }
        if (bundle.hiddenServiceIds.isNotEmpty()) {
            put(
                "hiddenServiceIds",
                buildJsonArray {
                    bundle.hiddenServiceIds.filter { it in HIDEABLE_BUILTIN_IDS }.sorted().forEach { add(JsonPrimitive(it)) }
                }
            )
        }
        if (bundle.timeSlots.isNotEmpty()) {
            put(
                "timeSlots",
                buildJsonArray {
                    bundle.timeSlots.sortedBy { it.number }.forEach { slot ->
                        add(
                            buildJsonObject {
                                put("number", slot.number)
                                put("startTime", slot.startTime)
                                put("endTime", slot.endTime)
                                if (!slot.alias.isNullOrBlank()) put("alias", slot.alias)
                            }
                        )
                    }
                }
            )
        }
    }
    return obj.toString()
}

/** 应用整套本校配置：同步写入学校配置、常用服务、隐藏项，并可选应用节次作息。 */
internal suspend fun applySchoolConfigBundle(
    store: CampusCredentialStore,
    bundle: SchoolConfigBundle,
    applyTimeSlots: suspend (List<BundleTimeSlot>) -> Unit = {},
) {
    CampusSchoolProfileStore.save(store, bundle.school)
    val svcKey = serviceStoreKey(bundle.school)
    store.write(
        svcKey,
        mapOf(
            KEY_CUSTOM_SERVICES to serializeCustomServicesJson(bundle.services),
            KEY_HIDDEN_IDS to bundle.hiddenServiceIds.filter { it in HIDEABLE_BUILTIN_IDS }.sorted().joinToString(","),
        )
    )
    if (bundle.timeSlots.isNotEmpty()) {
        applyTimeSlots(bundle.timeSlots)
    }
}

/** 采集当前设备的整套本校配置（不含任何个人账号、Cookie 或课程数据）。 */
internal suspend fun collectCurrentSchoolBundle(
    store: CampusCredentialStore,
    school: CampusSchoolProfile,
): SchoolConfigBundle {
    val savedSvc = store.read(serviceStoreKey(school))
    val customServices = parseCustomServicesJson(savedSvc[KEY_CUSTOM_SERVICES].orEmpty())
    val hiddenIds = savedSvc[KEY_HIDDEN_IDS]
        .orEmpty()
        .split(',')
        .map { it.trim() }
        .filter { it in HIDEABLE_BUILTIN_IDS }
        .toSet()
    val slots = loadCurrentActiveTimeSlots()
    return SchoolConfigBundle(
        school = school,
        services = customServices,
        hiddenServiceIds = hiddenIds,
        timeSlots = slots,
    )
}

internal suspend fun loadCurrentActiveTimeSlots(): List<BundleTimeSlot> = runCatching {
    val koin = KoinPlatform.getKoin()
    val settings = koin.get<AppSettingsRepository>().getAppSettings().first()
    val tableId = settings.currentCourseTableId
    if (tableId.isBlank()) return emptyList()
    val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    koin.get<TimeScheduleRepository>()
        .getEffectiveTimeSlotsOnce(tableId, today)
        .sortedBy { it.number }
        .map { BundleTimeSlot(it.number, it.startTime, it.endTime, it.alias) }
}.getOrDefault(emptyList())

internal suspend fun saveTimeSlotsToActiveTable(slots: List<BundleTimeSlot>) {
    if (slots.isEmpty()) return
    runCatching {
        val koin = KoinPlatform.getKoin()
        val settings = koin.get<AppSettingsRepository>().getAppSettings().first()
        val tableId = settings.currentCourseTableId
        if (tableId.isBlank()) return
        val repo = koin.get<TimeScheduleRepository>()
        val existingTable = repo.getTimeTableById(tableId).first()
        val targetTable = existingTable ?: TimeTable(
            id = tableId,
            name = null,
            createdAt = Clock.System.now().toEpochMilliseconds(),
        )
        val entities = slots.sortedBy { it.number }.map {
            TimeSlot(
                timeTableId = tableId,
                number = it.number,
                startTime = it.startTime,
                endTime = it.endTime,
                alias = it.alias,
            )
        }
        repo.saveExclusiveTimeTable(targetTable, entities)
    }
}

private fun parseBundleTimeSlots(array: JsonArray?): List<BundleTimeSlot> {
    if (array == null) return emptyList()
    val byNum = linkedMapOf<Int, BundleTimeSlot>()
    for (elem in array.take(30)) {
        val obj = elem as? JsonObject ?: continue
        val num = (obj["number"] as? JsonPrimitive)?.intOrNull
            ?: (obj["number"] as? JsonPrimitive)?.content?.trim()?.toIntOrNull()
            ?: continue
        if (num !in 1..30) continue
        val start = obj.str("startTime", "start")
        val end = obj.str("endTime", "end")
        if (!isValidTimeRange(start, end)) continue
        val alias = obj.str("alias").take(20).ifBlank { null }
        byNum[num] = BundleTimeSlot(num, start, end, alias)
    }
    return byNum.values.sortedBy { it.number }
}

private fun isValidTimeRange(start: String, end: String): Boolean {
    val sm = HH_MM_PATTERN.matchEntire(start) ?: return false
    val em = HH_MM_PATTERN.matchEntire(end) ?: return false
    val sMin = sm.groupValues[1].toInt() * 60 + sm.groupValues[2].toInt()
    val eMin = em.groupValues[1].toInt() * 60 + em.groupValues[2].toInt()
    return eMin > sMin
}

private fun extractBundleJsonObject(raw: String): String? {
    val fenced = Regex("""```(?:json)?\s*([\s\S]*?)```""", RegexOption.IGNORE_CASE)
        .find(raw)?.groupValues?.get(1)?.trim()
    val source = fenced?.takeIf { it.startsWith("{") } ?: raw.trim()
    if (source.startsWith("{")) return source
    val start = source.indexOf('{')
    val end = source.lastIndexOf('}')
    return if (start >= 0 && end > start) source.substring(start, end + 1) else null
}

private fun JsonObject.str(vararg keys: String): String {
    for (k in keys) {
        val p = this[k] as? JsonPrimitive ?: continue
        val v = p.content.trim()
        if (v.isNotEmpty() && v != "null") return v
    }
    return ""
}

/**
 * 整套本校配置「导出分享 + 粘贴预览确认导入」弹窗。
 * 新同学粘贴同校同学发来的配置，确认一次即可同步学校名、教务/门户网址、常用服务和节次作息。
 */
@Composable
internal fun SchoolBundleShareDialog(
    store: CampusCredentialStore,
    currentSchool: CampusSchoolProfile,
    onApplied: (CampusSchoolProfile) -> Unit,
    onDismiss: () -> Unit,
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var inputText by remember { mutableStateOf("") }
    var tipText by remember { mutableStateOf<String?>(null) }
    var applying by remember { mutableStateOf(false) }
    val preview = remember(inputText) { parseSchoolConfigBundle(inputText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("一键导入 / 分享本校配置", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "把本校名称、教务网址、常用服务和节次作息打包成一段 JSON，发群里同校同学粘进来确认一次就能直接用。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val bundle = collectCurrentSchoolBundle(store, currentSchool)
                                val json = serializeSchoolConfigBundle(bundle)
                                clipboard.setText(AnnotatedString(json))
                                tipText = "已复制「${bundle.school.name}」整套配置（含 ${bundle.services.size} 项自定义服务、${bundle.timeSlots.size} 节作息），可直接发群分享！"
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) { Text("复制当前本校配置", fontSize = 12.sp) }
                }

                tipText?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    label = { Text("粘贴同校同学分享的配置 JSON") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )

                if (inputText.isNotBlank()) {
                    if (preview != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "配置预览（确认后生效）",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text("学校：${preview.school.name}", style = MaterialTheme.typography.bodySmall)
                                Text("教务：${preview.school.jwxtUrl}", style = MaterialTheme.typography.bodySmall)
                                if (preview.school.portalUrl.isNotBlank()) {
                                    Text("门户：${preview.school.portalUrl}", style = MaterialTheme.typography.bodySmall)
                                }
                                val serviceSummary = if (preview.services.isEmpty()) "默认宫格"
                                else "含 ${preview.services.size} 项本校特色服务（${preview.services.take(3).joinToString("、") { it.name }}）"
                                Text("服务：$serviceSummary", style = MaterialTheme.typography.bodySmall)
                                if (preview.timeSlots.isNotEmpty()) {
                                    Text(
                                        "作息：将同步 ${preview.timeSlots.size} 节上下课时间（${preview.timeSlots.first().startTime} 起）",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            "未识别到有效本校配置（需包含学校名称和有效的 http/https 教务网址）。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = preview != null && !applying,
                onClick = {
                    val target = preview ?: return@Button
                    applying = true
                    scope.launch {
                        applySchoolConfigBundle(
                            store = store,
                            bundle = target,
                            applyTimeSlots = { slots -> saveTimeSlotsToActiveTable(slots) }
                        )
                        applying = false
                        onApplied(target.school)
                    }
                }
            ) { Text(if (applying) "应用中…" else "确认导入") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
