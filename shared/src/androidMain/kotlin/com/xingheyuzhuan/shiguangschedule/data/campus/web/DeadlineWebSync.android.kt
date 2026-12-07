package com.xingheyuzhuan.shiguangschedule.data.campus.web

import android.annotation.SuppressLint
import android.webkit.CookieManager
import com.xingheyuzhuan.shiguangschedule.data.repository.DeadlinePlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * 后台抓取：直接用 WebView 存下的 Cookie 请求页面 HTML，再退化成纯文本。
 *
 * 不打开任何界面、不重新登录；Cookie 失效时返回 null，由 UI 引导用户重新登录一次。
 */
@SuppressLint("SetJavaScriptEnabled")
internal actual suspend fun fetchDeadlinePage(platform: DeadlinePlatform): String? = withContext(Dispatchers.IO) {
    val url = when (platform) {
        // 学习通「我的作业」聚合页（返回 HTML，含课程名与截止时间）
        DeadlinePlatform.Chaoxing -> "https://mooc1-api.chaoxing.com/mooc-ans/mooc2/work/all-task"
        // 智慧树 / 知到「作业考试」列表
        DeadlinePlatform.Zhidao -> "https://hiexam.zhihuishu.com/atHomeworkExam"
        DeadlinePlatform.Other -> return@withContext null
    }

    val cookie = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
    if (cookie.isNullOrBlank()) return@withContext null

    runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Cookie", cookie)
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126 Mobile Safari/537.36"
            )
            setRequestProperty("Accept", "text/html,application/json;q=0.9,*/*;q=0.8")
        }
        if (connection.responseCode !in 200..299) {
            connection.disconnect()
            return@runCatching null
        }
        val body = connection.inputStream.bufferedReader().use { it.readText() }
        connection.disconnect()
        if (body.isBlank()) null else stripToText(body)
    }.getOrNull()
}

/** 把 HTML/JSON 粗略压成纯文本，保留结构和日期。 */
private fun stripToText(body: String): String {
    if (!body.contains("<")) return body
    return body
        .replace(Regex("(?s)<script.*?</script>"), " ")
        .replace(Regex("(?s)<style.*?</style>"), " ")
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</(div|p|li|tr|h\\d)>"), "\n")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace(Regex("[ \\t]{2,}"), " ")
        .replace(Regex("\n{3,}"), "\n\n")
}
