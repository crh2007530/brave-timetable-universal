package com.xingheyuzhuan.shiguangschedule.ui.campus.device

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File

private const val FILE_NAME = "pet.png"

/** 依次尝试：应用私有目录 -> 外部私有目录 /files/pet.png。 */
private fun candidateFiles(): List<File> {
    val context = AppContextHolder.context ?: return emptyList()
    return listOf(
        File(context.filesDir, FILE_NAME),
        File(context.getExternalFilesDir(null) ?: context.filesDir, FILE_NAME),
    )
}

internal actual fun loadPetImage(): ImageBitmap? {
    candidateFiles().forEach { file ->
        if (file.exists() && file.length() > 0) {
            runCatching {
                BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
            }.getOrNull()?.let { return it }
        }
    }
    return null
}

internal actual fun petImagePath(): String {
    val dir = candidateFiles().firstOrNull()?.parentFile?.absolutePath ?: "(不可用)"
    return "$dir/$FILE_NAME"
}

/** 让非 Composable 的加载函数拿到 Context。 */
internal object AppContextHolder {
    var context: Context? = null
}
