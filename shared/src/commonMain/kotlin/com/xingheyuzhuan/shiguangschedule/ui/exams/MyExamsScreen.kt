package com.xingheyuzhuan.shiguangschedule.ui.exams

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingheyuzhuan.shiguangschedule.Destination
import com.xingheyuzhuan.shiguangschedule.data.repository.ExamPlan
import com.xingheyuzhuan.shiguangschedule.data.repository.ExamRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.SchoolExam
import com.xingheyuzhuan.shiguangschedule.data.repository.SchoolExamRepository
import com.xingheyuzhuan.shiguangschedule.ui.components.LocalScaffoldPadding
import com.xingheyuzhuan.shiguangschedule.data.campus.device.rememberCampusCredentialStore
import com.xingheyuzhuan.shiguangschedule.data.repository.decodeSchoolExams
import com.xingheyuzhuan.shiguangschedule.ui.campus.deadline.DeadlineWebScrapeDialog
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.CampusSchoolProfileStore
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.SchoolProfilePickerDialog
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import shiguangschedule.shared.generated.resources.*
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@Composable
fun MyExamsScreen(
    onNavigate: (Destination) -> Unit,
    repository: ExamRepository = koinInject(),
    schoolRepository: SchoolExamRepository = koinInject()
) {
    val exams by repository.exams.collectAsStateWithLifecycle(initialValue = emptyList())
    val schoolExams by schoolRepository.exams.collectAsStateWithLifecycle(initialValue = emptyList())
    val schoolZone = remember { TimeZone.of("Asia/Shanghai") }
    val now by produceState(Clock.System.now().toLocalDateTime(schoolZone), schoolZone) {
        while (true) {
            value = Clock.System.now().toLocalDateTime(schoolZone)
            delay((60 - value.second) * 1000L)
        }
    }
    val examSchedule = remember(schoolExams) { schoolExams.map { it to it.timing() } }
    val orderedExamSchedule = remember(examSchedule, now) {
        orderSchoolExams(examSchedule, now)
    }
    val bottomPadding = LocalScaffoldPadding.current.calculateBottomPadding()
    val scope = rememberCoroutineScope()
    var showEditor by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var examToDelete by remember { mutableStateOf<ExamPlan?>(null) }
    val campusStore = rememberCampusCredentialStore()
    val schoolRevision = CampusSchoolProfileStore.revision.intValue
    var school by remember(schoolRevision) { mutableStateOf(CampusSchoolProfileStore.load(campusStore)) }
    var showSchoolPicker by remember { mutableStateOf(false) }
    var showExamWeb by remember { mutableStateOf(false) }
    var importMessage by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(Res.string.title_my_exams)) })
        }
    ) { insets ->
        LazyColumn(
            modifier = Modifier.padding(insets),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomPadding + 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("当前学校：${school.name}", modifier = Modifier.weight(1f))
                    TextButton(onClick = { showSchoolPicker = true }) { Text("切换学校") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        school = CampusSchoolProfileStore.load(campusStore)
                        showExamWeb = true
                    }) { Text("从教务导入考试") }
                    TextButton(onClick = {
                        editingId = null
                        showEditor = true
                    }) { Text("手动添加") }
                }
                importMessage?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            item {
                if (schoolExams.isEmpty() && exams.isEmpty()) {
                    Text(
                        "点下方按钮手动添加考试安排，倒计时会自动提醒。",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = { scope.launch { schoolRepository.seedSamples() } }) {
                        Text("填入示例考试")
                    }
                }
            }
            item { WinterBreakCard(schoolExams, now.date) }

            items(orderedExamSchedule) { (exam, timing) ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ExamCardHeading(exam.course, timing, now)
                        val schedule = listOf(exam.date, exam.time).filter { it.isNotBlank() }.joinToString("  ")
                        if (schedule.isNotBlank()) Text(schedule, color = MaterialTheme.colorScheme.primary)
                        if (exam.room.isNotBlank()) Text(exam.room)
                if (exam.seat.isNotBlank()) Text("座位号 ${exam.seat}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        for (detail in exam.details) {
                            Text("${detail.label}  ${detail.value}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (exams.isNotEmpty()) {
                item {
                    Text(stringResource(Res.string.exam_local_schedule), style = MaterialTheme.typography.titleMedium)
                }
            }
            items(exams, key = { it.id }) { exam ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ExamCardHeading(exam.course, ExamTiming(exam.date, exam.start, exam.end), now)
                        val endTime = exam.end?.let { " – $it" }.orEmpty()
                        Text("${exam.date}  ${exam.start}$endTime", color = MaterialTheme.colorScheme.primary)
                        if (exam.room.isNotBlank()) {
                            Text(exam.room, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = {
                                editingId = exam.id
                                showEditor = true
                            }) {
                                Text(stringResource(Res.string.action_edit_exam))
                            }
                            TextButton(onClick = { examToDelete = exam }) {
                                Text(stringResource(Res.string.action_delete_exam))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSchoolPicker) {
        SchoolProfilePickerDialog(
            current = school,
            onSelect = { selected ->
                CampusSchoolProfileStore.save(campusStore, selected)
                school = selected
                showSchoolPicker = false
            },
            onDismiss = { showSchoolPicker = false }
        )
    }
    if (showExamWeb) {
        DeadlineWebScrapeDialog(
            url = school.jwxtUrl,
            onDismiss = { showExamWeb = false },
            instruction = "登录${school.name}教务，打开考试安排后抓取本页",
            extractionScript = EXAM_PAGE_SCRIPT,
            onScraped = { result ->
                val imported = runCatching { decodeSchoolExams(result) }.getOrNull().orEmpty()
                if (imported.isEmpty()) {
                    importMessage = "未识别到考试表格，请登录教务并打开考试安排后重试。"
                } else {
                    scope.launch {
                        schoolRepository.replace(imported)
                        importMessage = "已导入 ${imported.size} 条考试安排"
                    }
                }
                showExamWeb = false
            }
        )
    }
    val editingExam = exams.firstOrNull { it.id == editingId }
    if (showEditor && (editingId == null || editingExam != null)) {
        ExamEditor(
            exam = editingExam,
            onDismiss = { showEditor = false },
            onSave = { exam ->
                scope.launch {
                    repository.save(exam)
                    showEditor = false
                }
            }
        )
    }
    examToDelete?.let { exam ->
        AlertDialog(
            onDismissRequest = { examToDelete = null },
            title = { Text(stringResource(Res.string.action_delete_exam)) },
            text = { Text(exam.course) },
            confirmButton = {
                TextButton(onClick = {
                    examToDelete = null
                    scope.launch { repository.delete(exam.id) }
                }) {
                    Text(stringResource(Res.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { examToDelete = null }) { Text(stringResource(Res.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun ExamCardHeading(course: String, timing: ExamTiming, now: LocalDateTime) {
    val status = timing.status(now)
    val text = when (status) {
        ExamStatus.Upcoming -> stringResource(Res.string.exam_countdown_days, timing.daysRemaining(now))
        ExamStatus.Today -> stringResource(Res.string.exam_countdown_today)
        ExamStatus.Started -> stringResource(Res.string.exam_countdown_started)
        ExamStatus.Pending -> stringResource(Res.string.exam_school_time_pending)
        ExamStatus.Ended -> stringResource(Res.string.exam_countdown_ended)
    }
    val active = status != ExamStatus.Pending && status != ExamStatus.Ended
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(course, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(
            text = text,
            modifier = Modifier.background(
                if (active) colors.primaryContainer else colors.surfaceContainerHighest,
                RoundedCornerShape(12.dp)
            ).padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalUuidApi::class)
@Composable
private fun ExamEditor(exam: ExamPlan?, onDismiss: () -> Unit, onSave: (ExamPlan) -> Unit) {
    val examId = rememberSaveable(exam?.id) { exam?.id ?: Uuid.random().toString() }
    var course by rememberSaveable(exam?.id) { mutableStateOf(exam?.course.orEmpty()) }
    var date by rememberSaveable(exam?.id) { mutableStateOf(exam?.date?.toString().orEmpty()) }
    var start by rememberSaveable(exam?.id) { mutableStateOf(exam?.start?.toString().orEmpty()) }
    var end by rememberSaveable(exam?.id) { mutableStateOf(exam?.end?.toString().orEmpty()) }
    var room by rememberSaveable(exam?.id) { mutableStateOf(exam?.room.orEmpty()) }
    var seat by rememberSaveable(exam?.id) { mutableStateOf(exam?.seat.orEmpty()) }
    var submitted by rememberSaveable { mutableStateOf(false) }

    val dateValue = runCatching { LocalDate.parse(date.trim()) }.getOrNull()
    val startValue = runCatching { LocalTime.parse(start.trim()) }.getOrNull()
    val endValue = runCatching { LocalTime.parse(end.trim()) }.getOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (exam == null) Res.string.action_add_exam else Res.string.action_edit_exam)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(course, { course = it }, label = { Text(stringResource(Res.string.exam_course_label)) }, singleLine = true)
                OutlinedTextField(date, { date = it }, label = { Text(stringResource(Res.string.exam_date_label)) }, singleLine = true)
                OutlinedTextField(start, { start = it }, label = { Text(stringResource(Res.string.exam_start_label)) }, singleLine = true)
                OutlinedTextField(end, { end = it }, label = { Text(stringResource(Res.string.exam_end_label)) }, singleLine = true)
                OutlinedTextField(room, { room = it }, label = { Text(stringResource(Res.string.exam_room_label)) }, singleLine = true)
                OutlinedTextField(seat, { seat = it }, label = { Text("座位号") }, singleLine = true)
                if (submitted) {
                    Text(stringResource(Res.string.exam_invalid_time), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (course.isBlank() || dateValue == null || startValue == null ||
                    (end.isNotBlank() && (endValue == null || endValue <= startValue))
                ) {
                    submitted = true
                } else {
                    onSave(ExamPlan(examId, course.trim(), dateValue, startValue, endValue, room.trim(), seat.trim()))
                }
            }) { Text(stringResource(Res.string.action_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) }
        }
    )
}

/**
 * 按最晚一场考试推算寒假开始日（默认考完次日）。
 *
 * 只是估算：真实放假时间以学校通知为准，所以文案写「预计」。
 */
@Composable
private fun WinterBreakCard(exams: List<SchoolExam>, today: LocalDate) {
    val latest = exams.mapNotNull { exam: SchoolExam ->
        runCatching { LocalDate.parse(exam.date.trim()) }.getOrNull()
    }.maxOrNull() ?: return
    val leave = latest.plus(1, kotlinx.datetime.DateTimeUnit.DAY)
    val days = today.daysUntil(leave)
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("预计放寒假", style = MaterialTheme.typography.titleSmall)
            Text(
                "${leave.year} 年 ${leave.month.number} 月 ${leave.dayOfMonth} 日",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                "按最晚一场考试（${latest.month.number} 月 ${latest.dayOfMonth} 日）推算" +
                    if (days > 0) " · 还有 $days 天" else " · 已过",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}
