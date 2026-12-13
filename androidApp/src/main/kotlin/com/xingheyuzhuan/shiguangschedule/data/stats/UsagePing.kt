package com.xingheyuzhuan.shiguangschedule.data.stats

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * 使用统计：每天最多上报一次，只用来数「有多少台设备在用」。
 *
 * 只发：随机安装 ID、版本号、机型、app 标识（universal）
 * 不发：账号、课表、位置、手机号。服务器不存 IP。
 */
internal object UsagePing {

    private const val PREFS = "brave_usage"
    private const val KEY_ID = "install_id"
    private const val KEY_LAST_DAY = "last_ping_day"

    private fun pingEndpoint(): String =
        com.xingheyuzhuan.shiguangschedule.BuildConfig.USAGE_PING_URL.trim()

    fun reportOnceADay(context: Context, version: String) {
        val endpoint = pingEndpoint()
        if (endpoint.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = todayString()
        if (prefs.getString(KEY_LAST_DAY, null) == today) return

        val installId = prefs.getString(KEY_ID, null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString(KEY_ID, it).apply()
        }

        CoroutineScope(Dispatchers.IO).launch {
            val ok = runCatching { post(endpoint, installId, version) }.getOrDefault(false)
            if (ok) prefs.edit().putString(KEY_LAST_DAY, today).apply()
        }
    }

    private fun todayString(): String {
        val cal = java.util.Calendar.getInstance()
        return "%04d-%02d-%02d".format(
            cal.get(java.util.Calendar.YEAR),
            cal.get(java.util.Calendar.MONTH) + 1,
            cal.get(java.util.Calendar.DAY_OF_MONTH),
        )
    }

    private fun post(endpoint: String, installId: String, version: String): Boolean {
        val body = buildString {
            append("{\"id\":\"").append(installId).append("\",")
            append("\"version\":\"").append(version.replace("\"", "")).append("\",")
            append("\"device\":\"").append(android.os.Build.MODEL.orEmpty().replace("\"", "")).append("\",")
            append("\"app\":\"universal\"}")
            append("}")
        }
        val conn = URL(endpoint).openConnection() as HttpURLConnection
        return try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.outputStream.use { it.write(body.toByteArray()) }
            conn.responseCode in 200..299
        } finally {
            conn.disconnect()
        }
    }
}
