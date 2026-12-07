package com.xingheyuzhuan.shiguangschedule.ui.campus.services

import androidx.compose.runtime.Composable
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.BuildSchoolConfig
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.CampusSchoolProfile
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.PresetSchools
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.normalizeSchoolUrl
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** 一条常用服务入口。 */
internal data class ServiceShortcut(
    val id: String,
    val name: String,
    val url: String,
    val emoji: String,
    /** 填了就用 Intent 直接拉起这个 App；拉不起来再退回网页。 */
    val packageName: String? = null,
    /** 是否为用户/本校配置新增的自定义服务（支持编辑名称、图标和删除）。 */
    val isCustom: Boolean = false,
)

/** 内置统一风格的校园服务图标库（供 school.json 定制打包或手动点选）。 */
internal data class ServiceIconOption(
    val key: String,
    val emoji: String,
    val label: String,
)

internal object CampusServiceIcons {
    val ALL: List<ServiceIconOption> = listOf(
        ServiceIconOption("leave", "📝", "请销假"),
        ServiceIconOption("sport", "🏃", "体测"),
        ServiceIconOption("activity", "🏅", "二课"),
        ServiceIconOption("select", "🎯", "选课"),
        ServiceIconOption("seat", "💺", "占座"),
        ServiceIconOption("bus", "🚌", "校车"),
        ServiceIconOption("repair", "🔧", "报修"),
        ServiceIconOption("power", "⚡", "水电"),
        ServiceIconOption("calendar", "📅", "校历"),
        ServiceIconOption("lab", "🧪", "实验"),
        ServiceIconOption("scholarship", "🏆", "奖助"),
        ServiceIconOption("mail", "✉️", "邮箱"),
        ServiceIconOption("health", "🏥", "校医院"),
        ServiceIconOption("map", "🗺️", "地图"),
        ServiceIconOption("notice", "📢", "公告"),
        ServiceIconOption("jwxt", "🎓", "教务"),
        ServiceIconOption("free", "🪑", "空教室"),
        ServiceIconOption("portal", "🏫", "门户"),
        ServiceIconOption("lib", "📚", "图书"),
        ServiceIconOption("score", "📊", "成绩"),
        ServiceIconOption("card", "💳", "校园卡"),
        ServiceIconOption("net", "📶", "校园网"),
        ServiceIconOption("app", "📱", "应用"),
        ServiceIconOption("link", "🔗", "其他"),
    )

    private val byKey: Map<String, String> = ALL.associate { it.key to it.emoji }

    /** 根据图标代号 / 直接 Emoji / 中文名称自动解析最合适的图标。 */
    fun resolve(iconOrEmoji: String?, title: String): String {
        val raw = iconOrEmoji.orEmpty().trim()
        if (raw.isNotEmpty()) {
            byKey[raw.lowercase()]?.let { return it }
            // 若直接传了 Emoji（含非 ASCII 字符且较短），直接采用
            if (raw.length <= 6 && raw.any { it.code > 0x7F }) return raw
        }
        val t = title.trim()
        return when {
            "请假" in t || "销假" in t || "审批" in t -> "📝"
            "体测" in t || "体育" in t || "运动" in t || "场馆" in t -> "🏃"
            "二课" in t || "第二课堂" in t || "到梦" in t || "实践" in t -> "🏅"
            "选课" in t || "抢课" in t || "退课" in t -> "🎯"
            "占座" in t || "预约" in t || "座位" in t -> "💺"
            "校车" in t || "班车" in t || "巴士" in t -> "🚌"
            "报修" in t || "维修" in t || "后勤" in t -> "🔧"
            "电费" in t || "水电" in t || "充值" in t || "缴费" in t -> "⚡"
            "校历" in t || "日程" in t -> "📅"
            "实验" in t || "机房" in t -> "🧪"
            "奖学" in t || "助学" in t || "综测" in t || "评优" in t -> "🏆"
            "邮箱" in t || "邮件" in t -> "✉️"
            "医院" in t || "体检" in t || "医保" in t -> "🏥"
            "地图" in t || "导航" in t -> "🗺️"
            "公告" in t || "通知" in t || "教务处" in t -> "📢"
            "图书" in t || "馆藏" in t || "借阅" in t -> "📚"
            "成绩" in t || "绩点" in t || "学分" in t -> "📊"
            "校园卡" in t || "一卡通" in t || "饭卡" in t -> "💳"
            "校园网" in t || "网络" in t || "VPN" in t.uppercase() -> "📶"
            "空教室" in t || "自习" in t -> "🪑"
            "教务" in t -> "🎓"
            "门户" in t || "办事" in t || "通办" in t -> "🏫"
            else -> "🔗"
        }
    }
}

