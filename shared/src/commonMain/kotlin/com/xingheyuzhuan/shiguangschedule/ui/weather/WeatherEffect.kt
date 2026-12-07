package com.xingheyuzhuan.shiguangschedule.ui.weather

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin
import kotlin.random.Random

/** 天气特效种类。 */
internal enum class WeatherEffectKind { None, Rain, Drizzle, Snow }

internal fun effectFor(code: Int, isRaining: Boolean, isSnowing: Boolean): WeatherEffectKind = when {
    isSnowing || code in 71..77 || code in 85..86 -> WeatherEffectKind.Snow
    code in 51..57 -> WeatherEffectKind.Drizzle
    isRaining || code in 61..67 || code in 80..82 || code in 95..99 -> WeatherEffectKind.Rain
    else -> WeatherEffectKind.None
}

/**
 * 天气特效（分三层视差 + 落地水花 + 点按互动）。
 *
 * 思路来自两个开源工程：
 *   · jquievreux/flux：分层粒子生成器画雨/雪/云
 *   · PiotrPrus/ParticleEmitter：重力 + 混合模式 + Canvas 批量渲染
 *
 * 互动：在页面上点一下，会在手指位置炸开一圈涟漪 + 一小簇水花。
 */
@Composable
internal fun WeatherEffect(
    kind: WeatherEffectKind,
    severity: Int,
    modifier: Modifier = Modifier,
) {
    if (kind == WeatherEffectKind.None) return

    val rand = remember(kind) { Random(kind.ordinal * 617 + 3) }

    // 三层粒子：远（小、淡、慢）/ 中 / 近（大、实、快）
    val layers = remember(kind, severity) {
        List(3) { layer ->
            val density = when (layer) {
                0 -> 16
                1 -> 12
                else -> 7
            } * if (kind == WeatherEffectKind.Drizzle) 1 else 2
            List(density) {
                Particle(
                    x = rand.nextFloat(),
                    phase = rand.nextFloat(),
                    speed = when (kind) {
                        WeatherEffectKind.Snow -> (0.16f + layer * 0.06f) + rand.nextFloat() * 0.12f
                        WeatherEffectKind.Drizzle -> (0.45f + layer * 0.14f) + rand.nextFloat() * 0.2f
                        else -> (0.55f + layer * 0.2f) + rand.nextFloat() * 0.25f
                    },
                    length = when (kind) {
                        WeatherEffectKind.Snow -> 0f
                        WeatherEffectKind.Drizzle -> 20f + layer * 8f + rand.nextFloat() * 14f
                        else -> 34f + layer * 22f + rand.nextFloat() * 30f
                    },
                    width = when (kind) {
                        WeatherEffectKind.Snow -> 2.2f + layer * 1.3f + rand.nextFloat() * 1.6f
                        WeatherEffectKind.Drizzle -> 2.0f + layer * 0.8f
                        else -> 3.0f + layer * 2.2f + rand.nextFloat() * 1.4f
                    },
                    alpha = when (layer) {
                        0 -> 0.22f
                        1 -> 0.38f
                        else -> 0.62f
                    },
                    sway = 4f + layer * 7f + rand.nextFloat() * 8f,
                )
            }
        }
    }

    // 点击产生的涟漪
    val ripples = remember { mutableStateListOf<RippleMark>() }

    val transition = rememberInfiniteTransition(label = "weatherFx")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (kind) {
                    WeatherEffectKind.Snow -> 6000
                    WeatherEffectKind.Drizzle -> 1800
                    else -> 1300
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "weatherFxT"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(kind) {
                detectTapGestures { offset ->
                    ripples.add(RippleMark(offset, System.currentTimeMillis()))
                    if (ripples.size > 6) ripples.removeAt(0)
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // 远景一层淡淡的天气色，让雨雪有"空气感"
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(
                        Color(0xFF9DB7D4).copy(alpha = 0.10f),
                        Color(0xFFB9CADC).copy(alpha = 0.04f),
                        Color.Transparent
                    )
                )
            )

            layers.forEachIndexed { layerIndex, layer ->
                layer.forEach { p ->
                    val travel = (p.phase + t * p.speed) % 1.12f - 0.04f
                    val y = travel * h
                    val x = p.x * w + sin(travel * 7f + p.phase * 9f) * p.sway

                    if (kind == WeatherEffectKind.Snow) {
                        drawSnow(x, y, p)
                    } else {
                        drawRain(x, y, p, layerIndex)
                        // 快落到底时冒水花
                        if (travel > 0.9f) {
                            drawSplash(x, h, (travel - 0.9f) / 0.22f, p)
                        }
                    }
                }
            }

            // 雪堆积
            if (kind == WeatherEffectKind.Snow) {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.30f))
                    ),
                    topLeft = Offset(0f, h - 30f),
                    size = Size(w, 30f)
                )
            }

            // 涟漪
            val now = System.currentTimeMillis()
            ripples.forEach { mark ->
                val age = (now - mark.at) / 900f
                if (age in 0f..1f) {
                    drawRipple(mark.at2, age, kind)
                }
            }
        }
    }
}

