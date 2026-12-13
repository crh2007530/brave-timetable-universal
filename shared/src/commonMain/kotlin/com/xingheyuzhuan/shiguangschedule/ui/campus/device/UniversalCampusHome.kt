package com.xingheyuzhuan.shiguangschedule.ui.campus.device

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xingheyuzhuan.shiguangschedule.data.campus.device.rememberCampusCredentialStore
import com.xingheyuzhuan.shiguangschedule.ui.campus.guide.CampusGuideEntry
import com.xingheyuzhuan.shiguangschedule.ui.campus.period.PeriodTrackerEntryCard
import com.xingheyuzhuan.shiguangschedule.ui.campus.diagnostic.CampusUiTestTags
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.CampusSchoolProfileStore
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.FreeRoomScreen
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.SchoolProfilePickerDialog
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.StudyNowCard
import com.xingheyuzhuan.shiguangschedule.ui.campus.pickup.PickupIdentityCard
import com.xingheyuzhuan.shiguangschedule.ui.campus.services.ServiceShortcutsCard

/**
 * 通用版校园服务主面板：
 *   - 当前学校一键切换（读取 school.json 默认学校，支持搜索内置高校库与自定义学校）
 *   - 常用服务宫格（随学校联动，支持长按改网址）
 *   - 快递取件码 & 5 大平台身份码
 *   - 通用空闲教室查询入口
 */
@Composable
internal fun UniversalCampusHome() {
    val store = rememberCampusCredentialStore()
    val revision = CampusSchoolProfileStore.revision.intValue
    var school by remember(revision) { mutableStateOf(CampusSchoolProfileStore.load(store)) }
    var showSchoolPicker by remember { mutableStateOf(false) }
    var openFreeRoom by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "校园服务",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag(CampusUiTestTags.HEADER)
                )
                Text(
                    "当前学校：${school.name} · ${school.engine.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                onClick = { showSchoolPicker = true },
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            ) {
                Text(
                    "切换学校",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }

        CampusGuideEntry()

        PeriodTrackerEntryCard()

        ServiceShortcutsCard(
            school = school,
            onOpenFreeRoom = { openFreeRoom = true }
        )

        PickupIdentityCard()

        StudyNowCard(
            onOpenFreeRoom = { openFreeRoom = true }
        )
    }

    if (showSchoolPicker) {
        SchoolProfilePickerDialog(
            current = school,
            onSelect = { selected ->
                CampusSchoolProfileStore.save(store, selected)
                school = selected
                showSchoolPicker = false
            },
            onDismiss = { showSchoolPicker = false }
        )
    }

    if (openFreeRoom) {
        Dialog(
            onDismissRequest = { openFreeRoom = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(color = MaterialTheme.colorScheme.background) {
                Box(modifier = Modifier.fillMaxSize()) {
                    FreeRoomScreen()
                    TextButton(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 10.dp, end = 8.dp),
                        onClick = {
                            school = CampusSchoolProfileStore.load(store)
                            openFreeRoom = false
                        }
                    ) {
                        Text("关闭", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}
