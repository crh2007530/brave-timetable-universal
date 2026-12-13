package com.xingheyuzhuan.shiguangschedule.ui.weather

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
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
 * INS 极简氛围感天气特效（奶油杂志风 / 低饱和莫兰迪色 / 连续物理帧驱动）。
 *
 * 特点：
 * - 使用 `withFrameNanos` 连续时间轴，彻底消除循环归零导致的粒子瞬移与卡顿；
 * - 纯视觉氛围层，绝不拦截底层课表的滑动与点击；
 * - 雨天：低饱和莫兰迪雾蓝斜切细雨丝（统一自然风向，不扭曲）+ 窗面微光水珠 + 透视椭圆水波纹；
 * - 雪天：柔焦散景 Bokeh 光斑 + 缓慢自转极简六瓣冰晶 + 双频空气阻力飘落 + 上下柔雾淡入淡出。
 */
@Composable
internal fun WeatherEffect(
    kind: WeatherEffectKind,
    severity: Int,
    modifier: Modifier = Modifier,
) {
    if (kind == WeatherEffectKind.None) return

    // 连续时间推进（秒），永不回跳，120Hz 丝滑飘落
    var elapsedSec by remember(kind) { mutableFloatStateOf(0f) }
    LaunchedEffect(kind) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    elapsedSec += dt
                }
                lastNanos = frameNanos
            }
        }
    }

    val intensity = (severity / 100f).coerceIn(0.35f, 1f)

    val rainStreaks = remember(kind, severity) {
        if (kind == WeatherEffectKind.Snow) emptyList()
        else buildRainStreaks(kind == WeatherEffectKind.Drizzle, intensity)
    }

    val windowDroplets = remember(kind) {
        if (kind == WeatherEffectKind.Snow) emptyList()
        else buildWindowDroplets()
    }

    val snowFlakes = remember(kind, severity) {
        if (kind != WeatherEffectKind.Snow) emptyList()
        else buildSnowFlakes(intensity)
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        when (kind) {
            WeatherEffectKind.Snow -> drawInsSnowScene(w, h, elapsedSec, snowFlakes)
            WeatherEffectKind.Rain,
            WeatherEffectKind.Drizzle -> drawInsRainScene(
                w = w,
                h = h,
                t = elapsedSec,
                isDrizzle = kind == WeatherEffectKind.Drizzle,
                streaks = rainStreaks,
                droplets = windowDroplets,
            )
            WeatherEffectKind.None -> Unit
        }
    }
}

// =========================================================================
// INS 极简雨景：莫兰迪冷雾滤镜 + 纤细斜雨丝 + 玻璃窗微光水珠 + 椭圆水涟漪
// =========================================================================

private data class RainStreak(
    val layer: Int,      // 0 远景雾丝 / 1 中景清丝 / 2 近景轻柔雨线
    val x0: Float,       // 初始水平归一化位置
    val y0: Float,       // 初始垂直归一化位置
    val speed: Float,    // 屏幕高度 / 秒
    val lengthDp: Float, // 雨丝长度
    val widthDp: Float,  // 雨丝粗细（极克制）
    val alpha: Float,
)

private data class GlassDroplet(
    val x: Float,
    val yStart: Float,
    val radiusDp: Float,
    val cycleSec: Float,
    val phase: Float,
    val slideDp: Float,
)

