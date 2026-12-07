package com.xingheyuzhuan.shiguangschedule.ui.campus.diagnostic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.xingheyuzhuan.shiguangschedule.data.campus.device.rememberCampusCredentialStore
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.CampusSchoolProfileStore
import com.xingheyuzhuan.shiguangschedule.ui.campus.services.shortcutsForSchool

internal object CampusUiTestTags {
    const val HEADER = "campus_life_header"
    const val SELF_CHECK_DIALOG = "campus_self_check_dialog"
    const val SHORTCUTS_CARD = "service_shortcuts_card"
    fun shortcut(id: String) = "service_shortcut_$id"
}

/** 通用版校园服务自检弹窗：展示当前学校配置与快捷入口完整性。 */
@Composable
internal fun UiSelfCheckDialog(onDismiss: () -> Unit) {
    val store = rememberCampusCredentialStore()
    val school = remember { CampusSchoolProfileStore.load(store) }
    val shortcuts = remember(school) { shortcutsForSchool(school) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(CampusUiTestTags.SELF_CHECK_DIALOG),
        title = {
            Column {
                Text("校园服务自检", fontWeight = FontWeight.Bold)
                Text(
                    "学校配置与常用服务入口状态",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DiagnosticCard(
                    title = "当前学校配置",
                    status = "${school.name} · ${school.engine.label}\n${school.jwxtUrl}",
                    ok = school.jwxtUrl.isNotBlank()
                )
                DiagnosticCard(
                    title = "常用服务入口完整性",
                    status = "已注册 ${shortcuts.size} 个服务入口",
                    ok = shortcuts.isNotEmpty()
                )
                HorizontalDivider()
                Text(
                    "关键语义节点：${CampusUiTestTags.HEADER} · ${CampusUiTestTags.SHORTCUTS_CARD}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

@Composable
private fun DiagnosticCard(title: String, status: String, ok: Boolean) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = if (ok) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
        else MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                text = (if (ok) "✅ " else "⚠️ ") + title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = status,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
