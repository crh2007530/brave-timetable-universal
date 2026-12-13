package com.xingheyuzhuan.shiguangschedule.ui.weather

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * INS 极简杂志风天气详情卡片。
 *
 * 特点：
 * - 低饱和莫兰迪渐变底色，随晴/阴/雨/雪/夜晚柔和变化；
 * - 下雨、下雪均自带连续帧丝滑 Canvas 氛围粒子；
 * - 半透明磨砂质感 12 小时降水柱状图 + 15 日折叠预报 + 穿衣建议。
 */
@Composable
internal fun WeatherHeroCard(
    weather: Weather,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val w = weather
    val palette = paletteFor(w)
    val cardEffect = effectFor(code = w.code, isRaining = w.isRaining, isSnowing = w.isSnowing)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .clickable { expanded = !expanded },
        shape = RoundedCornerShape(26.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
        shadowElevation = 6.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(palette.gradient))
        ) {
            // 卡片内实时雨雪氛围粒子（丝滑连续帧，支持下雨与下雪）
            if (cardEffect != WeatherEffectKind.None) {
                CardAtmosphereCanvas(
                    kind = cardEffect,
                    severity = w.rainChance,
                    tint = palette.ink,
                )
            }

            Column(modifier = Modifier.padding(20.dp)) {
                // 顶部温度 & 天气状态
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = "${w.temp}",
                        fontSize = 68.sp,
                        fontWeight = FontWeight.ExtraLight,
                        letterSpacing = (-2).sp,
                        color = palette.ink,
                    )
                    Text(
                        text = "°",
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Light,
                        color = palette.ink.copy(alpha = 0.78f),
                    )
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = palette.glassFill,
                            border = BorderStroke(0.8.dp, palette.glassBorder),
                        ) {
                            Text(
                                text = w.text,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.ink,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "H ${w.todayMax}°  ·  L ${w.todayMin}°",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.ink.copy(alpha = 0.82f),
                        )
                        if (w.rainChance > 0) {
                            Text(
                                text = "降水概率 ${w.rainChance}%",
                                fontSize = 12.sp,
                                color = palette.ink.copy(alpha = 0.74f),
                            )
                        }
                    }
                }

                if (w.isRaining || w.isSnowing) {
                    Spacer(Modifier.height(8.dp))
                    val trend = w.hourly.firstOrNull()?.rainChance ?: w.rainChance
                    val tip = when {
                        w.isSnowing -> "窗外飘雪，路面微滑，出门慢些走"
                        trend >= 80 -> "雨势不小，记得带伞，路上注意防滑"
                        else -> "空气微湿有小雨，随手带把伞更安心"
                    }
                    Text(
                        text = tip,
                        fontSize = 13.sp,
                        color = palette.ink.copy(alpha = 0.88f),
                    )
                }

                // 未来 12 小时降水柱状图（磨砂玻璃内卡）
                if (w.hourly.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.glassFill,
                        border = BorderStroke(0.8.dp, palette.glassBorder),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                text = "未来 12 小时降水概率",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.ink.copy(alpha = 0.78f),
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                w.hourly.forEach { point ->
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(5.dp)
                                                .height((4 + point.rainChance / 3).coerceAtMost(36).dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(
                                                    palette.ink.copy(
                                                        alpha = if (point.rainChance >= 40) 0.88f else 0.42f
                                                    )
                                                )
                                        )
                                        Spacer(Modifier.height(5.dp))
                                        Text(
                                            text = point.hour.take(2),
                                            fontSize = 10.sp,
                                            color = palette.ink.copy(alpha = 0.68f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // 预报列表
                val list = if (expanded) w.days else w.days.take(3)
                list.forEachIndexed { index, day ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 34.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = when (index) {
                                0 -> "今天"
                                1 -> "明天"
                                else -> day.label
                            },
                            modifier = Modifier.width(64.dp),
                            fontSize = 14.sp,
                            fontWeight = if (index == 0) FontWeight.SemiBold else FontWeight.Normal,
                            color = palette.ink,
                        )
                        Text(
                            text = day.text,
                            modifier = Modifier.width(68.dp),
                            fontSize = 13.5.sp,
                            color = palette.ink.copy(alpha = 0.86f),
                        )
                        Spacer(Modifier.weight(1f))
                        Text("${day.min}°", fontSize = 13.5.sp, color = palette.ink.copy(alpha = 0.72f))
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 8.dp)
                                .width(52.dp)
                                .height(3.5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.ink.copy(alpha = 0.24f))
                        )
                        Text("${day.max}°", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = palette.ink)
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (expanded) "收起预报" else "展开近 15 日天气 ▾",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.ink.copy(alpha = 0.78f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = !expanded }
                        .padding(vertical = 6.dp),
                )

                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.glassFill,
                    border = BorderStroke(0.8.dp, palette.glassBorder),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 13.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = "今日穿搭灵感",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.ink.copy(alpha = 0.72f),
                        )
                        Text(
                            text = w.outfit,
                            fontSize = 13.5.sp,
                            color = palette.ink,
                        )
                    }
                }
            }
        }
    }
}

