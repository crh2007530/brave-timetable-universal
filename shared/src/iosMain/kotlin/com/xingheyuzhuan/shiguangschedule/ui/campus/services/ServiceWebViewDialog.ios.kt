package com.xingheyuzhuan.shiguangschedule.ui.campus.services

import androidx.compose.runtime.Composable

@Composable
internal actual fun ServiceWebViewDialog(
    title: String,
    url: String,
    onDismiss: () -> Unit,
) = Unit