private fun buildRainStreaks(isDrizzle: Boolean, intensity: Float): List<RainStreak> {
    val rand = Random(if (isDrizzle) 5021 else 8819)
    val scale = if (isDrizzle) 0.72f else (0.75f + 0.35f * intensity)
    val counts = listOf(
        (22 * scale).toInt().coerceAtLeast(12),
        (16 * scale).toInt().coerceAtLeast(8),
        (7 * scale).toInt().coerceAtLeast(4),
    )
    return buildList {
        counts.forEachIndexed { layer, count ->
            repeat(count) {
                add(
                    RainStreak(
                        layer = layer,
                        x0 = rand.nextFloat(),
                        y0 = rand.nextFloat(),
                        speed = when (layer) {
                            0 -> (if (isDrizzle) 0.36f else 0.56f) + rand.nextFloat() * 0.14f
                            1 -> (if (isDrizzle) 0.52f else 0.80f) + rand.nextFloat() * 0.20f
                            else -> (if (isDrizzle) 0.68f else 1.05f) + rand.nextFloat() * 0.24f
                        },
                        lengthDp = when (layer) {
                            0 -> (if (isDrizzle) 14f else 22f) + rand.nextFloat() * 10f
                            1 -> (if (isDrizzle) 22f else 36f) + rand.nextFloat() * 16f
                            else -> (if (isDrizzle) 30f else 52f) + rand.nextFloat() * 20f
                        },
                        widthDp = when (layer) {
                            0 -> 0.75f
                            1 -> 1.1f + rand.nextFloat() * 0.25f
                            else -> 1.55f + rand.nextFloat() * 0.35f
                        },
                        alpha = when (layer) {
                            0 -> 0.18f + rand.nextFloat() * 0.08f
                            1 -> 0.30f + rand.nextFloat() * 0.12f
                            else -> 0.42f + rand.nextFloat() * 0.14f
                        },
                    )
                )
            }
        }
    }
}

private fun buildWindowDroplets(): List<GlassDroplet> {
    val rand = Random(3307)
    // 仅在屏幕两侧与上缘点缀少量玻璃小水珠，不遮挡中间课表文字
    val anchors = listOf(0.06f, 0.12f, 0.86f, 0.93f, 0.09f, 0.90f, 0.18f, 0.82f)
    return anchors.mapIndexed { idx, xBase ->
        GlassDroplet(
            x = (xBase + (rand.nextFloat() - 0.5f) * 0.05f).coerceIn(0.03f, 0.97f),
            yStart = 0.08f + (idx % 4) * 0.18f + rand.nextFloat() * 0.08f,
            radiusDp = 2.0f + rand.nextFloat() * 1.8f,
            cycleSec = 7.5f + rand.nextFloat() * 5.5f,
            phase = rand.nextFloat(),
            slideDp = 22f + rand.nextFloat() * 34f,
        )
    }
}

