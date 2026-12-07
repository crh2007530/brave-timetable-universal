package com.xingheyuzhuan.shiguangschedule.data.update

import android.content.Context
import android.content.pm.PackageManager
import com.xingheyuzhuan.shiguangschedule.data.campus.pickup.AppContextHolder

internal actual fun currentAppVersion(): AppVersion = runCatching {
    val context: Context = AppContextHolder.require()
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    @Suppress("DEPRECATION")
    AppVersion(code = info.versionCode, name = info.versionName.orEmpty())
}.getOrDefault(AppVersion(code = 0, name = ""))
