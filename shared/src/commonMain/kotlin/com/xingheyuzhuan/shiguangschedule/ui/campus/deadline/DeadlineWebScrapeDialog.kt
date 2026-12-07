package com.xingheyuzhuan.shiguangschedule.ui.campus.deadline

import androidx.compose.runtime.Composable

/**
 * 内置浏览器：用来登录学习通/智慧树并「抓取本页文字」。
 *
 * 抓到的纯文本交给调用方解析，App 不保存任何账号密码，只依赖网页自己的登录态。
 */
@Composable
internal expect fun DeadlineWebScrapeDialog(
    url: String,
    onDismiss: () -> Unit,
    onScraped: (String) -> Unit,
    extractionScript: String? = null,
    instruction: String = "先登录，再打开「待办 / 作业」页",
    onScrapeContext: ((pageUrl: String, errorCode: Int?, desktopMode: Boolean) -> Unit)? = null,
)
