package com.xingheyuzhuan.shiguangschedule.ui.campus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingheyuzhuan.shiguangschedule.data.campus.web.DeadlineTextParser
import com.xingheyuzhuan.shiguangschedule.data.campus.web.fetchDeadlinePage
import com.xingheyuzhuan.shiguangschedule.data.repository.CourseDeadline
import com.xingheyuzhuan.shiguangschedule.data.repository.CourseDeadlineRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.DeadlinePlatform
import com.xingheyuzhuan.shiguangschedule.data.campus.device.rememberCampusCredentialStore
import com.xingheyuzhuan.shiguangschedule.ui.campus.deadline.DeadlineWebScrapeDialog
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.normalizeSchoolUrl
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.compose.koinInject
import shiguangschedule.shared.generated.resources.*
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
@Composable
internal fun CourseDeadlinesScreen(
    onBack: () -> Unit,
    repository: CourseDeadlineRepository = koinInject()
) {
    val deadlines by repository.deadlines.collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<CourseDeadline?>(null) }
    var scraping by remember { mutableStateOf<DeadlinePlatform?>(null) }
    var scraped by remember { mutableStateOf<List<CourseDeadline>>(emptyList()) }
    var showPlatformPicker by remember { mutableStateOf(false) }
    val campusStore = rememberCampusCredentialStore()
    var customUrl by remember { mutableStateOf(campusStore.read("deadline_web")["customUrl"].orEmpty()) }
    var customUrlError by remember { mutableStateOf<String?>(null) }
    var scrapingUrl by remember { mutableStateOf<String?>(null) }
    var syncNote by remember { mutableStateOf<String?>(null) }
    val zone = remember { TimeZone.of("Asia/Shanghai") }
    val now by produceState(Clock.System.now().toLocalDateTime(zone), zone) {
        while (true) {
            value = Clock.System.now().toLocalDateTime(zone)
            delay((60 - value.second) * 1_000L)
        }
    }

    // 进页面先静默同步一次，之后每 15 分钟同步；只有内容有变化才提示
    LaunchedEffect(Unit) {
        while (true) {
            val platform = DeadlinePlatform.Chaoxing
            val year = Clock.System.now().toLocalDateTime(zone).year
            val text = runCatching { fetchDeadlinePage(platform) }.getOrNull()
            if (!text.isNullOrBlank()) {
                val parsed = DeadlineTextParser.parse(text, platform, year)
                if (parsed.isNotEmpty()) {
                    val changed = runCatching { repository.merge(parsed) }.getOrDefault(0)
                    val time = Clock.System.now().toLocalDateTime(zone)
                    val hhmm = "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"
                    syncNote = if (changed > 0) "$hhmm 已同步，新增/更新 $changed 条" else "$hhmm 已同步，无变化"
                }
            }
            delay(15 * 60 * 1000L)
        }
    }
    if (showPlatformPicker) {
        AlertDialog(
            onDismissRequest = { showPlatformPicker = false },
            title = { Text("从哪个平台读取") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "内置浏览器里登录一次即可，之后点「自动读取」会复用登录态。",
                        style = MaterialTheme.typography.bodySmall
                    )
                    listOf(
                        DeadlinePlatform.Chaoxing to "学习通 / 超星",
                        DeadlinePlatform.Zhidao to "智慧树 / 知到",
                    ).forEach { (platform, label) ->
                        TextButton(onClick = {
                            showPlatformPicker = false
                            scrapingUrl = null
                            val year = Clock.System.now().toLocalDateTime(zone).year
                            scope.launch {
                                val text = fetchDeadlinePage(platform)
                                val parsed = text?.let { DeadlineTextParser.parse(it, platform, year) }.orEmpty()
                                if (parsed.isEmpty()) {
                                    scraping = platform
                                } else {
                                    scraped = parsed
                                }
                            }
                        }) { Text(label) }
                    }
                    OutlinedTextField(
                        value = customUrl,
                        onValueChange = { customUrl = it; customUrlError = null },
                        label = { Text("其他平台网址") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        isError = customUrlError != null,
                        supportingText = { customUrlError?.let { Text(it) } }
                    )
                    TextButton(onClick = {
                        val url = normalizeSchoolUrl(customUrl)
                        if (url.isBlank()) {
                            customUrlError = "请输入有效的 http 或 https 网址"
                        } else {
                            campusStore.write("deadline_web", mapOf("customUrl" to url))
                            customUrl = url
                            scrapingUrl = url
                            showPlatformPicker = false
                            scraping = DeadlinePlatform.Other
                        }
                    }) { Text("打开自定义网址") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showPlatformPicker = false }) { Text("取消") } }
        )
    }
    scraping?.let { platform ->
        DeadlineWebScrapeDialog(
            url = scrapingUrl ?: DeadlineTextParser.entryUrl(platform),
            onDismiss = { scraping = null },
            onScraped = { text ->
                scraping = null
                val year = Clock.System.now().toLocalDateTime(zone).year
                val parsed = DeadlineTextParser.parse(text, platform, year)
                if (parsed.isEmpty()) {
                    scraped = emptyList()
                    syncNote = "没有识别到截止时间，请打开待办或作业详情页后重试。"
                } else {
                    syncNote = null
                    scraped = parsed
                }
            }
        )
    }

    if (scraped.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { scraped = emptyList() },
            title = { Text("读到 ${scraped.size} 条截止时间") },
            text = {
                LazyColumn(modifier = Modifier.height(320.dp)) {
                    items(scraped) { item ->
                        Text(
                            "${item.due.toString().replace('T', ' ')}　${item.course}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val list = scraped
                    scraped = emptyList()
                    scope.launch { list.forEach { repository.save(it) } }
                }) { Text("全部导入") }
            },
            dismissButton = {
                TextButton(onClick = { scraped = emptyList() }) { Text("取消") }
            }
        )
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.campus_deadlines)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(vectorResource(Res.drawable.arrow_back_24px), stringResource(Res.string.a11y_back))
                    }
                },
                actions = {
                    TextButton(onClick = { showPlatformPicker = true }) {
                        Text("自动读取")
                    }
                    TextButton(onClick = {
                        adding = true
                        editingId = Uuid.random().toString()
                    }) {
                        Text(stringResource(Res.string.action_add))
                    }
                }
            )
        }
    ) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(insets),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            syncNote?.let { note ->
                item {
                    Text(
                        note,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
            if (deadlines.isEmpty()) {
                item { Text(stringResource(Res.string.campus_deadlines_empty)) }
            }
            items(deadlines, key = { it.id }) { deadline ->
                Card(onClick = {
                    adding = false
                    editingId = deadline.id
                }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(deadline.course, style = MaterialTheme.typography.titleMedium)
                        val deadlineTime = deadline.due.time.toString().take(5)
                        Text("${deadline.due.date}  $deadlineTime  ·  ${deadline.platform.label()}")
                        if (deadline.due <= now) {
                            Text(
                                stringResource(Res.string.campus_deadline_elapsed),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }

    editingId?.let { id ->
        val deadline = deadlines.firstOrNull { it.id == id }
        if (!adding && deadline == null) return@let
        DeadlineEditor(
            id = id,
            deadline = deadline,
            onDismiss = { editingId = null },
            onDelete = {
                editingId = null
                pendingDelete = deadline
            },
            onSave = {
                scope.launch {
                    repository.save(it)
                    editingId = null
                }
            }
        )
    }
    pendingDelete?.let { deadline ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(Res.string.campus_deadline_delete)) },
            text = { Text(deadline.course) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        repository.delete(deadline.id)
                        pendingDelete = null
                    }
                }) { Text(stringResource(Res.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(Res.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun DeadlineEditor(
    id: String,
    deadline: CourseDeadline?,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSave: (CourseDeadline) -> Unit
) {
    var course by rememberSaveable(id) { mutableStateOf(deadline?.course.orEmpty()) }
    var date by rememberSaveable(id) { mutableStateOf(deadline?.due?.date?.toString().orEmpty()) }
    var time by rememberSaveable(id) { mutableStateOf(deadline?.due?.time?.toString()?.take(5).orEmpty()) }
    var platform by rememberSaveable(id) { mutableStateOf(deadline?.platform ?: DeadlinePlatform.Chaoxing) }
    val parsedDate = remember(date) { runCatching { LocalDate.parse(date.trim()) }.getOrNull() }
    val parsedTime = remember(time) { runCatching { LocalTime.parse(time.trim()) }.getOrNull() }
    val due = if (parsedDate != null && parsedTime != null) LocalDateTime(parsedDate, parsedTime) else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.campus_deadlines)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DeadlinePlatform.entries.forEach { option ->
                        FilterChip(
                            selected = platform == option,
                            onClick = { platform = option },
                            label = { Text(option.label()) }
                        )
                    }
                }
                OutlinedTextField(
                    course, { course = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(Res.string.exam_course_label)) }, singleLine = true
                )
                OutlinedTextField(
                    date, { date = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(Res.string.campus_deadline_date)) }, singleLine = true,
                    isError = date.length >= 10 && parsedDate == null
                )
                OutlinedTextField(
                    time, { time = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(Res.string.campus_deadline_time)) }, singleLine = true,
                    isError = time.length >= 5 && parsedTime == null
                )
                if (deadline != null) {
                    TextButton(onClick = onDelete) { Text(stringResource(Res.string.campus_deadline_delete)) }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = course.isNotBlank() && due != null,
                onClick = { due?.let { onSave(CourseDeadline(id, platform, course.trim(), it)) } }
            ) { Text(stringResource(Res.string.action_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) }
        }
    )
}

@Composable
private fun DeadlinePlatform.label(): String = stringResource(
    when (this) {
        DeadlinePlatform.Chaoxing -> Res.string.campus_chaoxing
        DeadlinePlatform.Zhidao -> Res.string.campus_zhidao
        DeadlinePlatform.Other -> Res.string.campus_deadline_other
    }
)
