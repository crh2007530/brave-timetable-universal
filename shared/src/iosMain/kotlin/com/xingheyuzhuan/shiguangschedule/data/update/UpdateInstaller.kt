package com.xingheyuzhuan.shiguangschedule.data.update

internal actual suspend fun downloadAndInstallUpdate(
    url: String,
    onProgress: (Float) -> Unit,
): Boolean = false
