package com.xingheyuzhuan.shiguangschedule.data.campus.web

import kotlinx.datetime.LocalDate

/**
 * 从校历截图 OCR 出来的文字里找「开学日期」。
 *
 * 校历通常写「第一学期 8月31日 开始上课」，OCR 后是一堆碎行，
 * 所以这里放宽匹配：先找含 开学/上课/第一周/报到 的行，再取该行里的月日。
 */
internal object CalendarTextParser {

    private val FULL = Regex("""(20\d{2})\s*[-/年.]\s*(\d{1,2})\s*[-/月.]\s*(\d{1,2})""")
    private val SHORT = Regex("""(\d{1,2})\s*月\s*(\d{1,2})\s*日""")
    private val KEYWORDS = listOf("开学", "上课", "第一周", "第1周", "报到", "返校", "开课")

    /** 返回识别到的开学日期（取最早的一个），失败返回 null。 */
    fun parse(text: String, defaultYear: Int): LocalDate? {
        if (text.isBlank()) return null
        val candidates = mutableListOf<LocalDate>()

        text.split('\n', '\r').forEach { raw ->
            val line = raw.trim()
            if (line.length < 3) return@forEach
            if (KEYWORDS.none { line.contains(it) }) return@forEach

            FULL.find(line)?.let { m ->
                runCatching {
                    LocalDate(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
                }.getOrNull()?.let { candidates += it }
                return@forEach
            }
            SHORT.find(line)?.let { m ->
                runCatching {
                    LocalDate(defaultYear, m.groupValues[1].toInt(), m.groupValues[2].toInt())
                }.getOrNull()?.let { candidates += it }
            }
        }

        return candidates.minOrNull()
    }
}