private fun DrawScope.drawInsRainScene(
    w: Float,
    h: Float,
    t: Float,
    isDrizzle: Boolean,
    streaks: List<RainStreak>,
    droplets: List<GlassDroplet>,
) {
    // 1. 极淡的莫兰迪雨天冷雾顶光（克制通透，不脏底色）
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to Color(0xFFA8BACD).copy(alpha = if (isDrizzle) 0.11f else 0.15f),
                0.35f to Color(0xFFC5D3E0).copy(alpha = 0.05f),
                0.78f to Color.Transparent,
                1.0f to Color(0xFF9FB4C8).copy(alpha = 0.06f),
            )
        )
    )

    // 统一自然斜风角（约 11°~13°，柔和稳定，绝不蛇形摇摆）
    val windSlope = if (isDrizzle) -0.16f else -0.21f
    val rainHeadColor = Color(0xFF6B89A8) // 低饱和莫兰迪雾蓝
    val rainHighlight = Color(0xFFF3F8FD) // 玻璃微光白

    streaks.forEach { s ->
        val raw = (s.y0 + t * s.speed) % 1.18f
        val progress = raw - 0.09f // [-0.09, 1.09]
        val headY = progress * h
        // 让雨丝沿着统一风向自然斜落并循环水平包裹
        val wrapX = ((s.x0 + progress * windSlope * (h / w.coerceAtLeast(1f))) % 1f + 1f) % 1f
        val headX = wrapX * w

        val lenPx = s.lengthDp.dp.toPx()
        val tailX = headX - lenPx * windSlope
        val tailY = headY - lenPx

        // 上下边缘柔和淡入淡出
        val edgeFade = when {
            progress < 0.06f -> ((progress + 0.09f) / 0.15f).coerceIn(0f, 1f)
            progress > 0.88f -> ((1.02f - progress) / 0.14f).coerceIn(0f, 1f)
            else -> 1f
        }
        val a = s.alpha * edgeFade
        if (a > 0.01f) {
            val strokePx = s.widthDp.dp.toPx()
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(
                        rainHeadColor.copy(alpha = 0f),
                        rainHeadColor.copy(alpha = a * 0.55f),
                        rainHeadColor.copy(alpha = a),
                    ),
                    start = Offset(tailX, tailY),
                    end = Offset(headX, headY),
                ),
                start = Offset(tailX, tailY),
                end = Offset(headX, headY),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
            // 近景雨丝加一缕极细高光，模拟玻璃反光质感
            if (s.layer == 2) {
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            rainHighlight.copy(alpha = a * 0.65f),
                        ),
                        start = Offset((tailX + headX) * 0.5f, (tailY + headY) * 0.5f),
                        end = Offset(headX, headY),
                    ),
                    start = Offset((tailX + headX) * 0.5f, (tailY + headY) * 0.5f),
                    end = Offset(headX, headY),
                    strokeWidth = strokePx * 0.42f,
                    cap = StrokeCap.Round,
                )
            }
        }

        // 近中景雨丝落到底部时泛起克制的扁椭圆透视水波纹
        if (s.layer >= 1 && progress in 0.90f..1.08f) {
            val rp = ((progress - 0.90f) / 0.18f).coerceIn(0f, 1f)
            val rippleAlpha = (1f - rp) * (if (s.layer == 2) 0.34f else 0.20f)
            if (rippleAlpha > 0.01f) {
                val rx = (4.dp.toPx() + 18.dp.toPx() * rp)
                val ry = rx * 0.28f
                val groundY = h - 10.dp.toPx() - (2 - s.layer) * 4.dp.toPx()
                drawOval(
                    color = rainHeadColor.copy(alpha = rippleAlpha),
                    topLeft = Offset(headX - rx, groundY - ry),
                    size = Size(rx * 2f, ry * 2f),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
        }
    }

    // 2. INS 咖啡馆窗景灵魂：屏幕边缘几颗半透明玻璃小水珠（缓慢停顿+轻滑）
    droplets.forEach { d ->
        val p = ((t / d.cycleSec) + d.phase) % 1f
        // 0..0.15 淡入，0.15..0.55 静静贴窗，0.55..0.85 轻缓下滑，0.85..1.0 淡出
        val alphaFactor = when {
            p < 0.15f -> p / 0.15f
            p > 0.82f -> (1f - p) / 0.18f
            else -> 1f
        }
        val slideProgress = when {
            p < 0.50f -> 0f
            p < 0.88f -> {
                val u = (p - 0.50f) / 0.38f
                u * u * (3f - 2f * u) // smoothstep
            }
            else -> 1f
        }
        val cx = d.x * w
        val cy = d.yStart * h + slideProgress * d.slideDp.dp.toPx()
        val r = d.radiusDp.dp.toPx()
        val baseAlpha = 0.32f * alphaFactor
        if (baseAlpha > 0.01f) {
            // 柔和阴影微底
            drawCircle(
                color = Color(0xFF5A738E).copy(alpha = baseAlpha * 0.45f),
                radius = r * 1.12f,
                center = Offset(cx, cy + r * 0.22f),
            )
            // 半透明水珠本体
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = baseAlpha * 1.15f),
                        Color(0xFFC8D9EA).copy(alpha = baseAlpha * 0.72f),
                        Color(0xFF8AA4BE).copy(alpha = baseAlpha * 0.25f),
                    ),
                    center = Offset(cx - r * 0.28f, cy - r * 0.28f),
                    radius = r * 1.3f,
                ),
                radius = r,
                center = Offset(cx, cy),
            )
            // 左上微高光点
            drawCircle(
                color = Color.White.copy(alpha = baseAlpha * 1.6f),
                radius = r * 0.28f,
                center = Offset(cx - r * 0.32f, cy - r * 0.32f),
            )
        }
    }
}

// =========================================================================
// INS 奶油初雪：柔焦散景 Bokeh + 精致六瓣冰晶 + 双频微风轻飘
// =========================================================================

