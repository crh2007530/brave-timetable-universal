package com.xingheyuzhuan.shiguangschedule.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.xingheyuzhuan.shiguangschedule.data.campus.pickup.AppContextHolder
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.call.body
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 应用内更新：把 APK 下到缓存目录，再交给系统安装器。
 *
 * 下载完会弹出系统的「要安装此应用吗」——这一步必须用户点，系统不允许静默安装。
 */
internal object InAppUpdate {

    /** 返回下载好的 APK 路径，失败返回 null。 */
    suspend fun download(
        client: HttpClient,
        url: String,
        onProgress: (Float) -> Unit = {},
    ): File? = withContext(Dispatchers.IO) {
        val context: Context = AppContextHolder.require()
        val dir = File(context.cacheDir, "update").apply { mkdirs() }
        val target = File(dir, "brave-update.apk")
        runCatching {
            val bytes = client.get(url) { }.body<ByteArray>()
            target.writeBytes(bytes)
            onProgress(1f)
            target.takeIf { it.length() > 1_000_000 }
        }.getOrNull()
    }

    /** 触发系统安装界面。 */
    fun install(context: Context, apk: File): Boolean = runCatching {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            context.packageName + ".fileprovider",
            apk
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
