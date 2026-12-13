package com.xingheyuzhuan.shiguangschedule.ui.campus.expense

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xingheyuzhuan.shiguangschedule.data.campus.expense.Expense
import com.xingheyuzhuan.shiguangschedule.data.campus.expense.ExpenseParser
import com.xingheyuzhuan.shiguangschedule.data.campus.expense.ExpenseQuips
import com.xingheyuzhuan.shiguangschedule.data.campus.expense.ExpenseStore
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/** 聊天里的一条消息。 */
private data class ChatMsg(
    val fromMe: Boolean,
    val text: String,
    val amount: Double? = null,
    val category: String? = null,
)

/**
 * 记账本：像微信一样聊天记账。
 *
 * 你说一句（打字或语音），奶龙回「记住了」+ 一句调侃，同时把这个月统计算好。
 */
@Composable
internal actual fun ExpenseChatScreen(onClose: () -> Unit) {
    val messages = remember { mutableStateListOf<ChatMsg>() }
    var input by remember { mutableStateOf("") }
    var expenses by remember { mutableStateOf<List<Expense>>(emptyList()) }
    var category by remember { mutableStateOf("餐饮") }
    val listState = rememberLazyListState()

    fun reload() {
        expenses = runCatching { ExpenseStore.all() }.getOrDefault(emptyList())
    }

    LaunchedEffect(Unit) {
        reload()
        if (messages.isEmpty()) {
            messages += ChatMsg(
                fromMe = false,
                text = "我是奶龙。想吃啥花了多少，说一句我就记上，比如「中午食堂吃饭花了十五块」。"
            )
        }
    }

    val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
    val todayItems = expenses.filter {
        val t = java.time.Instant.ofEpochMilli(it.atMillis).atZone(java.time.ZoneId.systemDefault())
        t.toLocalDate() == java.time.LocalDate.now()
    }
    val monthItems = expenses.filter {
        val t = java.time.Instant.ofEpochMilli(it.atMillis).atZone(java.time.ZoneId.systemDefault())
        t.toLocalDate().monthValue == java.time.LocalDate.now().monthValue &&
            t.toLocalDate().year == java.time.LocalDate.now().year
    }
    val todaySum = todayItems.sumOf { it.amount }
    val monthSum = monthItems.sumOf { it.amount }
    val byCategory = monthItems.groupBy { it.category }
        .map { (k, v) -> k to v.sumOf { it.amount } }
        .sortedByDescending { it.second }
    val maxCat = byCategory.firstOrNull()?.second?.takeIf { it > 0 } ?: 1.0

    fun pushNailoong(text: String) {
        if (messages.lastOrNull()?.text == text) return   // 同样的提示不重复刷屏
        messages += ChatMsg(fromMe = false, text = text)
    }

    fun submit(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        messages += ChatMsg(fromMe = true, text = t)
        input = ""

        val r = ExpenseParser.parse(t)
        if (r.amount == null) {
            pushNailoong("没听出多少钱。说清楚点，比如「打车三十块」或者「食堂十二块五」。")
            return
        }
        category = r.category
        runCatching { ExpenseStore.add(r.amount, r.category, r.note, "chat") }
        reload()
        val seed = expenses.size + messages.size
        messages += ChatMsg(
            fromMe = false,
            text = ExpenseQuips.reply(r.category, r.amount, now.hour, seed),
            amount = r.amount,
            category = r.category,
        )
    }

    val voice = rememberVoiceInput(
        onResult = { text -> submit(text) },
        onError = { pushNailoong(it) },
    )

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize()) {

                // 顶部统计
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 1.dp
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("记账本", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "本月 ¥%.2f · 今日 ¥%.2f · 共 ${monthItems.size} 笔".format(monthSum, todaySum),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = onClose) { Text("关闭") }
                        }

                        if (byCategory.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            byCategory.take(4).forEach { (cat, amount) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(cat, fontSize = 12.sp, modifier = Modifier.width(44.dp))
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(8.dp)
                                            .background(
                                                MaterialTheme.colorScheme.surfaceVariant,
                                                RoundedCornerShape(4.dp)
                                            )
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth((amount / maxCat).toFloat().coerceIn(0.03f, 1f))
                                                .height(8.dp)
                                                .background(Color(0xFF2E7D8F), RoundedCornerShape(4.dp))
                                        )
                                    }
                                    Text(
                                        " ¥%.0f".format(amount),
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                            }
                        }
                    }
                }

                // 聊天区
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages) { m ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (m.fromMe) Arrangement.End else Arrangement.Start
                        ) {
                            Surface(
                                shape = RoundedCornerShape(
                                    topStart = 14.dp, topEnd = 14.dp,
                                    bottomStart = if (m.fromMe) 14.dp else 4.dp,
                                    bottomEnd = if (m.fromMe) 4.dp else 14.dp
                                ),
                                color = if (m.fromMe) Color(0xFF95EC69) else MaterialTheme.colorScheme.surface
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                                    Text(m.text, fontSize = 14.sp)
                                    m.amount?.let {
                                        Text(
                                            "${m.category} · ¥%.2f".format(it),
                                            fontSize = 11.sp,
                                            color = Color(0xFF4B4B4B)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 输入区
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 6.dp
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        if (voice.listening) {
                            Text(
                                if (voice.partial.isBlank()) "正在听…" else "听到：${voice.partial}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = input,
                                onValueChange = { input = it.take(60) },
                                singleLine = true,
                                placeholder = { Text("说一句：食堂吃饭十五块", fontSize = 13.sp) },
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(6.dp))
                            TextButton(
                                modifier = Modifier.heightIn(min = 44.dp),
                                onClick = {
                                    if (voice.listening) voice.stop() else voice.start()
                                }
                            ) { Text(if (voice.listening) "停" else "语音", fontSize = 14.sp) }
                            TextButton(
                                modifier = Modifier.heightIn(min = 44.dp),
                                onClick = { submit(input) }
                            ) { Text("发送", fontSize = 14.sp) }
                        }
                    }
                }
            }
        }
    }
}
