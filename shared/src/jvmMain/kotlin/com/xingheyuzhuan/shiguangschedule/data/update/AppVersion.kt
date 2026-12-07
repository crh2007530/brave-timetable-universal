package com.xingheyuzhuan.shiguangschedule.data.update

/** 桌面/iOS 版没有安装包概念，返回占位版本。 */
internal actual fun currentAppVersion(): AppVersion = AppVersion(code = 0, name = "dev")