private data class SnowFlake(
    val layer: Int,       // 0 远景柔焦粉雪 / 1 中景冰晶&初雪 / 2 近景大光斑景深雪
    val x0: Float,
    val y0: Float,
    val speed: Float,     // 屏幕高度 / 秒
    val radiusDp: Float,
    val alpha: Float,
    val swayAmpDp: Float,
    val swayFreq: Float,
    val phase: Float,
    val spinSpeed: Float, // 弧度 / 秒
    val isCrystal: Boolean,
)

private fun buildSnowFlakes(intensity: Float): List<SnowFlake> {
    val rand = Random(202612)
    val scale = 0.75f + 0.35f * intensity
    val counts = listOf(
        (22 * scale).toInt().coerceAtLeast(14),
        (16 * scale).toInt().coerceAtLeast(10),
        (6 * scale).toInt().coerceAtLeast(4),
    )
    return buildList {
        counts.forEachIndexed { layer, count ->
            repeat(count) { idx ->
                add(
                    SnowFlake(
                        layer = layer,
                        x0 = rand.nextFloat(),
                        y0 = rand.nextFloat(),
                        speed = when (layer) {
                            0 -> 0.042f + rand.nextFloat() * 0.022f
                            1 -> 0.068f + rand.nextFloat() * 0.032f
                            else -> 0.095f + rand.nextFloat() * 0.036f
                        },
                        radiusDp = when (layer) {
                            0 -> 2.1f + rand.nextFloat() * 1.5f
                            1 -> 3.6f + rand.nextFloat() * 2.4f
                            else -> 6.8f + rand.nextFloat() * 3.6f
                        },
                        alpha = when (layer) {
                            0 -> 0.52f + rand.nextFloat() * 0.16f
                            1 -> 0.76f + rand.nextFloat() * 0.18f
                            else -> 0.44f + rand.nextFloat() * 0.16f // 前景散景大雪片轻柔虚化
                        },
                        swayAmpDp = when (layer) {
                            0 -> 8f + rand.nextFloat() * 8f
                            1 -> 14f + rand.nextFloat() * 14f
                            else -> 22f + rand.nextFloat() * 16f
                        },
                        swayFreq = 0.55f + rand.nextFloat() * 0.55f,
                        phase = rand.nextFloat() * (2f * PI.toFloat()),
                        spinSpeed = (rand.nextFloat() - 0.5f) * 1.1f,
                        isCrystal = layer == 1 && idx % 3 == 0,
                    )
                )
            }
        }
    }
}

private fun DrawScope.drawInsSnowScene(
    w: Float,
    h: Float,
    t: Float,
    flakes: List<SnowFlake>,
) {
    // 1. 极柔的冬日晨雾银蓝滤镜（让雪花在奶油黄/浅色卡片上依然通透可见）
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to Color(0xFFDCE6F2).copy(alpha = 0.22f),
                0.38f to Color(0xFFEBF1F8).copy(alpha = 0.07f),
                0.82f to Color.Transparent,
                1.0f to Color(0xFFF6F9FC).copy(alpha = 0.18f),
            )
        )
    )

    val frostRim = Color(0xFF7B9AB8) // 温柔冰蓝冷霜微影，让纯白初雪在奶油黄浅底上依然通透清晰

    flakes.forEach { f ->
        val raw = (f.y0 + t * f.speed) % 1.14f
        val progress = raw - 0.07f // [-0.07, 1.07]
        val y = progress * h

        // 双频自然风场：缓慢微风漂移 + 轻盈左右摇摆
        val sway = (
            sin(t * f.swayFreq + f.phase) * 0.72f +
                sin(t * f.swayFreq * 1.9f + f.phase * 1.4f) * 0.28f
            ) * f.swayAmpDp.dp.toPx()
        val driftNorm = (f.x0 + t * 0.008f * (f.layer + 1)) % 1f
        val x = ((driftNorm * w + sway) % w + w) % w

        // 顶部柔和显现，底部优雅融化淡出（不再画生硬积雪条）
        val edgeFade = when {
            progress < 0.08f -> ((progress + 0.07f) / 0.15f).coerceIn(0f, 1f)
            progress > 0.84f -> ((1.02f - progress) / 0.18f).coerceIn(0f, 1f)
            else -> 1f
        }
        val a = f.alpha * edgeFade
        if (a <= 0.01f) return@forEach

        val r = f.radiusDp.dp.toPx()
        val center = Offset(x, y)

        if (f.isCrystal) {
            drawMinimalCrystal(center, r * 1.55f, t * f.spinSpeed + f.phase, a, frostRim)
        } else {
            // 柔焦散景 Bokeh 粉雪：冷霜柔晕 + 羽毛白核
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        frostRim.copy(alpha = a * 0.36f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = r * 2.2f,
                ),
                radius = r * 2.2f,
                center = center,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = a),
                        Color(0xFFF3F8FD).copy(alpha = a * 0.78f),
                        Color.White.copy(alpha = 0f),
                    ),
                    center = center,
                    radius = r * 1.2f,
                ),
                radius = r * 1.2f,
                center = center,
            )
        }
    }
}

