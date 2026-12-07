package com.xingheyuzhuan.shiguangschedule.ui.schedule.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.ui.campus.device.loadPetImage
import kotlinx.coroutines.delay
import androidx.compose.animation.core.infiniteRepeatable
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.painterResource
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.pet_peace
import shiguangschedule.shared.generated.resources.pet_stand
import shiguangschedule.shared.generated.resources.pet_wave
import kotlin.math.roundToInt

private fun currentHour(): Int =
    kotlin.time.Clock.System.now()
        .toLocalDateTime(kotlinx.datetime.TimeZone.of("Asia/Shanghai")).hour

internal object SchedulePetTestTags {
    const val OVERLAY = "schedule_pet_overlay"
    const val AVATAR = "schedule_pet_avatar"
    const val BUBBLE = "schedule_pet_bubble"
    const val HEART = "schedule_pet_heart"
    const val COLLAPSED_PILL = "schedule_pet_collapsed_pill"
}

/** 同一个形象能演的动作，靠旋转/压扁/位移组合出来。 */
private enum class PetAction(val label: String) {
    IDLE("发呆"),
    WALK("散步"),
    JUMP("蹦一下"),
    SPIN("转圈"),
    SHAKE("抖一抖"),
    SQUAT("蹲下"),
    LIE("躺平"),
    WAVE("招手"),
}