private const val MAX_CUSTOM_SERVICES = 16
private const val MAX_JSON_CHARS = 50_000

/**
 * 解析 school.json 注入或用户粘贴的自定义服务配置 JSON。
 * 支持：
 *   - 纯 JSON 数组 `[...]`
 *   - 对象包裹 `{ "services": [...] }`
 *   - 带 ```json 代码块与前后说明文字的文本
 */
internal fun parseCustomServicesJson(raw: String): List<ServiceShortcut> {
    if (raw.isBlank() || raw.length > MAX_JSON_CHARS) return emptyList()
    val payload = extractJsonBlock(raw) ?: return emptyList()
    val root = runCatching { Json.parseToJsonElement(payload) }.getOrNull() ?: return emptyList()
    val array: JsonArray = when (root) {
        is JsonArray -> root
        is JsonObject -> {
            listOf("services", "shortcuts", "items", "data", "list")
                .firstNotNullOfOrNull { key -> root[key] as? JsonArray }
                ?: return emptyList()
        }
        else -> return emptyList()
    }

    val seenUrlsAndTitles = linkedSetOf<String>()
    val usedIds = mutableSetOf<String>()
    val result = mutableListOf<ServiceShortcut>()
    for ((idx, elem) in array.withIndex()) {
        if (result.size >= MAX_CUSTOM_SERVICES) break
        val obj = elem as? JsonObject ?: continue
        val title = obj.strOf("title", "name", "label", "名称", "标题").take(12)
        if (title.isBlank()) continue
        val rawUrl = obj.strOf("url", "href", "link", "网址", "地址")
        val cleanUrl = if (rawUrl.isNotBlank()) normalizeSchoolUrl(rawUrl) else ""
        val pkg = obj.strOf("packageName", "package", "pkg").takeIf {
            it.isNotBlank() && Regex("^[A-Za-z][A-Za-z0-9_.]*$").matches(it)
        }
        // 既没有合法 http(s) 网址也没有合法包名则跳过（拦截 javascript:/file: 等非法协议）
        if (cleanUrl.isBlank() && pkg == null) continue

        val dedupKey = "${title.lowercase()}|${cleanUrl.lowercase()}|${pkg.orEmpty()}"
        if (!seenUrlsAndTitles.add(dedupKey)) continue

        val rawId = obj.strOf("id").lowercase().replace(Regex("[^a-z0-9_]"), "")
        var safeId = if (rawId.isNotBlank() && rawId !in setOf("jwxt", "free", "ehall", "lib", "score", "card", "net", "cpdaily")) {
            "c_$rawId".take(28)
        } else {
            "c_${idx}_${title.hashCode().toUInt().toString(16)}"
        }
        var suffix = 1
        while (!usedIds.add(safeId)) {
            safeId = "${safeId}_$suffix"
            suffix++
        }

        val iconRaw = obj.strOf("icon", "emoji", "图标")
        val emoji = CampusServiceIcons.resolve(iconRaw, title)
        result += ServiceShortcut(
            id = safeId,
            name = title,
            url = cleanUrl,
            emoji = emoji,
            packageName = pkg,
            isCustom = true,
        )
    }
    return result
}