/** 极简六瓣几何冰晶：细线星芒 + 细腻短分叉，自带柔光冷霜底，INS 质感不显繁杂。 */
private fun DrawScope.drawMinimalCrystal(
    center: Offset,
    radius: Float,
    angleRad: Float,
    alpha: Float,
    frostColor: Color,
) {
    // 柔光底晕，让精致雪晶在浅色背景上也有柔和层次
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                frostColor.copy(alpha = alpha * 0.22f),
                Color.Transparent,
            ),
            center = center,
            radius = radius * 1.65f,
        ),
        radius = radius * 1.65f,
        center = center,
    )

    val mainStroke = (radius * 0.17f).coerceIn(0.9.dp.toPx(), 1.8.dp.toPx())
    val branchStroke = mainStroke * 0.72f
    val branchStart = radius * 0.56f
    val branchLen = radius * 0.34f
    val branchSpread = (PI / 4.2).toFloat()

    for (i in 0 until 6) {
        val theta = angleRad + i * (PI.toFloat() / 3f)
        val dx = cos(theta)
        val dy = sin(theta)
        val tip = Offset(center.x + dx * radius, center.y + dy * radius)

        // 冰蓝微影衬线（提升浅底通透清晰度）
        drawLine(
            color = frostColor.copy(alpha = alpha * 0.62f),
            start = Offset(center.x, center.y + 0.7.dp.toPx()),
            end = Offset(tip.x, tip.y + 0.7.dp.toPx()),
            strokeWidth = mainStroke * 1.25f,
            cap = StrokeCap.Round,
        )
        // 纯白主枝
        drawLine(
            color = Color.White.copy(alpha = alpha * 0.95f),
            start = center,
            end = tip,
            strokeWidth = mainStroke,
            cap = StrokeCap.Round,
        )

        // 两侧纤细分叉
        val bOrigin = Offset(center.x + dx * branchStart, center.y + dy * branchStart)
        val leftEnd = Offset(
            bOrigin.x + cos(theta - branchSpread) * branchLen,
            bOrigin.y + sin(theta - branchSpread) * branchLen,
        )
        val rightEnd = Offset(
            bOrigin.x + cos(theta + branchSpread) * branchLen,
            bOrigin.y + sin(theta + branchSpread) * branchLen,
        )
        drawLine(
            color = Color.White.copy(alpha = alpha * 0.85f),
            start = bOrigin,
            end = leftEnd,
            strokeWidth = branchStroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = Color.White.copy(alpha = alpha * 0.85f),
            start = bOrigin,
            end = rightEnd,
            strokeWidth = branchStroke,
            cap = StrokeCap.Round,
        )
    }

    // 中心柔光晶核
    drawCircle(
        color = Color.White.copy(alpha = alpha * 0.95f),
        radius = mainStroke * 0.9f,
        center = center,
    )
}

/**
 * INS 磨砂胶囊天气气泡：下雨/下雪时轻盈提示一句，可一键收起。
 */
@Composable
internal fun UmbrellaBubble(
    text: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
            ),
            shadowElevation = 3.dp,
        ) {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                )
                TextButton(
                    modifier = Modifier.heightIn(min = 32.dp),
                    onClick = onDismiss,
                ) {
                    Text(
                        text = "好哒",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
