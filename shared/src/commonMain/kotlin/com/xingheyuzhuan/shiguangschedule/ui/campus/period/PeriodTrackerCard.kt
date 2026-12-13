package com.xingheyuzhuan.shiguangschedule.ui.campus.period

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xingheyuzhuan.shiguangschedule.data.campus.device.rememberCampusCredentialStore
import com.xingheyuzhuan.shiguangschedule.data.campus.period.PeriodDayKind
import com.xingheyuzhuan.shiguangschedule.data.campus.period.PeriodPredictor
import com.xingheyuzhuan.shiguangschedule.data.campus.period.PeriodRecord
import com.xingheyuzhuan.shiguangschedule.data.campus.period.PeriodTrackerState
import com.xingheyuzhuan.shiguangschedule.data.campus.period.PeriodTrackerStore
import com.xingheyuzhuan.shiguangschedule.ui.theme.InsCard
import com.xingheyuzhuan.shiguangschedule.ui.theme.InsPillChip
import com.xingheyuzhuan.shiguangschedule.ui.theme.LocalIsDarkTheme
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

private val FLOW_OPTIONS = listOf("偏少", "适中", "偏多")
private val SYMPTOM_OPTIONS = listOf("状态很好", "轻微不适", "小腹痛", "疲惫困倦", "情绪敏感")

/**
 * 校园页「生理期记录与预测」入口卡片（仅存本机，可一键隐藏，绝不上传服务器）。
 */
