package com.xingheyuzhuan.shiguangschedule.ui.campus.expense

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 微信式的底部输入栏：左边一个「语音 / 键盘」切换，
 * 语音模式下是「按住 说话」（松手发送），文字模式下是输入框 + 发送。
 */
@Composable
internal fun ChatInputBar(
    input: String,
    onInputChange: (String) -> Unit,
    listening: Boolean,
    partial: String,
    onSend: () -> Unit,
    onVoiceStart: () -> Unit,
    onVoiceStop: () -> Unit,
) {
    var voiceMode by remember { mutableStateOf(true) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 6.dp
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            if (voiceMode && (listening || partial.isNotBlank())) {
                Text(
                    if (partial.isBlank()) "正在听…" else "听到：$partial",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                // 语音 / 键盘 切换（微信那个小圆按钮）
                Surface(
                    onClick = { voiceMode = !voiceMode },
                    modifier = Modifier.size(44.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            if (voiceMode) "⌨" else "🎤",
                            fontSize = 18.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                if (voiceMode) {
                    // 按住说话
                    val label = when {
                        listening -> "松开发送"
                        else -> "按住 说话"
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onPress = {
                                        onVoiceStart()
                                        // 松手（或被取消）就结束并发送
                                        tryAwaitRelease()
                                        onVoiceStop()
                                    }
                                )
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = if (listening) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                label,
                                fontSize = 15.sp,
                                fontWeight = if (listening) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = input,
                        onValueChange = onInputChange,
                        singleLine = true,
                        placeholder = { Text("说一句：食堂吃饭十五块", fontSize = 13.sp) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.width(8.dp))

                if (!voiceMode) {
                    Surface(
                        onClick = onSend,
                        modifier = Modifier.heightIn(min = 44.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "发送",
                                fontSize = 14.sp,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}
