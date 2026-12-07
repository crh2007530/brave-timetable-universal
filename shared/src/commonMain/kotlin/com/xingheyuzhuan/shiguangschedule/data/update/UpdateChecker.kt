package com.xingheyuzhuan.shiguangschedule.data.update

import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.BuildSchoolConfig
import com.xingheyuzhuan.shiguangschedule.ui.schoolselection.list.SchoolImportUrl
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 检查更新：读服务器上的 version.json，和本机安装包比 versionCode。
 *
 * 只下发版本信息与下载地址，不收集任何数据。
 */
internal object UpdateChecker {

    private val versionUrl = BuildSchoolConfig.UPDATE_URL
        .takeIf { it.startsWith("https://", ignoreCase = true) }
        ?.let { SchoolImportUrl.parse(it)?.fullUrl }
    val enabled get() = versionUrl != null

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun check(client: HttpClient): ReleaseInfo? {
        val url = versionUrl ?: return null
        val text = runCatching {
            client.get(url).bodyAsText()
        }.getOrNull() ?: return null
        return parse(text)
    }

    fun parse(text: String): ReleaseInfo? {
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
        fun str(key: String): String = (root[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val code = str("versionCode").toIntOrNull() ?: return null
        val notes = (root["notes"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            .orEmpty()
        return ReleaseInfo(
            versionCode = code,
            versionName = str("versionName"),
            url = str("url"),
            sizeBytes = str("size").toLongOrNull() ?: 0L,
            sha256 = str("sha256"),
            notes = notes,
        )
    }

    /** 服务器版本比本机新才算有更新。 */
    fun hasUpdate(local: AppVersion, remote: ReleaseInfo?): Boolean =
        remote != null && remote.versionCode > local.code
}