@Composable
internal fun PeriodTrackerEntryCard() {
    val store = rememberCampusCredentialStore()
    var state by remember { mutableStateOf(PeriodTrackerStore.load(store)) }
    var openDialog by remember { mutableStateOf(false) }

    if (state.hiddenOnCampus) return

    val today = remember {
        Clock.System.now().toLocalDateTime(TimeZone.of("Asia/Shanghai")).date
    }
    val prediction = remember(state, today) { PeriodPredictor.predict(state, today) }
    val isDark = LocalIsDarkTheme.current
    val roseBg = if (isDark) Color(0xFF2D2326) else Color(0xFFFCF4F5)
    val roseAccent = if (isDark) Color(0xFFE5ABB4) else Color(0xFFA95A67)
    val roseBadgeBg = if (isDark) Color(0xFF473136) else Color(0xFFF3DFE3)
    val colors = MaterialTheme.colorScheme

    InsCard(
        onClick = { openDialog = true },
        containerColor = roseBg,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "暖心经期预测",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = roseAccent,
                    )
                    Text(
                        text = "· 仅存本机",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.outline,
                    )
                }
                Text(
                    text = prediction.headline,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )
                Text(
                    text = prediction.subline,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                InsPillChip(
                    text = if (state.records.isEmpty()) "开始记录" else "月历 →",
                    containerColor = roseBadgeBg,
                    contentColor = roseAccent,
                )
                if (state.records.isEmpty()) {
                    Text(
                        text = "不需要可隐藏",
                        fontSize = 10.5.sp,
                        color = colors.outline,
                        modifier = Modifier
                            .clickable {
                                val next = state.copy(hiddenOnCampus = true)
                                PeriodTrackerStore.save(store, next)
                                state = next
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }

    if (openDialog) {
        PeriodTrackerDialog(
            state = state,
            today = today,
            onStateChanged = { updated ->
                PeriodTrackerStore.save(store, updated)
                state = updated
            },
            onDismiss = { openDialog = false },
        )
    }
}

/** 供「我的」设置页直接打开（哪怕在校园页隐藏了也能随时重新开启或查看）。 */
@Composable
internal fun PeriodTrackerDialogHost(
    onDismiss: () -> Unit,
) {
    val store = rememberCampusCredentialStore()
    var state by remember { mutableStateOf(PeriodTrackerStore.load(store)) }
    val today = remember {
        Clock.System.now().toLocalDateTime(TimeZone.of("Asia/Shanghai")).date
    }
    PeriodTrackerDialog(
        state = state,
        today = today,
        onStateChanged = { updated ->
            PeriodTrackerStore.save(store, updated)
            state = updated
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun PeriodTrackerDialog(
    state: PeriodTrackerState,
    today: LocalDate,
    onStateChanged: (PeriodTrackerState) -> Unit,
    onDismiss: () -> Unit,
) {
    val prediction = remember(state, today) { PeriodPredictor.predict(state, today) }
    var displayYear by remember { mutableIntStateOf(today.year) }
    var displayMonth by remember { mutableIntStateOf(today.month.number) }
    var showManualAdd by remember { mutableStateOf(false) }

    val isDark = LocalIsDarkTheme.current
    val colors = MaterialTheme.colorScheme
    val roseSolid = if (isDark) Color(0xFFD68D9A) else Color(0xFFC87482)
    val roseSoft = if (isDark) Color(0xFF422C31) else Color(0xFFF6E3E6)
    val roseText = if (isDark) Color(0xFFF4CCD2) else Color(0xFF8C3F4D)
    val apricotSoft = if (isDark) Color(0xFF3E3324) else Color(0xFFF6EBDA)
    val apricotSolid = if (isDark) Color(0xFFD9AE76) else Color(0xFFC28A48)

    fun shiftMonth(delta: Int) {
        var y = displayYear
        var m = displayMonth + delta
        while (m > 12) { m -= 12; y += 1 }
        while (m < 1) { m += 12; y -= 1 }
        displayYear = y
        displayMonth = m
    }

    val latestRecord = remember(state.records) {
        state.records.maxByOrNull { it.startDate }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
                contentPadding = PaddingValues(top = 20.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 顶部标题栏
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "CYCLE CARE · 仅存本机 绝不上传",
                                style = MaterialTheme.typography.labelSmall,
                                letterSpacing = 1.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = roseText,
                            )
                            Text(
                                text = "暖心经期预测",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                            )
                        }
                        TextButton(onClick = onDismiss) { Text("关闭") }
                    }
                }

                // 状态主卡 + 一键记录按钮
                item {
                    InsCard(
                        containerColor = if (isDark) Color(0xFF2B2225) else Color(0xFFFCF4F5),
                    ) {
                        Text(
                            text = prediction.headline,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = roseText,
                        )
                        Text(
                            text = prediction.subline,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface,
                        )
                        Text(
                            text = prediction.tip,
                            style = MaterialTheme.typography.bodySmall,
                            lineHeight = 19.sp,
                            color = colors.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (!prediction.isInPeriodNow) {
                                Button(
                                    onClick = {
                                        val rec = PeriodRecord(startDate = today.toString())
                                        onStateChanged(state.copy(records = state.records + rec))
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = roseSolid,
                                        contentColor = Color.White,
                                    ),
                                ) {
                                    Text("今天经期来了", fontWeight = FontWeight.SemiBold)
                                }
                            } else {
                                Button(
                                    onClick = {
                                        val activeStart = prediction.activeRecordStart?.toString()
                                        val updated = state.records.map { r ->
                                            if (r.startDate == activeStart) r.copy(endDate = today.toString()) else r
                                        }
                                        onStateChanged(state.copy(records = updated))
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = roseSolid,
                                        contentColor = Color.White,
                                    ),
                                ) {
                                    Text("今天经期结束", fontWeight = FontWeight.SemiBold)
                                }
                            }
                            OutlinedButton(
                                onClick = { showManualAdd = true },
                                shape = CircleShape,
                                border = BorderStroke(0.9.dp, colors.outlineVariant),
                            ) {
                                Text("补录日期", color = colors.onSurface)
                            }
                        }
                    }
                }

                // 奶油莫兰迪月历
                item {
                    InsCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            TextButton(onClick = { shiftMonth(-1) }) { Text("‹ 上月") }
                            Text(
                                text = "${displayYear}年 ${displayMonth}月",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            TextButton(onClick = { shiftMonth(1) }) { Text("下月 ›") }
                        }

                        // 星期头
                        Row(modifier = Modifier.fillMaxWidth()) {
                            listOf("一", "二", "三", "四", "五", "六", "日").forEach { d ->
                                Text(
                                    text = d,
                                    modifier = Modifier.weight(1f),
                                    textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.outline,
                                )
                            }
                        }

                        val firstDay = LocalDate(displayYear, displayMonth, 1)
                        val leadingEmpty = firstDay.dayOfWeek.isoDayNumber - 1
                        val daysInMonth = firstDay.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY).day
                        val totalCells = ((leadingEmpty + daysInMonth + 6) / 7) * 7

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (row in 0 until (totalCells / 7)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    for (col in 0..6) {
                                        val idx = row * 7 + col
                                        val dayNum = idx - leadingEmpty + 1
                                        if (dayNum !in 1..daysInMonth) {
                                            Box(Modifier.weight(1f).aspectRatio(1f))
                                        } else {
                                            val date = LocalDate(displayYear, displayMonth, dayNum)
                                            val kind = PeriodPredictor.dayKind(state, date)
                                            val isToday = date == today
                                            val bg = when (kind) {
                                                PeriodDayKind.RECORDED -> roseSolid
                                                PeriodDayKind.PREDICTED_PERIOD -> roseSoft
                                                PeriodDayKind.OVULATION_DAY -> apricotSolid
                                                PeriodDayKind.FERTILE_WINDOW -> apricotSoft
                                                PeriodDayKind.NORMAL -> Color.Transparent
                                            }
                                            val fg = when (kind) {
                                                PeriodDayKind.RECORDED, PeriodDayKind.OVULATION_DAY -> Color.White
                                                PeriodDayKind.PREDICTED_PERIOD -> roseText
                                                else -> colors.onSurface
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .aspectRatio(1f)
                                                    .clip(CircleShape)
                                                    .background(bg)
                                                    .then(
                                                        if (isToday) Modifier.border(1.5.dp, colors.primary, CircleShape)
                                                        else Modifier
                                                    ),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = dayNum.toString(),
                                                    fontSize = 12.5.sp,
                                                    fontWeight = if (isToday || kind != PeriodDayKind.NORMAL) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = fg,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 图例
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LegendDot(roseSolid, "已记录经期")
                            LegendDot(roseSoft, "预计经期")
                            LegendDot(apricotSolid, "排卵日")
                            LegendDot(apricotSoft, "排卵期")
                        }
                    }
                }

                // 最近一次经期流量与感受打卡
                if (latestRecord != null) {
                    item {
                        InsCard {
                            Text(
                                text = "本次状态打卡（${latestRecord.startDate}）",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FLOW_OPTIONS.forEach { opt ->
                                    InsPillChip(
                                        text = "流量$opt",
                                        selected = latestRecord.flow == opt,
                                        onClick = {
                                            val updated = state.records.map { r ->
                                                if (r.startDate == latestRecord.startDate) r.copy(flow = opt) else r
                                            }
                                            onStateChanged(state.copy(records = updated))
                                        },
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SYMPTOM_OPTIONS.take(3).forEach { opt ->
                                    InsPillChip(
                                        text = opt,
                                        selected = latestRecord.symptom == opt,
                                        onClick = {
                                            val updated = state.records.map { r ->
                                                if (r.startDate == latestRecord.startDate) r.copy(symptom = opt) else r
                                            }
                                            onStateChanged(state.copy(records = updated))
                                        },
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SYMPTOM_OPTIONS.drop(3).forEach { opt ->
                                    InsPillChip(
                                        text = opt,
                                        selected = latestRecord.symptom == opt,
                                        onClick = {
                                            val updated = state.records.map { r ->
                                                if (r.startDate == latestRecord.startDate) r.copy(symptom = opt) else r
                                            }
                                            onStateChanged(state.copy(records = updated))
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // 周期参数设置 + 历史记录 + 隐藏开关
                item {
                    InsCard {
                        Text("周期设置", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        StepperRow(
                            label = "平均周期长度",
                            valueText = "${state.cycleDays} 天（当前预测 ${prediction.effectiveCycleDays} 天）",
                            onMinus = { onStateChanged(state.copy(cycleDays = (state.cycleDays - 1).coerceAtLeast(21))) },
                            onPlus = { onStateChanged(state.copy(cycleDays = (state.cycleDays + 1).coerceAtMost(45))) },
                        )
                        StepperRow(
                            label = "默认经期天数",
                            valueText = "${state.periodDays} 天",
                            onMinus = { onStateChanged(state.copy(periodDays = (state.periodDays - 1).coerceAtLeast(2))) },
                            onPlus = { onStateChanged(state.copy(periodDays = (state.periodDays + 1).coerceAtMost(10))) },
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = if (state.hiddenOnCampus) "当前已在校园页隐藏" else "在校园页显示入口卡片",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            TextButton(onClick = {
                                onStateChanged(state.copy(hiddenOnCampus = !state.hiddenOnCampus))
                            }) {
                                Text(if (state.hiddenOnCampus) "恢复显示" else "隐藏卡片")
                            }
                        }
                    }
                }

                if (state.records.isNotEmpty()) {
                    item {
                        InsCard {
                            Text("最近记录", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            state.records.reversed().take(6).forEach { rec ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    val info = buildString {
                                        append(rec.startDate)
                                        if (rec.endDate.isNotBlank()) append(" ~ ${rec.endDate}")
                                        if (rec.flow.isNotBlank()) append(" · ${rec.flow}")
                                        if (rec.symptom.isNotBlank()) append(" · ${rec.symptom}")
                                    }
                                    Text(info, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    TextButton(onClick = {
                                        onStateChanged(state.copy(records = state.records.filterNot { it.startDate == rec.startDate }))
                                    }) { Text("删除", fontSize = 12.sp, color = colors.outline) }
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "隐私与健康提示：所有记录仅保存在本机本地存储，绝不上传至任何服务器。预测结果基于历史记录估算，仅供日常规划参考，不作为医疗或避孕依据。",
                        style = MaterialTheme.typography.labelSmall,
                        lineHeight = 17.sp,
                        color = colors.outline,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }

    if (showManualAdd) {
        var draftStart by remember { mutableStateOf(today.toString()) }
        var draftEnd by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showManualAdd = false },
            containerColor = colors.surface,
            shape = RoundedCornerShape(24.dp),
            title = { Text("补录经期日期") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draftStart,
                        onValueChange = { draftStart = it.take(10); err = null },
                        label = { Text("开始日期（YYYY-MM-DD）") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = draftEnd,
                        onValueChange = { draftEnd = it.take(10); err = null },
                        label = { Text("结束日期（选填，YYYY-MM-DD）") },
                        singleLine = true,
                    )
                    err?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val s = PeriodPredictor.parseDate(draftStart)
                    val e = if (draftEnd.isBlank()) null else PeriodPredictor.parseDate(draftEnd)
                    when {
                        s == null -> err = "开始日期格式应为 YYYY-MM-DD，例如 $today"
                        draftEnd.isNotBlank() && (e == null || e < s) -> err = "结束日期格式有误或早于开始日期"
                        else -> {
                            val newRec = PeriodRecord(startDate = s.toString(), endDate = e?.toString().orEmpty())
                            val merged = state.records.filterNot { it.startDate == newRec.startDate } + newRec
                            onStateChanged(state.copy(records = merged))
                            showManualAdd = false
                        }
                    }
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showManualAdd = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(color))
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StepperRow(
    label: String,
    valueText: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(valueText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            InsPillChip(text = "－", onClick = onMinus)
            InsPillChip(text = "＋", onClick = onPlus)
        }
    }
}
