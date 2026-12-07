package com.xingheyuzhuan.shiguangschedule.data.feedback

import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.BuildSchoolConfig
import com.xingheyuzhuan.shiguangschedule.ui.schoolselection.list.SchoolImportUrl
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 意见反馈：发送到构建配置指定的服务。
 *
 * 只带：内容、版本号、设备型号、可选联系方式。不带账号、不带位置、不带课表。
 */
internal object FeedbackClient {

    private val endpoint = BuildSchoolConfig.FEEDBACK_URL
        .takeIf { it.startsWith("https://", ignoreCase = true) }
        ?.let { SchoolImportUrl.parse(it)?.fullUrl }
    val enabled get() = endpoint != null

    suspend fun send(
        client: HttpClient,
        text: String,
        version: String,
        device: String = "",
        contact: String = "",
    ): Boolean {
        val url = endpoint ?: return false
        if (text.isBlank()) return false
        val payload = buildJsonObject {
            put("text", text.take(2000))
            put("version", version.take(20))
            put("device", device.take(60))
            put("contact", contact.take(60))
        }
        return runCatching {
            val resp = client.post(url) {
                contentType(ContentType.Application.Json)
                setBody(payload.toString())
            }
            resp.status.value in 200..299
        }.getOrDefault(false)
    }
}