/** 雨滴：带渐变尾巴的弧线。 */
private fun DrawScope.drawRain(x: Float, y: Float, p: Particle, layer: Int) {
    val path = Path().apply {
        moveTo(x, y)
        quadraticBezierTo(x - 3f, y + p.length * 0.55f, x - 7f, y + p.length)
    }
    drawPath(
        path = path,
        brush = Brush.verticalGradient(
            listOf(
                Color(0xFF7FAEE8).copy(alpha = p.alpha * 0.25f),
                Color(0xFF3F7FD6).copy(alpha = p.alpha)
            )
        ),
        style = Stroke(width = p.width, cap = StrokeCap.Round)
    )
    if (layer == 2) {
        drawPath(
            path = path,
            color = Color.White.copy(alpha = 0.35f),
            style = Stroke(width = p.width * 0.3f, cap = StrokeCap.Round)
        )
    }
}

/** 落地水花：两三个小白点往上弹。 */
private fun DrawScope.drawSplash(x: Float, h: Float, progress: Float, p: Particle) {
    val spread = 6f + 14f * progress
    val rise = 10f * (1f - progress)
    val alpha = (1f - progress) * 0.55f
    if (alpha <= 0f) return
    drawCircle(
        color = Color.White.copy(alpha = alpha * 0.8f),
        radius = 1.6f,
        center = Offset(x - spread * 0.3f, h - 2f - rise)
    )
    drawCircle(
        color = Color.White.copy(alpha = alpha),
        radius = 1.2f,
        center = Offset(x + spread * 0.3f, h - 2f - rise * 0.7f)
    )
}

/** 雪花：柔和光晕 + 轻微摇摆。 */
private fun DrawScope.drawSnow(x: Float, y: Float, p: Particle) {
    drawCircle(
        color = Color.White.copy(alpha = p.alpha * 0.25f),
        radius = p.width * 2.4f,
        center = Offset(x, y)
    )
    drawCircle(
        color = Color.White.copy(alpha = p.alpha),
        radius = p.width,
        center = Offset(x, y)
    )
}

/** 点击涟漪：雨是水波纹，雪是白色扩散。 */
private fun DrawScope.drawRipple(center: Offset, progress: Float, kind: WeatherEffectKind) {
    val radius = 16f + 90f * progress
    val alpha = (1f - progress) * 0.5f
    val color = if (kind == WeatherEffectKind.Snow) Color.White else Color(0xFF5B9AE0)
    drawCircle(
        color = color.copy(alpha = alpha * 0.7f),
        radius = radius,
        center = center,
        style = Stroke(width = 2.2f)
    )
    drawCircle(
        color = color.copy(alpha = alpha * 0.35f),
        radius = radius * 0.6f,
        center = center,
        style = Stroke(width = 1.4f)
    )
}

private data class Particle(
    val x: Float,
    val phase: Float,
    val speed: Float,
    val length: Float,
    val width: Float,
    val alpha: Float,
    val sway: Float,
)

private data class RippleMark(val at2: Offset, val at: Long)

/**
 * 天气气泡：下雨/下雪时自动冒一句提醒，可以点掉。
 */
@Composable
internal fun UmbrellaBubble(
    text: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            shadowElevation = 2.dp
        ) {
            Row(
                modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                TextButton(
                    modifier = Modifier.heightIn(min = 32.dp),
                    onClick = onDismiss
                ) { Text("知道了", fontSize = 12.sp) }
            }
        }
    }
}