/** 将自定义服务列表序列化为可持久化和分享的 JSON 数组。 */
internal fun serializeCustomServicesJson(items: List<ServiceShortcut>): String {
    val array = buildJsonArray {
        items.take(MAX_CUSTOM_SERVICES).forEach { item ->
            add(
                buildJsonObject {
                    put("id", item.id)
                    put("title", item.name)
                    put("icon", item.emoji)
                    put("url", item.url)
                    if (!item.packageName.isNullOrBlank()) {
                        put("packageName", item.packageName)
                    }
                }
            )
        }
    }
    return array.toString()
}

private fun extractJsonBlock(raw: String): String? {
    val fenced = Regex("""```(?:json)?\s*([\s\S]*?)```""", RegexOption.IGNORE_CASE)
        .find(raw)?.groupValues?.get(1)?.trim()
    val source = fenced?.takeIf { it.startsWith("[") || it.startsWith("{") } ?: raw.trim()
    if (source.startsWith("[") || source.startsWith("{")) return source
    val arrStart = source.indexOf('[')
    val arrEnd = source.lastIndexOf(']')
    if (arrStart >= 0 && arrEnd > arrStart) return source.substring(arrStart, arrEnd + 1)
    val objStart = source.indexOf('{')
    val objEnd = source.lastIndexOf('}')
    if (objStart >= 0 && objEnd > objStart) return source.substring(objStart, objEnd + 1)
    return null
}

private fun JsonObject.strOf(vararg keys: String): String {
    for (k in keys) {
        val p = this[k] as? JsonPrimitive ?: continue
        val v = p.content.trim()
        if (v.isNotEmpty() && v != "null") return v
    }
    return ""
}

/** 按当前学校配置动态生成通用校园服务宫格（支持 school.json 注入本校专属服务并隐藏无用默认项）。 */
internal fun shortcutsForSchool(school: CampusSchoolProfile): List<ServiceShortcut> {
    val buildHidden = if (school.id == BuildSchoolConfig.ID && BuildSchoolConfig.HIDDEN_SERVICES.isNotBlank()) {
        BuildSchoolConfig.HIDDEN_SERVICES
            .split(',')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() && it != "jwxt" }
            .toSet()
    } else {
        emptySet()
    }
    val base = listOf(
        ServiceShortcut("jwxt", "教务系统", school.jwxtUrl, "🎓"),
        ServiceShortcut("free", "空闲教室", school.resolvedFreeRoomPageUrl(), "🪑"),
        ServiceShortcut("ehall", "信息门户", school.portalUrl, "🏫"),
        ServiceShortcut("lib", "图书馆", school.libraryUrl, "📚"),
        ServiceShortcut("score", "成绩查询", school.jwxtUrl, "📊"),
        ServiceShortcut("card", "校园卡", school.portalUrl, "💳"),
        ServiceShortcut("net", "校园网", "", "📶"),
        ServiceShortcut("cpdaily", "今日校园", "", "📱", "com.wisedu.cpdaily"),
    ).filterNot { it.id in buildHidden }

    if (school.id == BuildSchoolConfig.ID && BuildSchoolConfig.SERVICES_JSON.isNotBlank()) {
        val buildExtras = parseCustomServicesJson(BuildSchoolConfig.SERVICES_JSON)
        if (buildExtras.isNotEmpty()) {
            return base + buildExtras
        }
    }
    return base
}

/** 默认预置宫格（给单元测试及未初始化状态兜底）。 */
internal val defaultShortcuts: List<ServiceShortcut> = shortcutsForSchool(PresetSchools.JXUTCM)

/** 打开一个网页服务（内置浏览器，带返回与刷新）。 */
@Composable
internal expect fun ServiceWebViewDialog(
    title: String,
    url: String,
    onDismiss: () -> Unit,
)
