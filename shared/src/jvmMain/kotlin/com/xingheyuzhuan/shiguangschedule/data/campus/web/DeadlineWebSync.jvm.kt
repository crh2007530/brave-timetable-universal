package com.xingheyuzhuan.shiguangschedule.data.campus.web

import com.xingheyuzhuan.shiguangschedule.data.repository.DeadlinePlatform

/** 该平台没有内置浏览器，后台同步不可用。 */
internal actual suspend fun fetchDeadlinePage(platform: DeadlinePlatform): String? = null