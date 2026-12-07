package com.xingheyuzhuan.shiguangschedule.ui.grades

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingheyuzhuan.shiguangschedule.data.repository.GradeRecord
import com.xingheyuzhuan.shiguangschedule.data.repository.GradeRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.gpa
import com.xingheyuzhuan.shiguangschedule.data.repository.weightedAverage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * 成绩页。
 *
 * 教务导入还没接通，这里用手动录入 + 示例数据把页面跑起来；
 * 统计（加权平均、GPA）是真算的。
 */
@Composable
fun GradesScreen(
    repository: GradeRepository = koinInject(),
    courseTableRepository: com.xingheyuzhuan.shiguangschedule.data.repository.CourseTableRepository = koinInject(),
    appSettingsRepository: com.xingheyuzhuan.shiguangschedule.data.repository.AppSettingsRepository = koinInject(),
) {
    val grades by repository.grades.collectAsStateWithLifecycle(initialValue = emptyList())
    val store = com.xingheyuzhuan.shiguangschedule.data.campus.device.rememberCampusCredentialStore()
    val school = remember {
        com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.CampusSchoolProfileStore.load(store)
    }
    var showWebSync by remember { mutableStateOf(false) }
    var syncNote by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    if (showWebSync) {
        com.xingheyuzhuan.shiguangschedule.ui.campus.deadline.DeadlineWebScrapeDialog(
            url = school.jwxtUrl.ifBlank { school.portalUrl },
            onDismiss = { showWebSync = false },
            onScraped = { text ->
                showWebSync = false
                val parsed = com.xingheyuzhuan.shiguangschedule.data.campus.web.GradeTextParser.parse(text)
                scope.launch {
                    if (parsed.isEmpty()) {
                        syncNote = "没读到成绩：页面上还没有成绩，或没登录"
                    } else {
                        val changed = repository.merge(parsed)
                        syncNote = "已同步 ${parsed.size} 门（新增/更新 $changed）"
                    }
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("成绩") },
                actions = {
                    TextButton(onClick = { showWebSync = true }) { Text("自动读取") }
                }
            )
        }
    ) { insets ->
        LazyColumn(
            modifier = Modifier.padding(insets),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("本学期概览", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            StatBlock("课程", "${grades.size} 门")
                            StatBlock("总学分", "%.1f".format(grades.sumOf { it.credit }))
                            StatBlock("加权均分", "%.1f".format(grades.weightedAverage()))
                            StatBlock("GPA", "%.2f".format(grades.gpa()))
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        scope.launch {
                            // 用课表里真实的课程名，课表为空才用中性占位
                            val names = runCatching {
                                val tableId = appSettingsRepository.getAppSettings().first().currentCourseTableId
                                courseTableRepository.getCoursesWithWeeksByTableId(tableId).first()
                                    .map { it.course.name }
                            }.getOrDefault(emptyList())
                            repository.seedSamples(names)
                        }
                    }) {
                        Text("按课表填示例成绩")
                    }
                    if (grades.isNotEmpty()) {
                        TextButton(onClick = { scope.launch { repository.clear() } }) { Text("清空") }
                    }
                }
            }

            syncNote?.let { note ->
                item {
                    Text(
                        note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (grades.isEmpty()) {
                item {
                    Text(
                        "还没有成绩记录。教务导入接通前，可以先点「填入示例成绩」看看效果。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(grades.sortedByDescending { it.score }) { record ->
                GradeRow(record)
            }
        }
    }
}

@Composable
private fun StatBlock(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
private fun GradeRow(record: GradeRecord) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    record.course,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "%.0f".format(record.score),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            HorizontalDivider()
            Text(
                "%.1f 学分".format(record.credit) + if (record.term.isNotBlank()) "　${record.term}" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
