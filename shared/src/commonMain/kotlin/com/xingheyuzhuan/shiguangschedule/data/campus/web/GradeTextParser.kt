package com.xingheyuzhuan.shiguangschedule.data.campus.web

import com.xingheyuzhuan.shiguangschedule.data.repository.GradeRecord

/**
 * 从教务/成绩页面复制出来的文字里抽取成绩记录。
 *
 * 逐行匹配「课程名 + 学分 + 成绩」，支持：
 *   示例课程甲   4.0   92
 *   大学英语     3    87.5
 *   体育         1    优
 * 没有学分或成绩的行会被跳过，避免把表头、备注抓进来。
 */
internal object GradeTextParser {

    private val SCORE_NUM = Regex("""(?:^|\s)(\d{2,3}(?:\.\d)?)(?=\s|$)""")
    private val CREDIT = Regex("""(?:^|\s)(\d{1,2}(?:\.\d)?)(?=\s|$)""")
    private val GRADE_WORD = Regex("""(优秀|良好|中等|及格|不及格|优|良|中|合格|不合格)""")

    /** 文字成绩折算成分数，用于算加权。 */
    private fun wordToScore(word: String): Double? = when (word) {
        "优秀", "优" -> 95.0
        "良好", "良" -> 85.0
        "中等", "中" -> 75.0
        "及格", "合格" -> 65.0
        "不及格", "不合格" -> 50.0
        else -> null
    }

    fun parse(text: String, term: String = ""): List<GradeRecord> {
        if (text.isBlank()) return emptyList()
        val results = mutableListOf<GradeRecord>()
        val seen = mutableSetOf<String>()

        text.split('\n', '\r').forEach { rawLine ->
            val line = rawLine.trim().replace(Regex("\\s{2,}"), " ")
            if (line.length < 6) return@forEach
            // 跳过明显是表头/说明的行
            if (line.any { it in "表页查询学期成绩单导出序号" } && !line.any { it.isDigit() }) return@forEach

            val wordMatch = GRADE_WORD.find(line)
            val numbers = SCORE_NUM.findAll(line).map { it.groupValues[1].toDoubleOrNull() }
                .filterNotNull().toList()

            val credit: Double
            val score: Double
            if (wordMatch != null) {
                // 等级制：课程名 学分 优
                val c = numbers.firstOrNull { it in 0.5..12.0 } ?: return@forEach
                val s = wordToScore(wordMatch.groupValues[1]) ?: return@forEach
                credit = c
                score = s
            } else {
                if (numbers.size < 2) return@forEach
                // 取最后一个 0..100 的当成绩，前面满足 0.5..12 的当学分
                score = numbers.lastOrNull { it in 0.0..100.0 } ?: return@forEach
                credit = numbers.dropLast(1).lastOrNull { it in 0.5..12.0 } ?: return@forEach
            }
            if (score <= 0.0) return@forEach

            // 课程名：去掉数字与常见表头字段后的首段文字
            val course = line
                .replace(Regex("""\d+(?:\.\d)?"""), " ")
                .replace(Regex("""(学分|成绩|绩点|必修|选修|考试|考查|限选|任选)"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .take(30)
            if (course.length < 2) return@forEach
            if (!seen.add("$course@$score")) return@forEach

            results += GradeRecord(
                id = "web-" + ("$course@$credit@$score").hashCode().toUInt().toString(16),
                course = course,
                credit = credit,
                score = score,
                term = term,
            )
        }
        return results
    }
}