/** 低饱和莫兰迪 INS 配色。 */
private data class Palette(
    val gradient: List<Color>,
    val ink: Color,
    val glassFill: Color,
    val glassBorder: Color,
)

private fun paletteFor(w: Weather): Palette {
    val hour = kotlin.time.Clock.System.now()
        .toLocalDateTime(TimeZone.currentSystemDefault()).hour
    val night = hour < 6 || hour >= 19
    return when {
        w.isSnowing || w.code in 71..77 || w.code in 85..86 -> Palette(
            gradient = listOf(Color(0xFF7B8FA3), Color(0xFFAABCCB), Color(0xFFD5E1EC)),
            ink = Color(0xFF1E2B38),
            glassFill = Color.White.copy(alpha = 0.34f),
            glassBorder = Color.White.copy(alpha = 0.52f),
        )
        w.isRaining -> Palette(
            gradient = listOf(Color(0xFF4C5E70), Color(0xFF6B7F93), Color(0xFF8C9FB1)),
            ink = Color(0xFFF8FAFC),
            glassFill = Color.White.copy(alpha = 0.14f),
            glassBorder = Color.White.copy(alpha = 0.24f),
        )
        night -> Palette(
            gradient = listOf(Color(0xFF283342), Color(0xFF3E4E62)),
            ink = Color(0xFFF1F5F9),
            glassFill = Color.White.copy(alpha = 0.12f),
            glassBorder = Color.White.copy(alpha = 0.20f),
        )
        w.text == "晴" -> Palette(
            gradient = listOf(Color(0xFFE7B98A), Color(0xFFF3D5B1), Color(0xFFFBF0DE)),
            ink = Color(0xFF3E2A14),
            glassFill = Color.White.copy(alpha = 0.36f),
            glassBorder = Color.White.copy(alpha = 0.55f),
        )
        else -> Palette(
            gradient = listOf(Color(0xFF93A8BC), Color(0xFFBDCAD8), Color(0xFFDFE7EE)),
            ink = Color(0xFF22303D),
            glassFill = Color.White.copy(alpha = 0.30f),
            glassBorder = Color.White.copy(alpha = 0.48f),
        )
    }
}

/** 详情卡片内部的轻盈雨/雪粒子（连续时间帧，无瞬移）。 */
@Composable
private fun CardAtmosphereCanvas(
    kind: WeatherEffectKind,
    severity: Int,
    tint: Color,
) {
    var elapsedSec by remember(kind) { mutableFloatStateOf(0f) }
    LaunchedEffect(kind) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    elapsedSec += ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                }
                last = now
            }
        }
    }

    val count = if (kind == WeatherEffectKind.Snow) 24 else (severity / 5).coerceIn(14, 28)
    val seeds = remember(kind, count) {
        val r = Random(kind.ordinal * 409 + 17)
        List(count) {
            floatArrayOf(
                r.nextFloat(), // x0
                r.nextFloat(), // y0
                r.nextFloat(), // speed factor
                r.nextFloat(), // size / length factor
                r.nextFloat() * (2f * PI.toFloat()), // phase
            )
        }
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (kind == WeatherEffectKind.Snow) {
            seeds.forEach { s ->
                val speed = 0.07f + s[2] * 0.06f
                val progress = (s[1] + elapsedSec * speed) % 1.1f - 0.05f
                val y = progress * h
                val x = ((s[0] * w + sin(elapsedSec * 0.9f + s[4]) * 12.dp.toPx()) % w + w) % w
                val rad = (1.6f + s[3] * 2.6f).dp.toPx()
                val alpha = 0.25f + s[3] * 0.35f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = alpha), Color.Transparent),
                        center = Offset(x, y),
                        radius = rad * 1.4f,
                    ),
                    radius = rad * 1.4f,
                    center = Offset(x, y),
                )
            }
        } else {
            val slope = -0.20f
            seeds.forEach { s ->
                val speed = 0.65f + s[2] * 0.45f
                val progress = (s[1] + elapsedSec * speed) % 1.15f - 0.07f
                val headY = progress * h
                val headX = ((s[0] + progress * slope * (h / w.coerceAtLeast(1f))) % 1f + 1f) % 1f * w
                val len = (18f + s[3] * 22f).dp.toPx()
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, tint.copy(alpha = 0.22f + s[3] * 0.16f)),
                        start = Offset(headX - len * slope, headY - len),
                        end = Offset(headX, headY),
                    ),
                    start = Offset(headX - len * slope, headY - len),
                    end = Offset(headX, headY),
                    strokeWidth = (0.9f + s[3] * 0.5f).dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
