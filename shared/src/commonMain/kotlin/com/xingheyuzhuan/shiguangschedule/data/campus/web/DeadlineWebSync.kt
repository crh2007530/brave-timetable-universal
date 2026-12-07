package com.xingheyuzhuan.shiguangschedule.data.campus.web

import com.xingheyuzhuan.shiguangschedule.data.repository.DeadlinePlatform

/**
 * 用内置浏览器留下的 Cookie，在后台直接抓「待办」页面。
 *
 * 成功时返回页面纯文本（交给 [DeadlineTextParser] 解析）；
 * 返回 null 表示没有登录态或抓不到，调用方应该引导用户打开内置浏览器登录一次。
 */
internal expect suspend fun fetchDeadlinePage(platform: DeadlinePlatform): String?
