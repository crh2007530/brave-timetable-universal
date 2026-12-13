package com.xingheyuzhuan.shiguangschedule.ui.campus.guide

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.CampusGuideApi

/**
 * 离线依赖安全的远程图片组件：通过 Ktor 拉取字节并交给 Coil 3 渲染（不依赖 coil-network）。
 */
@Composable
internal fun GuidePhotoImage(
    api: CampusGuideApi,
    url: String,
    shape: Shape,
    modifier: Modifier = Modifier,
    fallbackLabel: String = "",
) {
    var bytes by remember(url) { mutableStateOf<ByteArray?>(null) }
    LaunchedEffect(api, url) {
        if (url.isNotBlank()) {
            bytes = api.loadImageBytes(url)
        }
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
        contentAlignment = Alignment.Center,
    ) {
        if (bytes != null) {
            AsyncImage(
                model = bytes,
                contentDescription = fallbackLabel.ifBlank { null },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = fallbackLabel.take(2).ifBlank { "店" },
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}
