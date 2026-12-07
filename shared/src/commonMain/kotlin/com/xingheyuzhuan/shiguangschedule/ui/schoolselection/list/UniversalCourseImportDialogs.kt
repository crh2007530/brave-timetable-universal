package com.xingheyuzhuan.shiguangschedule.ui.schoolselection.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTableConfig
import com.xingheyuzhuan.shiguangschedule.data.repository.AppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.CourseConversionRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.CourseTableRepository
import com.xingheyuzhuan.shiguangschedule.ui.components.ToastManager
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

@Suppress("DEPRECATION")
@Composable
internal fun PasteCourseTableDialog(
    onDismiss: () -> Unit,
    onPreview: (UniversalCoursePreview) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var text by remember { mutableStateOf("") }
    var invalid by rememberSaveable { mutableStateOf(false) }
    var copiedPrompt by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("豆包 AI / 表格万能导入") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "任意学校 100% 通用：把课表截图 + 下方提示词发给豆包（或其他 AI），再把回复粘贴到框里即可；也支持直接粘贴 Excel / WPS 课表。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(UniversalCourseImport.DOUBAO_PROMPT))
                            copiedPrompt = true
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (copiedPrompt) "✅ 已复制豆包提示词" else "📋 复制豆包识图提示词")
                    }
                    TextButton(
                        onClick = {
                            val clip = clipboard.getText()?.text.orEmpty()
                            if (clip.isNotBlank()) {
                                text = clip
                                invalid = false
                            }
                        }
                    ) { Text("一键粘贴") }
                }
                if (copiedPrompt) {
                    Text(
                        "去豆包上传你的课表截图并发送刚复制的话，等豆包输出 JSON 后整段复制回来点「一键粘贴」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        invalid = false
                    },
                    label = { Text("粘贴豆包回复的 JSON 或表格内容") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                    isError = invalid,
                    supportingText = if (invalid) {
                        { Text("没读到有效课程。如用豆包导入请确保回复包含 JSON；如粘贴表格请连同表头复制。") }
                    } else null,
                )
            }
        },
        confirmButton = {
            Button(enabled = text.isNotBlank(), onClick = {
                val preview = UniversalCourseImport.fromPastedTable(text)
                invalid = preview.courses.isEmpty()
                if (!invalid) onPreview(preview)
            }) { Text("预览课程") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
internal fun UniversalCoursePreviewDialog(
    preview: UniversalCoursePreview,
    initialName: String,
    onDismiss: () -> Unit,
    onImported: () -> Unit,
) {
    val tableRepository: CourseTableRepository = koinInject()
    val conversionRepository: CourseConversionRepository = koinInject()
    val settingsRepository: AppSettingsRepository = koinInject()
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(initialName) }
    var saving by remember { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("预览 ${preview.courses.size} 条课程安排") },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        enabled = !saving,
                        singleLine = true,
                        label = { Text("新课表名称") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (preview.skippedRows > 0) {
                    item { Text("${preview.skippedRows} 行缺少可辨认的课程或时间，已跳过。") }
                }
                if (failed) {
                    item { Text("保存失败，请重试。", color = MaterialTheme.colorScheme.error) }
                }
                items(preview.courses) { course ->
                    Column {
                        Text(course.name, style = MaterialTheme.typography.bodyLarge)
                        val day = "一二三四五六日"[course.day - 1]
                        val sections = if (course.startSection == course.endSection) {
                            "${course.startSection}"
                        } else {
                            "${course.startSection}–${course.endSection}"
                        }
                        val details = listOf(
                            "周$day 第$sections 节",
                            "第 ${course.weeks.joinToString("、")} 周",
                            course.teacher,
                            course.position,
                        ).filter { it.isNotBlank() }
                        Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(enabled = !saving && name.isNotBlank(), onClick = {
                saving = true
                failed = false
                val tableName = name.trim().take(80)
                scope.launch {
                    val imported = withContext(NonCancellable) {
                        runCatching {
                            val table = tableRepository.createNewCourseTable(tableName)
                            try {
                                conversionRepository.importCourses(table.id, preview.courses)
                                settingsRepository.insertOrUpdateCourseConfig(
                                    CourseTableConfig(
                                        courseTableId = table.id,
                                        showWeekends = preview.courses.any { it.day > 5 },
                                        semesterTotalWeeks = maxOf(
                                            20,
                                            preview.courses.maxOf { it.weeks.last() },
                                        ),
                                    )
                                )
                                val settings = settingsRepository.getAppSettingsOnce()
                                settingsRepository.insertOrUpdateAppSettings(
                                    settings.copy(currentCourseTableId = table.id)
                                )
                            } catch (error: Exception) {
                                runCatching { tableRepository.deleteCourseTable(table) }
                                throw error
                            }
                        }.isSuccess
                    }
                    saving = false
                    if (imported) {
                        ToastManager.show("课程已导入。可在课表设置中校准开学日期和作息。")
                        onImported()
                    } else {
                        failed = true
                    }
                }
            }) { Text(if (saving) "正在导入…" else "导入到新课表") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("取消") } },
    )
}
