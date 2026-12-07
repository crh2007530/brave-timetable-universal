package com.xingheyuzhuan.shiguangschedule.ui.weather

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.data.weather.Weather
import com.xingheyuzhuan.shiguangschedule.data.weather.WeatherApi
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 天气卡片（仿小米那种会"下雨"的样式）。
 *
 * 特点：
 *   · 背景随天气/昼夜变色（雨=深蓝灰，晴=暖橙，阴=灰蓝）
 *   · 下雨时卡片里真的在下雨（Canvas 画雨滴，带风斜）
 *   · 未来 12 小时降水概率条形图
 *   · 三日预报，点一下展开 15 天
 */
@Composable
internal fun WeatherHeroCard(
    weather: Weather,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val w = weather
    val palette = paletteFor(w)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable { expanded = !expanded },
        shape = RoundedCornerShape(20.dp),
        color = Color.Transparent
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(palette.gradient))
        ) {
            // 雨滴/雪：只在有降水时出现
            if (w.isRaining) {
                RainCanvas(severity = w.rainChance)
            }

            Column(modifier = Modifier.padding(18.dp)) {
                // 大字温度
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        "${w.temp}",
                        fontSize = 72.sp,
                        fontWeight = FontWeight.Light,
                        color = palette.ink
                    )
                    Text("°", fontSize = 40.sp, color = palette.ink.copy(alpha = 0.8f))
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(w.text, fontSize = 17.sp, color = palette.ink)
                        Text(
                            "最高 ${w.todayMax}°  最低 ${w.todayMin}°",
                            fontSize = 13.sp,
                            color = palette.ink.copy(alpha = 0.8f)
                        )
                        if (w.rainChance > 0) {
                            Text(
                                "降水概率 ${w.rainChance}%",
                                fontSize = 13.sp,
                                color = palette.ink.copy(alpha = 0.8f)
                            )
                        }
                    }
                }

                if (w.isRaining) {
                    Spacer(Modifier.height(6.dp))
                    val trend = w.hourly.firstOrNull()?.rainChance ?: w.rainChance
                    Text(
                        if (trend >= 80) "雨不小，出门带伞，路上慢点"
                        else "有雨，带把伞稳妥",
                        fontSize = 13.sp,
                        color = palette.ink.copy(alpha = 0.9f)
                    )
                }

                // 未来 12 小时降水
                if (w.hourly.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White.copy(alpha = 0.18f)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                "未来 12 小时降水概率",
                                fontSize = 12.sp,
                                color = palette.ink.copy(alpha = 0.85f)
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                w.hourly.forEach { point ->
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(6.dp)
                                                .height((4 + point.rainChance / 3).dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(palette.ink.copy(alpha = 0.85f))
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            point.hour.take(2),
                                            fontSize = 10.sp,
                                            color = palette.ink.copy(alpha = 0.7f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // 预报列表
                val list = if (expanded) w.days else w.days.take(3)
                list.forEachIndexed { index, day ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 34.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            when (index) {
                                0 -> "今天"
                                1 -> "明天"
                                else -> day.label
                            },
                            modifier = Modifier.width(64.dp),
                            fontSize = 14.sp,
                            color = palette.ink
                        )
                        Text(day.text, modifier = Modifier.width(64.dp), fontSize = 14.sp, color = palette.ink.copy(alpha = 0.9f))
                        Spacer(Modifier.weight(1f))
                        Text("${day.min}°", fontSize = 14.sp, color = palette.ink.copy(alpha = 0.75f))
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 8.dp)
                                .width(56.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(palette.ink.copy(alpha = 0.25f))
                        )
                        Text("${day.max}°", fontSize = 14.sp, color = palette.ink)
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    if (expanded) "收起" else "查看近 15 日天气",
                    fontSize = 12.sp,
                    color = palette.ink.copy(alpha = 0.8f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = !expanded }
                        .padding(vertical = 6.dp)
                )

                Spacer(Modifier.height(10.dp))
                Text(
                    "今天穿什么",
                    fontSize = 12.sp,
                    color = palette.ink.copy(alpha = 0.85f)
                )
                Text(w.outfit, fontSize = 14.sp, color = palette.ink)
            }
        }
    }
}

/** 随天气变化的配色。 */
private data class Palette(val gradient: List<Color>, val ink: Color)

private fun paletteFor(w: Weather): Palette {
    val hour = kotlin.time.Clock.System.now()
        .toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault()).hour
    val night = hour < 6 || hour >= 19
    return when {
        w.isRaining -> Palette(
            listOf(Color(0xFF3B4A5A), Color(0xFF5C6E80)),
            Color.White
        )
        w.code in 71..77 -> Palette(
            listOf(Color(0xFF6E7F93), Color(0xFF9AA9BA)),
            Color.White
        )
        night -> Palette(
            listOf(Color(0xFF26323F), Color(0xFF445465)),
            Color.White
        )
        w.text == "晴" -> Palette(
            listOf(Color(0xFFF2A25C), Color(0xFFF7C98B)),
            Color(0xFF3A2A18)
        )
        else -> Palette(
            listOf(Color(0xFF8FA8BF), Color(0xFFC3D2DF)),
            Color(0xFF1F2A33)
        )
    }
}

/** 卡片里的雨。 */
@Composable
private fun RainCanvas(severity: Int) {
    val count = (severity / 8).coerceIn(8, 26)
    val drops = remember(count) {
        List(count) { Random(it).let { r -> Triple(r.nextFloat(), r.nextFloat(), r.nextInt(2) + 1) } }
    }
    val transition = rememberInfiniteTransition(label = "rain")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rainProgress"
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drops.forEach { (fx, fy, speed) ->
            val startX = fx * w + sin((fy + progress) * 6f) * 12f
            val y = ((fy + progress * speed) % 1f) * h
            val len = 14f + 10f * speed
            drawLine(
                color = Color.White.copy(alpha = 0.35f),
                start = Offset(startX, y),
                end = Offset(startX - 6f, y + len),
                strokeWidth = 1.6f,
                cap = StrokeCap.Round
            )
        }
    }
}
