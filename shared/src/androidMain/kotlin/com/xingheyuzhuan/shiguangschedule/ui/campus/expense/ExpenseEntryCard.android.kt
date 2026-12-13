package com.xingheyuzhuan.shiguangschedule.ui.campus.expense

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.data.campus.expense.Expense
import com.xingheyuzhuan.shiguangschedule.data.campus.expense.ExpenseStore

/** 校园页上的「记账本」入口：显示本月合计，点开进聊天记账。 */
@Composable
internal actual fun ExpenseEntryCard(onOpen: () -> Unit) {
    var items by remember { mutableStateOf<List<Expense>>(emptyList()) }

    LaunchedEffect(Unit) {
        items = runCatching { ExpenseStore.all() }.getOrDefault(emptyList())
    }

    val monthSum = items.filter {
        val t = java.time.Instant.ofEpochMilli(it.atMillis).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        val n = java.time.LocalDate.now()
        t.year == n.year && t.monthValue == n.monthValue
    }.sumOf { it.amount }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("记账本", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (items.isEmpty()) "说一句就记上，奶龙帮你算这个月花了多少"
                        else "本月 ¥%.2f · 共 %d 笔".format(monthSum, items.size),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    modifier = Modifier.heightIn(min = 44.dp),
                    onClick = onOpen
                ) { Text("记一笔", fontSize = 15.sp) }
            }

            if (items.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items.take(3).forEach { e ->
                        Column {
                            Text(e.category, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("¥%.2f".format(e.amount), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
