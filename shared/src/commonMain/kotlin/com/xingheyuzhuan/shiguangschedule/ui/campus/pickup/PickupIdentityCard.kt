package com.xingheyuzhuan.shiguangschedule.ui.campus.pickup

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 快递取件卡片：取件码直接显示在 App 内，身份码可以一键跳去对方 App。
 *
 * 具体实现按平台提供（安卓读取通知与剪贴板，其他平台占位）。
 */
@Composable
internal expect fun PickupIdentityCard(modifier: Modifier = Modifier)
