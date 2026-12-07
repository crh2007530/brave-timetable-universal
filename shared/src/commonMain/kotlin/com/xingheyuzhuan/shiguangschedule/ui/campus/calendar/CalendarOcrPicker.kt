package com.xingheyuzhuan.shiguangschedule.ui.campus.calendar

import androidx.compose.runtime.Composable

/**
 * 选一张校历图片并做中文 OCR，回调识别出的纯文本。
 *
 * 回调参数为 null 表示用户取消或识别失败。
 */
@Composable
internal expect fun rememberCalendarOcrPicker(onText: (String?) -> Unit): (() -> Unit)?
