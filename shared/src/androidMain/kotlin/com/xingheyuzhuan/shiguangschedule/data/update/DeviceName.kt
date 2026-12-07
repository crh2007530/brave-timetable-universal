package com.xingheyuzhuan.shiguangschedule.data.update

internal actual fun deviceName(): String = runCatching {
    android.os.Build.MODEL.orEmpty()
}.getOrDefault("")
