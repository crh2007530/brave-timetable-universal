package com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/**
 * 「今天去哪复习」入口卡片。
 *
 * 期末周用得多：一眼看到现在几点、大概第几节，点一下直奔空教室查询。
 */
@Composable
internal fun StudyNowCard(
    onOpenFreeRoom: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val now = kotlin.time.Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
    val hour = now.hour
    val minute = now.minute
    val clock = "%02d:%02d".format(hour, minute)

    // 按学校作息粗算当前节次（08:20 起，每节 45 分钟，课间 10 分钟）
    val period = when {
        hour < 8 -> null
        hour == 8 && minute < 20 -> null
        hour < 10 -> "第 1–2 节"
        hour < 12 -> "第 3–4 节"
        hour < 14 -> "午休"
        hour < 16 -> "第 5–6 节"
        hour < 18 -> "第 7–8 节"
        hour < 20 -> "第 9–10 节"
        else -> null
    }

    val suggestion = when (period) {
        null -> "现在没有课，适合去自习"
        "午休" -> "午休时间，教室基本都空"
        else -> "现在 $period，查一下哪间空着"
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("📚", fontSize = 22.sp)
                Spacer(Modifier.height(0.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp)
                ) {
                    Text(
                        "今天去哪复习",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "$clock · $suggestion",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            RoundedCornerShape(10.dp)
                        )
                        .padding(horizontal = 12.dp),
                    onClick = onOpenFreeRoom
                ) {
                    Text(
                        "查空教室",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    "期末周建议：上午 8:00 前到教室，下午 14:00 后人多",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 12.dp)
                )
            }
        }
    }
}
