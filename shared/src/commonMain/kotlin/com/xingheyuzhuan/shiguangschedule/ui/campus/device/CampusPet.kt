package com.xingheyuzhuan.shiguangschedule.ui.campus.device

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.pet_peace
import shiguangschedule.shared.generated.resources.pet_stand
import shiguangschedule.shared.generated.resources.pet_wave

/** 宠物的心情，由余额决定。 */
internal enum class PetMood { HAPPY, POOR, SLEEPY }

/** 宠物台词：余额决定语气，点它会轮换。 */
internal fun petLines(balance: Double?): List<String> = when {
    balance == null -> listOf("还没登录呢…", "点我登录洗澡", "我在等你")
    balance <= 0.0 -> listOf("没钱了！", "余额 0 元…", "去官方充点吧", "我饿了")
    balance < 5.0 -> listOf("快没钱了…", "省着点洗", "还能洗一次吧")
    else -> listOf("还有钱~", "随便洗！", "水温刚好", "别洗太久哦")
}

internal fun petMood(balance: Double?): PetMood = when {
    balance == null -> PetMood.SLEEPY
    balance <= 0.0 -> PetMood.POOR
    else -> PetMood.HAPPY
}

private val BODY = Color(0xFFF6C846)
private val BODY_DARK = Color(0xFFE9B32F)
private val BELLY = Color(0xFFF7E6B8)
private val LIMB = Color(0xFF7A6A38)
private val IRIS = Color(0xFF7BC043)
private val PUPIL = Color(0xFF1E1A14)
private val TONGUE = Color(0xFFF08A8A)

/**
 * 趴在三环上的小宠物（原创造型：黄身体 + 浅色大肚皮 + 橄榄四肢 + 大绿眼）。
 *
 * - 呼吸浮动：1400ms 来回
 * - 爪子垂在圆环前沿，身体压在环上沿
 * - 心情：有钱笑、没钱撇嘴、没登录闭眼发呆
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PetOnRing(
    message: String,
    mood: PetMood,
    onTap: () -> Unit,
    onLongPress: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val customImage = remember(Unit) { loadPetImage() }
    val transform = remember(Unit) { loadPetTransform() }
    val transition = rememberInfiniteTransition(label = "pet-bob")
    val bob by transition.animateFloat(
        initialValue = -1.8f,
        targetValue = 1.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pet-bob-value"
    )

    Column(
        modifier = modifier.combinedClickable(onClick = onTap, onLongClick = onLongPress),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(10.dp))
                .padding(horizontal = 7.dp, vertical = 3.dp)
        ) {
            Text(
                message,
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }

        if (customImage != null) {
            // 原图按比例显示，可缩放与上下微调，方便"趴"在圆环上
            androidx.compose.foundation.Image(
                bitmap = customImage,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                modifier = Modifier
                    .size(70.dp * transform.scale, 56.dp * transform.scale)
                    .offset(y = bob.dp + transform.offsetY.dp)
            )
        } else {
            // 内置形象：用户自己画的三张姿态，按心情切换
            val pose = when (mood) {
                PetMood.HAPPY -> Res.drawable.pet_peace
                PetMood.POOR -> Res.drawable.pet_stand
                PetMood.SLEEPY -> Res.drawable.pet_wave
            }
            androidx.compose.foundation.Image(
                painter = org.jetbrains.compose.resources.painterResource(pose),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                modifier = Modifier
                    .size(64.dp * transform.scale, 64.dp * transform.scale)
                    .offset(y = bob.dp + transform.offsetY.dp)
            )
        }
    }
}

private fun DrawScope.drawNailong(mood: PetMood) {
    val w = size.width
    val h = size.height
    val cx = w * 0.50f

    // 垂在环前的两只脚（先画，压在身体下）
    drawOval(LIMB, topLeft = Offset(w * 0.18f, h * 0.84f), size = Size(w * 0.24f, h * 0.14f))
    drawOval(LIMB, topLeft = Offset(w * 0.58f, h * 0.84f), size = Size(w * 0.24f, h * 0.14f))

    // 身体：上窄下宽的梨形
    val body = Path().apply {
        moveTo(cx, h * 0.08f)
        cubicTo(w * 0.86f, h * 0.10f, w * 0.94f, h * 0.48f, w * 0.90f, h * 0.74f)
        cubicTo(w * 0.88f, h * 0.92f, w * 0.12f, h * 0.92f, w * 0.10f, h * 0.74f)
        cubicTo(w * 0.06f, h * 0.48f, w * 0.14f, h * 0.10f, cx, h * 0.08f)
        close()
    }
    drawPath(body, BODY)

    // 大肚皮
    drawOval(
        color = BELLY,
        topLeft = Offset(w * 0.20f, h * 0.46f),
        size = Size(w * 0.60f, h * 0.40f)
    )

    // 两侧爪子
    drawOval(LIMB, topLeft = Offset(w * 0.02f, h * 0.52f), size = Size(w * 0.20f, h * 0.16f))
    drawOval(LIMB, topLeft = Offset(w * 0.78f, h * 0.52f), size = Size(w * 0.20f, h * 0.16f))

    // 头顶高光
    drawOval(
        color = Color(0x33FFFFFF),
        topLeft = Offset(w * 0.26f, h * 0.12f),
        size = Size(w * 0.30f, h * 0.18f)
    )

    // 眼睛
    val eyeY = h * 0.30f
    listOf(w * 0.34f, w * 0.66f).forEach { eyeX ->
        drawCircle(Color.White, radius = w * 0.115f, center = Offset(eyeX, eyeY))
        drawCircle(IRIS, radius = w * 0.085f, center = Offset(eyeX, eyeY))
        drawCircle(PUPIL, radius = w * 0.045f, center = Offset(eyeX, eyeY + h * 0.008f))
        drawCircle(Color(0xCCFFFFFF), radius = w * 0.018f, center = Offset(eyeX - w * 0.02f, eyeY - h * 0.02f))
    }

    // 嘴：有钱张嘴吐舌 / 没钱撇嘴
    when (mood) {
        PetMood.HAPPY -> {
            val mouth = Path().apply {
                moveTo(w * 0.40f, h * 0.44f)
                quadraticTo(cx, h * 0.56f, w * 0.60f, h * 0.44f)
            }
            drawPath(mouth, PUPIL, style = Stroke(width = w * 0.022f))
            drawOval(
                TONGUE,
                topLeft = Offset(w * 0.46f, h * 0.46f),
                size = Size(w * 0.08f, h * 0.07f)
            )
        }
        PetMood.POOR -> {
            val mouth = Path().apply {
                moveTo(w * 0.42f, h * 0.50f)
                quadraticTo(cx, h * 0.44f, w * 0.58f, h * 0.50f)
            }
            drawPath(mouth, PUPIL, style = Stroke(width = w * 0.022f))
            // 一滴泪
            drawOval(
                Color(0xAA8ECAE6),
                topLeft = Offset(w * 0.26f, h * 0.36f),
                size = Size(w * 0.05f, h * 0.08f)
            )
        }
        PetMood.SLEEPY -> {
            drawLine(
                BODY_DARK,
                start = Offset(w * 0.42f, h * 0.48f),
                end = Offset(w * 0.58f, h * 0.48f),
                strokeWidth = w * 0.02f
            )
        }
    }
}
