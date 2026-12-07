package com.xingheyuzhuan.shiguangschedule.data.update

/**
 * 应用内更新：下载 APK 并拉起系统安装器。
 *
 * 安卓端真正实现，桌面/iOS 返回 false（那两端本来也不需要）。
 */
internal expect suspend fun downloadAndInstallUpdate(
    url: String,
    onProgress: (Float) -> Unit = {},
): Boolean
