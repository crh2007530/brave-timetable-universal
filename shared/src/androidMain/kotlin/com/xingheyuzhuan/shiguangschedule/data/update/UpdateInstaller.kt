package com.xingheyuzhuan.shiguangschedule.data.update

import com.xingheyuzhuan.shiguangschedule.data.campus.pickup.AppContextHolder
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp

internal actual suspend fun downloadAndInstallUpdate(
    url: String,
    onProgress: (Float) -> Unit,
): Boolean {
    val context = AppContextHolder.require()
    val client = HttpClient(OkHttp)
    return try {
        val apk = InAppUpdate.download(client, url, onProgress) ?: return false
        InAppUpdate.install(context, apk)
    } catch (e: Exception) {
        false
    } finally {
        runCatching { client.close() }
    }
}
