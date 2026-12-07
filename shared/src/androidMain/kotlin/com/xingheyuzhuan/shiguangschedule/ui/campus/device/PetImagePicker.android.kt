package com.xingheyuzhuan.shiguangschedule.ui.campus.device

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.io.File

@Composable
internal actual fun rememberPetImagePicker(onPicked: (Boolean) -> Unit): (() -> Unit)? {
    val context = LocalContext.current

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) {
            onPicked(false)
            return@rememberLauncherForActivityResult
        }
        val ok = runCatching {
            val bitmap: Bitmap? = context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input)
            }
            if (bitmap == null) return@runCatching false
            val target = File(context.filesDir, "pet.png")
            target.outputStream().use { output ->
                // 存成 PNG，宽高限制在 512 以内，避免占空间
                val scaled = if (bitmap.width > 512 || bitmap.height > 512) {
                    val ratio = 512f / maxOf(bitmap.width, bitmap.height)
                    Bitmap.createScaledBitmap(
                        bitmap,
                        (bitmap.width * ratio).toInt(),
                        (bitmap.height * ratio).toInt(),
                        true
                    )
                } else {
                    bitmap
                }
                scaled.compress(Bitmap.CompressFormat.PNG, 100, output)
            }
            true
        }.getOrDefault(false)
        onPicked(ok)
    }

    return remember(launcher) {
        { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    }
}