/**
 * 课表页的奶蛙挂件。
 *
 * 只有一张形象图，靠 Canvas 变换演出 8 种动作：
 * 散步、蹦跳、转圈、抖一抖、蹲下、躺平、招手、发呆。
 * 单击换台词并随机触发一个动作，双击飘心，长按收起。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SchedulePetOverlay(
    currentWeek: Int?,
    todayCourseCount: Int,
    isSemesterSet: Boolean,
    modifier: Modifier = Modifier,
) {
    val customImage = remember(Unit) { loadPetImage() }
    var poseIndex by remember { mutableStateOf(0) }
    var lineIndex by remember { mutableStateOf(0) }
    var collapsed by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var dragX by remember { mutableStateOf(0f) }
    var dragY by remember { mutableStateOf(0f) }
    var walkX by remember { mutableStateOf(0f) }
    var facing by remember { mutableStateOf(1f) }
    var action by remember { mutableStateOf(PetAction.IDLE) }
    var actionTick by remember { mutableStateOf(0) }
    var showHeart by remember { mutableStateOf(false) }
    var heartTick by remember { mutableStateOf(0) }
    var bubbleOverride by remember { mutableStateOf<String?>(null) }
    var lastActionAt by remember { mutableStateOf(kotlin.time.Clock.System.now().toEpochMilliseconds()) }

    // 每 60 秒对一次表：跨过 23 点 / 6 点不用重启 App 也能自动切换语气
    var nowHour by remember { mutableStateOf(currentHour()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowHour = currentHour()
            delay(60_000L)
        }
    }
    val night = nowHour >= 23 || nowHour < 6
    val poses = remember {
        listOf(Res.drawable.pet_peace, Res.drawable.pet_stand, Res.drawable.pet_wave)
    }
    val lines = remember(currentWeek, todayCourseCount, isSemesterSet, night) {
        when {
            !isSemesterSet -> listOf("还没设开学时间哦", "点左上角去设置吧", "摸摸奶蛙~")
            todayCourseCount <= 0 -> listOf("今天没课，摸鱼！", "记得喝水休息", "第 ${currentWeek ?: 1} 周啦")
            night -> listOf(
                "今天有 $todayCourseCount 节课哦",
                "第 ${currentWeek ?: 1} 周加油！",
                "困了…晚安，早点睡",
            )
            else -> listOf(
                "今天有 $todayCourseCount 节课哦",
                "第 ${currentWeek ?: 1} 周加油！",
                "提前去教室别迟到~",
                "下课记得多喝水",
            )
        }
    }

    // 动作调度：每 3 秒换一个，偶尔走动
    LaunchedEffect(collapsed, isDragging, actionTick) {
        if (collapsed || isDragging) return@LaunchedEffect
        delay(3000L)
        val pool = listOf(
            PetAction.IDLE, PetAction.WALK, PetAction.JUMP, PetAction.SPIN,
            PetAction.SHAKE, PetAction.SQUAT, PetAction.WAVE, PetAction.WALK,
        )
        val next = pool.random()
        action = next
        actionTick += 1
        if (next == PetAction.WALK) {
            val targets = listOf(-70f, -18f, -110f, 6f, -40f)
            val target = targets.random()
            facing = if (target < walkX) -1f else 1f
            walkX = target
            poseIndex = (poseIndex + 1) % poses.size
        }
        lastActionAt = kotlin.time.Clock.System.now().toEpochMilliseconds()
    }

    // 动作持续一段时间后回到发呆
    LaunchedEffect(action, actionTick) {
        if (action == PetAction.IDLE) return@LaunchedEffect
        val hold = when (action) {
            PetAction.SPIN -> 900L
            PetAction.JUMP -> 400L
            PetAction.SHAKE -> 600L
            else -> 1500L
        }
        delay(hold)
        if (action != PetAction.WALK) action = PetAction.IDLE
    }

    // 久坐不动 → 躺平睡觉
    LaunchedEffect(Unit) {
        while (true) {
            delay(5000L)
            val idle = kotlin.time.Clock.System.now().toEpochMilliseconds() - lastActionAt
            if (idle > 45_000 && !isDragging) action = PetAction.LIE
        }
    }

    LaunchedEffect(showHeart) {
        if (showHeart) {
            delay(1000L)
            showHeart = false
        }
    }
    LaunchedEffect(bubbleOverride) {
        if (bubbleOverride != null) {
            delay(2200L)
            bubbleOverride = null
        }
    }

    // 动作 → 视觉参数
    val targetRotation = when (action) {
        PetAction.SPIN -> 360f
        PetAction.SHAKE -> 14f
        PetAction.WAVE -> 8f
        PetAction.LIE -> 90f
        else -> 0f
    }
    val targetScaleY = when (action) {
        PetAction.SQUAT -> 0.82f
        PetAction.JUMP -> 0.92f
        PetAction.LIE -> 0.95f
        else -> 1f
    }
    val targetScaleX = when (action) {
        PetAction.SQUAT -> 1.14f
        PetAction.JUMP -> 1.06f
        else -> 1f
    }
    val targetOffsetY = when (action) {
        PetAction.JUMP -> -16f
        PetAction.LIE -> 26f
        PetAction.SQUAT -> 6f
        else -> 0f
    }

    val rotation by animateFloatAsState(
        targetValue = if (action == PetAction.SHAKE) (if (actionTick % 2 == 0) 14f else -14f) else targetRotation,
        animationSpec = if (action == PetAction.SPIN) tween(900, easing = FastOutSlowInEasing) else spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
        label = "pet-rotation"
    )
    val scaleY by animateFloatAsState(targetScaleY, spring(dampingRatio = 0.45f), label = "pet-scaleY")
    val scaleX by animateFloatAsState(targetScaleX, spring(dampingRatio = 0.45f), label = "pet-scaleX")
    val offsetY by animateFloatAsState(targetOffsetY, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow), label = "pet-offsetY")
    val walk by animateFloatAsState(walkX, tween(1500, easing = FastOutSlowInEasing), label = "pet-walk")

    val breathe by rememberInfiniteTransition(label = "pet-breathe").animateFloat(
        initialValue = -1.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pet-breathe-value",
    )

    if (collapsed) {
        Surface(
            modifier = modifier
                .testTag(SchedulePetTestTags.COLLAPSED_PILL)
                .combinedClickable(onClick = { collapsed = false }, onLongClick = { collapsed = false }),
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp
        ) {
            Text(
                "🐸 奶蛙",
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        return
    }

    Box(modifier = modifier.testTag(SchedulePetTestTags.OVERLAY)) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .offset { IntOffset((walk + dragX).roundToInt(), (offsetY + dragY).roundToInt()) }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { isDragging = true },
                        onDragEnd = { isDragging = false; action = PetAction.JUMP },
                        onDragCancel = { isDragging = false },
                    ) { change, amount ->
                        change.consume()
                        dragX += amount.x
                        dragY += amount.y
                    }
                }
                .combinedClickable(
                    onClick = {
                        lastActionAt = kotlin.time.Clock.System.now().toEpochMilliseconds()
                        lineIndex = (lineIndex + 1) % lines.size
                        poseIndex = (poseIndex + 1) % poses.size
                        bubbleOverride = null
                        action = listOf(
                            PetAction.JUMP, PetAction.SPIN, PetAction.SHAKE,
                            PetAction.SQUAT, PetAction.WAVE, PetAction.JUMP,
                        ).random()
                        actionTick += 1
                    },
                    onDoubleClick = {
                        heartTick += 1
                        showHeart = true
                        bubbleOverride = "嘿嘿~"
                        action = PetAction.SPIN
                        actionTick += 1
                    },
                    onLongClick = { collapsed = true },
                ),
        ) {
            // 气泡不参与翻转，永远是正向文字
            Box(
                modifier = Modifier
                    .testTag(SchedulePetTestTags.BUBBLE)
                    .shadow(3.dp, RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    when {
                        action == PetAction.LIE -> "Zzz…"
                        else -> bubbleOverride ?: lines[lineIndex]
                    },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier.graphicsLayer {
                        val sx = facing * scaleX
                        this.scaleX = sx
                        this.scaleY = scaleY
                        rotationZ = rotation
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.85f)
                    }
                ) {
                    val imageModifier = Modifier
                        .size(92.dp)
                        .offset(y = breathe.dp)
                        .testTag(SchedulePetTestTags.AVATAR)
                    if (customImage != null) {
                        androidx.compose.foundation.Image(
                            bitmap = customImage,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = imageModifier
                        )
                    } else {
                        androidx.compose.foundation.Image(
                            painter = painterResource(poses[poseIndex]),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = imageModifier
                        )
                    }
                }

                if (showHeart) {
                    Text(
                        "❤️",
                        fontSize = 16.sp,
                        modifier = Modifier
                            .testTag(SchedulePetTestTags.HEART)
                            .offset(x = (18 + heartTick * 2).dp, y = (-52 - heartTick * 2).dp)
                    )
                }
            }

            // 落地阴影：动作进行时缩小
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val s = when (action) {
                            PetAction.JUMP -> 0.7f
                            PetAction.LIE -> 1.15f
                            else -> 1f
                        }
                        this.scaleX = s
                        this.scaleY = s
                    }
                    .size(width = 46.dp, height = 8.dp)
                    .background(Color(0x1A000000), RoundedCornerShape(50))
            )
        }
    }
}
