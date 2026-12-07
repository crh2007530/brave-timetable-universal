package com.xingheyuzhuan.shiguangschedule.ui.campus

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.xingheyuzhuan.shiguangschedule.ui.campus.diagnostic.CampusUiTestTags
import com.xingheyuzhuan.shiguangschedule.ui.campus.diagnostic.UiSelfCheckDialog
import com.xingheyuzhuan.shiguangschedule.ui.campus.services.ServiceShortcutsCard
import com.xingheyuzhuan.shiguangschedule.ui.campus.services.defaultShortcuts
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.SchedulePetOverlay
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.SchedulePetTestTags
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class CampusUiDetectionTest {

    @Test
    fun serviceShortcutsCard_rendersAllShortcuts() = runComposeUiTest {
        setContent {
            MaterialTheme {
                ServiceShortcutsCard()
            }
        }
        onNodeWithTag(CampusUiTestTags.SHORTCUTS_CARD).assertIsDisplayed()
        defaultShortcuts.forEach { shortcut ->
            onNodeWithTag(CampusUiTestTags.shortcut(shortcut.id)).assertIsDisplayed()
        }
    }

    @Test
    fun uiSelfCheckDialog_rendersWhenOpenedDirectly() = runComposeUiTest {
        setContent {
            MaterialTheme {
                UiSelfCheckDialog(onDismiss = {})
            }
        }
        onNodeWithTag(CampusUiTestTags.SELF_CHECK_DIALOG).assertIsDisplayed()
    }

    @Test
    fun schedulePetOverlay_rendersAndCyclesOnTap() = runComposeUiTest {
        setContent {
            MaterialTheme {
                SchedulePetOverlay(
                    currentWeek = 14,
                    todayCourseCount = 3,
                    isSemesterSet = true
                )
            }
        }
        onNodeWithTag(SchedulePetTestTags.OVERLAY).assertIsDisplayed()
        onNodeWithTag(SchedulePetTestTags.AVATAR, useUnmergedTree = true).assertIsDisplayed()
        onNodeWithText("今天有 3 节课哦").assertIsDisplayed()
        onNodeWithTag(SchedulePetTestTags.AVATAR, useUnmergedTree = true).performClick()
        onNodeWithText("第 14 周加油！").assertIsDisplayed()
    }
}
