package com.xingheyuzhuan.shiguangschedule.ui.campus.deadline

import androidx.compose.runtime.Composable

/** 桌面 / iOS 没有内置浏览器抓取，什么都不渲染。 */
@Composable
internal actual fun DeadlineWebScrapeDialog(
    url: String,
    onDismiss: () -> Unit,
    onScraped: (String) -> Unit,
    extractionScript: String?,
    instruction: String,
    onScrapeContext: ((pageUrl: String, errorCode: Int?, desktopMode: Boolean) -> Unit)?,
) = Unit
