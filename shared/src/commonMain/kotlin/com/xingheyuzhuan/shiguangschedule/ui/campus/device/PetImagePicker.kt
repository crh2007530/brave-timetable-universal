package com.xingheyuzhuan.shiguangschedule.ui.campus.device

import androidx.compose.runtime.Composable

/**
 * 从相册选一张图片作为宠物形象。
 *
 * 返回 null 表示平台不支持；回调参数为 true 表示已保存成功（下次组合即生效）。
 */
@Composable
internal expect fun rememberPetImagePicker(onPicked: (Boolean) -> Unit): (() -> Unit)?
