package com.xingheyuzhuan.shiguangschedule.data.update

/** 当前安装包的版本信息。 */
internal data class AppVersion(val code: Int, val name: String)

internal expect fun currentAppVersion(): AppVersion

/** 服务器上的一版发布信息。 */
internal data class ReleaseInfo(
    val versionCode: Int,
    val versionName: String,
    val url: String,
    val sizeBytes: Long = 0,
    val sha256: String = "",
    val notes: List<String> = emptyList(),
)
