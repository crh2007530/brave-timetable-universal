package com.xingheyuzhuan.shiguangschedule.data.campus.web

import com.xingheyuzhuan.shiguangschedule.data.repository.CourseDeadline
import com.xingheyuzhuan.shiguangschedule.data.repository.DeadlinePlatform
import kotlinx.datetime.LocalDateTime

/**
 * 从网页纯文本里抽取「课程 + 截止时间」。
 *
 * 学习通、智慧树的待办页面结构经常变，但**文字**相对稳定：
 *   「示例课程 作业 截止时间：2026-12-08 23:59」
 *   「大学英语 第3章测验 12月10日 18:00 截止」
 * 所以这里走「文本 + 日期正则」的路线，不依赖 DOM 选择器。
 */
internal object DeadlineTextParser {

    /** 支持 2026-12-08 / 2026/12/8 / 2026年12月8日 / 12月8日 */
    private val FULL_DATE = Regex("""(20\d{2})\s*[-/年.]\s*(\d{1,2})\s*[-/月.]\s*(\d{1,2})\s*日?""")
    private val SHORT_DATE = Regex("""(\d{1,2})\s*月\s*(\d{1,2})\s*日""")
    private val TIME = Regex("""(\d{1,2})\s*[:：]\s*(\d{2})""")

    private val NOISE = listOf("截止", "剩余", "天", "已过期", "未开始", "进行中", "提交", "查看", "收起", "展开")

    fun parse(text: String, platform: DeadlinePlatform, year: Int): List<CourseDeadline> {
        if (text.isBlank()) return emptyList()

        val results = mutableListOf<CourseDeadline>()
        val seen = mutableSetOf<String>()

        // 按行切，逐行找日期；课程名取该行日期之前的部分
        text.split('\n', '\r', '　').forEach { rawLine ->
            val line = rawLine.trim()
            if (line.length < 6) return@forEach

            val dateMatch = FULL_DATE.find(line) ?: SHORT_DATE.find(line) ?: return@forEach
            val yearValue: Int
            val month: Int
            val day: Int
            if (dateMatch.groupValues.size == 4) {
                yearValue = dateMatch.groupValues[1].toInt()
                month = dateMatch.groupValues[2].toInt()
                day = dateMatch.groupValues[3].toInt()
            } else {
                yearValue = year
                month = dateMatch.groupValues[1].toInt()
                day = dateMatch.groupValues[2].toInt()
            }
            if (month !in 1..12 || day !in 1..31) return@forEach

            val timeMatch = TIME.find(line.substring(dateMatch.range.last + 1))
            val hour = timeMatch?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 0..23 } ?: 23
            val minute = timeMatch?.groupValues?.get(2)?.toIntOrNull()?.takeIf { it in 0..59 } ?: 59

            val courseRaw = line.substring(0, dateMatch.range.first).trim()
            val course = courseRaw
                .replace(Regex("""(截止时间|截止日期|截止|作业|测验|考试|任务|章节|讨论)[:：]?"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .take(24)
                .ifBlank { "未命名课程" }

            if (NOISE.any { course.startsWith(it) }) return@forEach

            val due = runCatching {
                LocalDateTime(yearValue, month, day, hour, minute)
            }.getOrNull() ?: return@forEach

            val key = "$course@$due"
            if (!seen.add(key)) return@forEach

            results += CourseDeadline(
                // 用「平台+课程+截止时间」生成稳定 ID，重复同步不会产生重复条目
                id = "web-" + platform.name + "-" + ("$course@$due").hashCode().toUInt().toString(16),
                platform = platform,
                course = course,
                due = due,
            )
        }

        return results.sortedBy { it.due }
    }

    /** 学习通 / 智慧树 的「待办」入口。 */
    fun entryUrl(platform: DeadlinePlatform): String = when (platform) {
        // 学习通「我的作业」聚合页（登录后直达）
        DeadlinePlatform.Chaoxing -> "https://mooc1-api.chaoxing.com/mooc-ans/mooc2/work/all-task"
        // 智慧树 / 知到「作业考试」列表
        DeadlinePlatform.Zhidao -> "https://hiexam.zhihuishu.com/atHomeworkExam"
        DeadlinePlatform.Other -> "https://www.baidu.com"
    }
}
