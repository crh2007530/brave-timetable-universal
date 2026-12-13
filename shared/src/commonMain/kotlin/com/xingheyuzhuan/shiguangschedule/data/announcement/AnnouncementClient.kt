package com.xingheyuzhuan.shiguangschedule.data.announcement

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * 远程公告数据模型。
 *
 * 在 school.json 中配置 announcementUrl（指向静态 JSON）即可启用，支持三种格式：
 * 1) 单条对象：{ "id": "...", "title": "...", "content": "..." }
 * 2) 包装对象：{ "announcements": [ { ... }, { ... } ] }
 * 3) 直接数组：[ { ... }, { ... } ]
 */
internal data class CampusAnnouncement(
    val id: String,
    val title: String,
    val content: String,
    val level: String = "info",       // info | warn | urgent
    val pinned: Boolean = false,      // true = 置顶重要公告，点击可看详情，关闭按钮不永久隐藏
    val date: String = "",            // 如 "2026-09-01"
    val actionText: String = "",      // 可选跳转按钮文案，如 "查看详情" / "去下载"
    val actionUrl: String = "",       // 可选跳转链接
    val enabled: Boolean = true,
) {
    val isUrgent: Boolean get() = level.equals("urgent", ignoreCase = true)
    val isWarn: Boolean get() = level.equals("warn", ignoreCase = true)
}

internal object AnnouncementClient {

    /** 由 school.json 的 announcementUrl 注入；留空时保持离线不请求。 */
    val ANNOUNCEMENT_URL: String
        get() = com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.BuildSchoolConfig.ANNOUNCEMENT_URL

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @kotlin.concurrent.Volatile
    private var cached: List<CampusAnnouncement>? = null

    suspend fun fetch(client: HttpClient, forceRefresh: Boolean = false): List<CampusAnnouncement> {
        val url = ANNOUNCEMENT_URL.trim()
        if (url.isBlank()) return emptyList()
        if (!forceRefresh) {
            cached?.let { return it }
        }
        val text = runCatching {
            client.get(url).bodyAsText()
        }.getOrNull() ?: return cached.orEmpty()
        val parsed = parse(text)
        cached = parsed
        return parsed
    }

    fun parse(text: String): List<CampusAnnouncement> {
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return emptyList()
        val rawList: List<JsonObject> = when (root) {
            is JsonArray -> root.mapNotNull { it as? JsonObject }
            is JsonObject -> {
                val arr = (root["announcements"] as? JsonArray)
                    ?: (root["items"] as? JsonArray)
                    ?: (root["list"] as? JsonArray)
                if (arr != null) {
                    arr.mapNotNull { it as? JsonObject }
                } else {
                    listOf(root)
                }
            }
            else -> emptyList()
        }
        return rawList.mapNotNull(::parseOne)
            .filter { it.enabled && (it.title.isNotBlank() || it.content.isNotBlank()) }
            .sortedByDescending { it.pinned }
    }

    private fun parseOne(obj: JsonObject): CampusAnnouncement? {
        fun str(key: String): String = (obj[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        fun bool(key: String, default: Boolean): Boolean {
            val prim = obj[key] as? JsonPrimitive ?: return default
            return prim.booleanOrNull ?: prim.contentOrNull?.lowercase()?.let {
                when (it) {
                    "true", "1", "yes" -> true
                    "false", "0", "no" -> false
                    else -> default
                }
            } ?: default
        }

        val title = str("title")
        val content = str("content").ifBlank { str("body") }.ifBlank { str("message") }
        if (title.isBlank() && content.isBlank()) return null

        val id = str("id").ifBlank { "${str("date")}_${title.hashCode()}" }
        return CampusAnnouncement(
            id = id,
            title = title.ifBlank { "校园公告" },
            content = content,
            level = str("level").ifBlank { "info" },
            pinned = bool("pinned", false),
            date = str("date"),
            actionText = str("actionText"),
            actionUrl = str("actionUrl"),
            enabled = bool("enabled", true),
        )
    }

    fun clearCache() {
        cached = null
    }
}
