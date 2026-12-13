package com.xingheyuzhuan.shiguangschedule.ui.weather

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xingheyuzhuan.shiguangschedule.data.weather.Weather

/**
 * 今日课表右上角 INS 磨砂小天气胶囊：
 * 平时轻盈占一行「9° 细雨」，点开查看完整莫兰迪天气详情卡片，不遮挡课表。
 */
@Composable
internal fun WeatherChip(
    weather: Weather?,
    modifier: Modifier = Modifier,
) {
    var showDialog by remember { mutableStateOf(false) }
    val w = weather
    Surface(
        modifier = modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable { if (w != null) showDialog = true },
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (w == null) {
                Text("天气", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val icon = when {
                    w.isSnowing || w.code in 71..77 || w.code in 85..86 -> "❄️"
                    w.isRaining -> "🌧"
                    w.text == "晴" -> "☀️"
                    else -> "☁️"
                }
                Text(icon, fontSize = 13.sp)
                Text(
                    text = "${w.temp}°",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = w.text,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showDialog && w != null) {
        Dialog(
            onDismissRequest = { showDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                WeatherHeroCard(weather = w, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.heightIn(min = 10.dp))
                TextButton(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .heightIn(min = 42.dp),
                    onClick = { showDialog = false },
                ) {
                    Text("收起", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}
