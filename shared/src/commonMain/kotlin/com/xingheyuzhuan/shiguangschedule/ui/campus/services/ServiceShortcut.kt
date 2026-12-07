package com.xingheyuzhuan.shiguangschedule.ui.campus.services

import androidx.compose.runtime.Composable
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.CampusSchoolProfile
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.PresetSchools

/** 一条常用服务入口。 */
internal data class ServiceShortcut(
    val id: String,
    val name: String,
    val url: String,
    val emoji: String,
    /** 填了就用 Intent 直接拉起这个 App；拉不起来再退回网页。 */
    val packageName: String? = null,
)

/** 按当前学校配置动态生成通用校园服务宫格（全部支持长按自定义网址）。 */
internal fun shortcutsForSchool(school: CampusSchoolProfile): List<ServiceShortcut> = listOf(
    ServiceShortcut("jwxt", "教务系统", school.jwxtUrl, "🎓"),
    ServiceShortcut("free", "空闲教室", school.resolvedFreeRoomPageUrl(), "🪑"),
    ServiceShortcut("ehall", "信息门户", school.portalUrl, "🏫"),
    ServiceShortcut("lib", "图书馆", school.libraryUrl, "📚"),
    ServiceShortcut("score", "成绩查询", school.jwxtUrl, "📊"),
    ServiceShortcut("card", "校园卡", school.portalUrl, "💳"),
    ServiceShortcut("net", "校园网", "", "📶"),
    ServiceShortcut("cpdaily", "今日校园", "", "📱", "com.wisedu.cpdaily"),
)

/** 默认预置宫格（给单元测试及未初始化状态兜底）。 */
internal val defaultShortcuts: List<ServiceShortcut> = shortcutsForSchool(PresetSchools.JXUTCM)

/** 打开一个网页服务（内置浏览器，带返回与刷新）。 */
@Composable
internal expect fun ServiceWebViewDialog(
    title: String,
    url: String,
    onDismiss: () -> Unit,
)
