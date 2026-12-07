package com.xingheyuzhuan.shiguangschedule.ui.schoolselection.list

import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.ImportCourseJsonModel
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.isAcademicLoginUrl
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

internal data class UniversalCoursePreview(
    val courses: List<ImportCourseJsonModel>,
    val skippedRows: Int,
)

internal enum class WebImportFailureStage(
    val code: String,
    val title: String,
    val guidance: String,
) {
    NETWORK_ERROR(
        code = "NETWORK_ERROR",
        title = "网址打不开",
        guidance = "请检查是否需要连接校园网或学校 VPN，核对教务网址后返回重试；也可在电脑端打开后复制表格粘贴导入。",
    ),
    LOGIN_PAGE(
        code = "LOGIN_PAGE",
        title = "还在登录页",
        guidance = "当前页面仍是登录或统一身份认证页。请先完成登录并进入「个人课表 / 课表明细」页面，再点击「抓取本页」。",
    ),
    NO_TABLE_FOUND(
        code = "NO_TABLE_FOUND",
        title = "找不到课表",
        guidance = "当前页面没有检测到课表表格。请确认已点进课表子页面，或点击右上角切换「电脑版」视图后重试。",
    ),
    UNSUPPORTED_FORMAT(
        code = "UNSUPPORTED_FORMAT",
        title = "读到内容但格式不支持",
        guidance = "已读到页面表格，但暂无法自动解析出课程。建议切到「课表明细 / 学期课表」页重试，或改用「粘贴表格 / AI JSON」导入。",
    ),
}

/** 不含个人隐私的导入诊断摘要（仅记录域名、失败步骤、错误码与浏览模式）。 */
internal data class WebImportDiagnostic(
    val stage: WebImportFailureStage,
    val host: String,
    val errorCode: String,
    val desktopMode: Boolean = false,
) {
    fun toSafeSummary(): String {
        val safeHost = host.ifBlank { "unknown" }
        val mode = if (desktopMode) "desktop" else "mobile"
        return "[Brave课表导入诊断] host=$safeHost | stage=${stage.code} | code=$errorCode | mode=$mode"
    }
}

internal object UniversalCourseImport {
    private const val maxRows = 1000
    private const val maxText = 1_000_000
    private val headerNoise = Regex("""[\s*＊:：()（）]""")
    private val rangeSeparator = Regex("[–—－~～至到]")
    private val simpleRange = Regex("""(\d{1,2})(?:-(\d{1,2}))?""")
    private val weekGroup = Regex("""(\d{1,2})(?:-(\d{1,2}))?([单双])?""")
    private val inlineWeekPattern = Regex(
        """(?:第?\s*\d{1,2}(?:\s*[–—－\-~～至到]\s*\d{1,2})?(?:\s*[（(]?\s*[单双]\s*[)）]?)?(?:\s*[,，、;；]\s*\d{1,2}(?:\s*[–—－\-~～至到]\s*\d{1,2})?(?:\s*[（(]?\s*[单双]\s*[)）]?)?)*\s*[（(]?\s*周\s*[)）]?(?:\s*[（(]?\s*[单双]\s*[)）]?)?|[\[\【]\s*\d{1,2}(?:\s*[–—－\-~～至到]\s*\d{1,2})?(?:\s*[单双])?(?:\s*[,，、]\s*\d{1,2}(?:\s*[–—－\-~～至到]\s*\d{1,2})?)*\s*[\]\】]\s*周?(?:\s*[（(]?\s*[单双]\s*[)）]?)?)"""
    )
    private val inlineSectionPattern = Regex("""[（(\[\【]?\s*第?\s*(\d{1,2})\s*[–—－\-~～至到]\s*(\d{1,2})\s*节\s*[)）\]\】]?""")
    private val bigSectionMap = mapOf(
        "第一大节" to (1..2), "一大节" to (1..2), "第1大节" to (1..2), "一二节" to (1..2),
        "第二大节" to (3..4), "二大节" to (3..4), "第2大节" to (3..4), "三四节" to (3..4),
        "第三大节" to (5..6), "三大节" to (5..6), "第3大节" to (5..6), "五六节" to (5..6),
        "第四大节" to (7..8), "四大节" to (7..8), "第4大节" to (7..8), "七八节" to (7..8),
        "第五大节" to (9..10), "五大节" to (9..10), "第5大节" to (9..10), "九十节" to (9..10),
        "第六大节" to (11..12), "六大节" to (11..12), "第6大节" to (11..12),
    )
    private val required = listOf(
        setOf("课程", "课程名", "课程名称", "科目", "科目名称", "教学班"),
        setOf("星期", "星期几", "上课星期", "上课日", "周几"),
        setOf("节次", "上课节次", "上课节数", "起止节次", "节数", "上课节"),
        setOf("周次", "上课周次", "教学周", "教学周次", "起止周", "起止周次", "周数"),
    )
    private val combinedTimeHeaders = setOf(
        "上课时间", "时间", "排课时间", "时间地点", "上课时间地点", "排课信息", "时间安排", "上课安排",
    )
    private val inlineDayPattern = Regex(
        """(?:星期|礼拜|周)\s*[一二三四五六日天1-7]|\b(?:Mon(?:day)?|Tue(?:s(?:day)?)?|Wed(?:nesday)?|Thu(?:r(?:s(?:day)?)?)?|Fri(?:day)?|Sat(?:urday)?|Sun(?:day)?)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val compactSectionCodePattern = Regex("""\b((?:0[1-9]|1[0-9]|2[0-9]){2,6})\b""")

    /** 将课表转换为可导入 JSON 的提示词。 */
    const val DOUBAO_PROMPT: String = """请把我发给你的课表（截图/文字/表格）转换成标准 JSON 数组，只输出 JSON，不要遗漏课程，格式如下：
[
  {
    "name": "高等数学",
    "day": 1,
    "startSection": 1,
    "endSection": 2,
    "weeks": [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16],
    "teacher": "张老师",
    "position": "教A-201"
  }
]
要求：
1. day 用数字 1-7 表示周一到周日；
2. startSection 和 endSection 用数字表示起止节次；
3. weeks 用数字数组列出所有上课周次（单周/双周请展开成具体数字）；
4. 同一门课在不同星期或不同节次上课，请拆成多条记录；teacher 和 position 没有就填 ""。"""

    fun fromWeb(result: String): UniversalCoursePreview {
        if (result.length > maxText) return UniversalCoursePreview(emptyList(), 0)
        val tables = runCatching {
            Json.decodeFromString<List<List<List<String>>>>(result)
        }.getOrDefault(emptyList())
        val detail = parseDetailTables(tables)
        if (detail.courses.isNotEmpty()) return detail
        val combined = parseCombinedDetailTables(tables)
        if (combined.courses.isNotEmpty()) return combined
        val grid = parseGridTables(tables)
        if (grid.courses.isNotEmpty()) return grid
        return detail
    }

    /**
     * 解析网页课表并在失败时返回结构化诊断（区分：网址打不开 / 还在登录页 / 找不到课表 / 格式不支持）。
     * 诊断摘要仅保留域名、失败步骤和错误码，绝不包含路径参数、Cookie 或个人信息。
     */
    fun diagnoseWebImport(
        result: String,
        pageUrl: String,
        pageErrorCode: Int? = null,
        desktopMode: Boolean = false,
    ): Pair<UniversalCoursePreview, WebImportDiagnostic?> {
        val host = extractSafeHost(pageUrl)
        if (pageErrorCode != null) {
            return UniversalCoursePreview(emptyList(), 0) to WebImportDiagnostic(
                stage = WebImportFailureStage.NETWORK_ERROR,
                host = host,
                errorCode = "ERR_$pageErrorCode",
                desktopMode = desktopMode,
            )
        }
        val tables = if (result.length <= maxText) {
            runCatching { Json.decodeFromString<List<List<List<String>>>>(result) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val preview = fromWeb(result)
        if (preview.courses.isNotEmpty()) {
            return preview to null
        }

        val hasLoginTableCue = tables.any { table ->
            val joined = table.take(6).flatten().joinToString(" ")
            ("密码" in joined && ("用户名" in joined || "学号" in joined || "账号" in joined)) ||
                "统一身份认证" in joined
        }
        val diagnostic = when {
            isAcademicLoginUrl(pageUrl) || hasLoginTableCue -> WebImportDiagnostic(
                stage = WebImportFailureStage.LOGIN_PAGE,
                host = host,
                errorCode = if (isAcademicLoginUrl(pageUrl)) "LOGIN_URL" else "LOGIN_FORM",
                desktopMode = desktopMode,
            )
            tables.isEmpty() -> WebImportDiagnostic(
                stage = WebImportFailureStage.NO_TABLE_FOUND,
                host = host,
                errorCode = "TABLES_0",
                desktopMode = desktopMode,
            )
            else -> WebImportDiagnostic(
                stage = WebImportFailureStage.UNSUPPORTED_FORMAT,
                host = host,
                errorCode = "TABLES_${tables.size}_SKIPPED_${preview.skippedRows}",
                desktopMode = desktopMode,
            )
        }
        return preview to diagnostic
    }

    internal fun extractSafeHost(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val schemeIdx = trimmed.indexOf("://")
        val afterScheme = if (schemeIdx >= 0) trimmed.substring(schemeIdx + 3) else trimmed
        val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val hostPort = authority.substringAfterLast('@')
        return hostPort.substringBefore(':').lowercase().take(120)
    }

    /**
     * 智能粘贴导入：自动兼容
     *   1. 豆包 / AI 输出的 JSON（含 Markdown 代码块和前后说明文字）
     *   2. Excel / WPS 复制的明细表格（含标准四列或单列「上课时间」合并格式）
     *   3. 二维周一~周日网格课表
     */
    fun fromPastedTable(text: String): UniversalCoursePreview {
        if (text.length > maxText) return UniversalCoursePreview(emptyList(), 0)
        val aiPreview = fromAiJson(text)
        if (aiPreview.courses.isNotEmpty()) return aiPreview

        val tabRows = text.lineSequence().take(maxRows + 1).map { it.split('\t') }.toList()
        val detail = parseDetailTables(listOf(tabRows))
        if (detail.courses.isNotEmpty()) return detail

        val combined = parseCombinedDetailTables(listOf(tabRows))
        if (combined.courses.isNotEmpty()) return combined

        val grid = parseGridTables(listOf(tabRows))
        if (grid.courses.isNotEmpty()) return grid

        // 兜底尝试逗号 CSV
        val csvRows = text.lineSequence().take(maxRows + 1).map { it.split(',', '，') }.toList()
        val csvDetail = parseDetailTables(listOf(csvRows))
        if (csvDetail.courses.isNotEmpty()) return csvDetail
        val csvCombined = parseCombinedDetailTables(listOf(csvRows))
        if (csvCombined.courses.isNotEmpty()) return csvCombined

        return detail
    }

    /**
     * 解析豆包 / ChatGPT / DeepSeek 等 AI 输出的课表 JSON。
     * 支持纯 JSON 数组、{"courses": [...]} 包裹，以及带 ```json 代码块和前后中文说明的整段回复。
     */
    fun fromAiJson(raw: String): UniversalCoursePreview {
        if (raw.length > maxText) return UniversalCoursePreview(emptyList(), 0)
        val candidate = extractJsonPayload(raw) ?: return UniversalCoursePreview(emptyList(), 0)
        val root = runCatching { Json.parseToJsonElement(candidate) }.getOrNull()
            ?: return UniversalCoursePreview(emptyList(), 0)

        val array: JsonArray = when (root) {
            is JsonArray -> root
            is JsonObject -> {
                val listField = listOf("courses", "courseList", "data", "items", "list")
                    .firstNotNullOfOrNull { key -> root[key] as? JsonArray }
                listField ?: return UniversalCoursePreview(emptyList(), 0)
            }
            else -> return UniversalCoursePreview(emptyList(), 0)
        }

        val courses = linkedSetOf<ImportCourseJsonModel>()
        var skipped = 0
        for (item in array.take(maxRows)) {
            val obj = item as? JsonObject ?: run { skipped++; continue }
            val name = obj.stringOf("name", "courseName", "course", "课程", "课程名", "课程名称")
            val day = obj.intOf("day", "dayOfWeek", "weekday", "xqj")
                ?.takeIf { it in 1..7 }
                ?: parseDay(obj.stringOf("day", "dayOfWeek", "weekday", "星期", "周几"))
            val sectionPair = parseJsonSections(obj)
            val weeks = parseJsonWeeks(obj)
            if (name.isBlank() || day == null || sectionPair == null || weeks.isEmpty()) {
                skipped++
                continue
            }
            courses += ImportCourseJsonModel(
                name = name.take(200),
                teacher = obj.stringOf("teacher", "teacherName", "教师", "老师").take(200),
                position = obj.stringOf("position", "room", "classroom", "location", "教室", "地点").take(200),
                day = day,
                startSection = sectionPair.first,
                endSection = sectionPair.last,
                weeks = weeks,
            )
        }
        return UniversalCoursePreview(courses.toList(), skipped)
    }

    private fun extractJsonPayload(raw: String): String? {
        val fenced = Regex("""```(?:json)?\s*([\s\S]*?)```""", RegexOption.IGNORE_CASE)
            .find(raw)?.groupValues?.get(1)?.trim()
        val source = fenced?.takeIf { it.startsWith("[") || it.startsWith("{") } ?: raw.trim()
        if (source.startsWith("[") || source.startsWith("{")) return source
        val arrStart = source.indexOf('[')
        val arrEnd = source.lastIndexOf(']')
        if (arrStart >= 0 && arrEnd > arrStart) {
            return source.substring(arrStart, arrEnd + 1)
        }
        val objStart = source.indexOf('{')
        val objEnd = source.lastIndexOf('}')
        if (objStart >= 0 && objEnd > objStart) {
            return source.substring(objStart, objEnd + 1)
        }
        return null
    }

    private fun JsonObject.stringOf(vararg keys: String): String {
        for (k in keys) {
            val p = this[k] as? JsonPrimitive ?: continue
            val v = p.content.trim()
            if (v.isNotEmpty() && v != "null") return v
        }
        return ""
    }

    private fun JsonObject.intOf(vararg keys: String): Int? {
        for (k in keys) {
            val p = this[k] as? JsonPrimitive ?: continue
            p.intOrNull?.let { return it }
            p.content.trim().toIntOrNull()?.let { return it }
        }
        return null
    }

    private fun parseJsonSections(obj: JsonObject): IntRange? {
        val start = obj.intOf("startSection", "startNode", "start", "开始节次")
        val end = obj.intOf("endSection", "endNode", "end", "结束节次")
        if (start != null) {
            val e = end ?: start
            return (start..e).takeIf { start in 1..30 && e in start..30 }
        }
        val raw = obj.stringOf("sections", "section", "节次", "上课节次")
        return if (raw.isNotBlank()) parseSections(raw) else null
    }

    private fun parseJsonWeeks(obj: JsonObject): List<Int> {
        val rawElem: JsonElement = obj["weeks"] ?: obj["weekList"] ?: obj["week"] ?: obj["周次"] ?: return emptyList()
        return when (rawElem) {
            is JsonArray -> rawElem.mapNotNull { (it as? JsonPrimitive)?.intOrNull ?: (it as? JsonPrimitive)?.content?.toIntOrNull() }
                .filter { it in 1..30 }.distinct().sorted()
            is JsonPrimitive -> parseWeeks(rawElem.content)
            else -> emptyList()
        }
    }

    private fun parseDetailTables(tables: List<List<List<String>>>): UniversalCoursePreview {
        val courses = linkedSetOf<ImportCourseJsonModel>()
        var skipped = 0
        for (rows in tables) {
            val headerIndex = rows.take(20).indexOfFirst { row ->
                val headers = row.map(::cleanHeader)
                required.all { aliases -> headers.any { it in aliases } }
            }
            if (headerIndex < 0 || rows.size > maxRows) continue
            val headers = rows[headerIndex].map(::cleanHeader)
            val (nameColumn, dayColumn, sectionColumn, weekColumn) =
                required.map { aliases -> headers.indexOfFirst { it in aliases } }
            val teacherColumn = headers.indexOfFirst {
                it in setOf("教师", "任课教师", "授课教师", "教师姓名", "主讲教师", "老师", "教师名")
            }
            val roomColumn = headers.indexOfFirst {
                it in setOf("教室", "上课教室", "上课地点", "教学地点", "地点", "场地", "场地名称", "上课场地", "课室", "教室名称")
            }
            for (row in rows.drop(headerIndex + 1)) {
                if (row.all { it.isBlank() } || row.map(::cleanHeader) == headers) continue
                val name = row.cell(nameColumn)
                val day = parseDay(row.cell(dayColumn))
                val sections = parseSections(row.cell(sectionColumn))
                val weeks = parseWeeks(row.cell(weekColumn))
                if (name.isBlank() || day == null || sections == null || weeks.isEmpty()) {
                    skipped++
                    continue
                }
                courses += ImportCourseJsonModel(
                    name = name.take(200),
                    teacher = row.cell(teacherColumn).take(200),
                    position = row.cell(roomColumn).take(200),
                    day = day,
                    startSection = sections.first,
                    endSection = sections.last,
                    weeks = weeks,
                )
            }
        }
        return UniversalCoursePreview(courses.toList(), skipped)
    }

    /**
     * 解析「合并时间列」明细表（常见于研究生教务、URP、自研系统）：
     * 例如列头只有「课程名称 | 任课教师 | 上课时间 | 上课地点」，
     * 其中「上课时间」单元格内容类似「星期一 第1-2节(1-16周)」或含多行多时段。
     */
    private fun parseCombinedDetailTables(tables: List<List<List<String>>>): UniversalCoursePreview {
        val courses = linkedSetOf<ImportCourseJsonModel>()
        var skipped = 0
        val courseAliases = required[0]
        val weekAliases = required[3]
        for (rows in tables) {
            val headerIndex = rows.take(20).indexOfFirst { row ->
                val headers = row.map(::cleanHeader)
                headers.any { it in courseAliases } && headers.any { it in combinedTimeHeaders }
            }
            if (headerIndex < 0 || rows.size > maxRows) continue
            val headers = rows[headerIndex].map(::cleanHeader)
            val nameColumn = headers.indexOfFirst { it in courseAliases }
            val timeColumn = headers.indexOfFirst { it in combinedTimeHeaders }
            val weekColumn = headers.indexOfFirst { it in weekAliases }
            val teacherColumn = headers.indexOfFirst {
                it in setOf("教师", "任课教师", "授课教师", "教师姓名", "主讲教师", "老师", "教师名")
            }
            val roomColumn = headers.indexOfFirst {
                it in setOf("教室", "上课教室", "上课地点", "教学地点", "地点", "场地", "场地名称", "上课场地", "课室", "教室名称")
            }
            for (row in rows.drop(headerIndex + 1)) {
                if (row.all { it.isBlank() } || row.map(::cleanHeader) == headers) continue
                val name = row.cell(nameColumn)
                val timeRaw = row.cell(timeColumn)
                if (name.isBlank() || timeRaw.isBlank()) {
                    skipped++
                    continue
                }
                val fallbackWeeks = if (weekColumn >= 0) parseWeeks(row.cell(weekColumn)) else emptyList()
                val teacher = row.cell(teacherColumn).take(200)
                val explicitRoom = row.cell(roomColumn).take(200)
                val segments = timeRaw
                    .split(Regex("""[\n;；]+"""))
                    .map { it.trim() }
                    .filter { it.isNotBlank() }

                var parsedAny = false
                for (seg in segments) {
                    val dayMatch = inlineDayPattern.find(seg) ?: continue
                    val day = parseDay(dayMatch.value) ?: continue
                    val weekMatch = inlineWeekPattern.find(seg)
                    val weeks = weekMatch?.let { parseWeeks(it.value) }?.takeIf { it.isNotEmpty() } ?: fallbackWeeks
                    if (weeks.isEmpty()) continue

                    val sections = extractInlineSections(seg) ?: continue
                    val room = explicitRoom.ifBlank {
                        seg.replace(dayMatch.value, " ")
                            .let { if (weekMatch != null) it.replace(weekMatch.value, " ") else it }
                            .replace(inlineSectionPattern, " ")
                            .replace(compactSectionCodePattern, " ")
                            .replace(Regex("""[()（）\[\]【】,，]"""), " ")
                            .replace(Regex("""\s+"""), " ")
                            .trim()
                            .take(200)
                    }
                    courses += ImportCourseJsonModel(
                        name = name.take(200),
                        teacher = teacher,
                        position = room,
                        day = day,
                        startSection = sections.first,
                        endSection = sections.last,
                        weeks = weeks,
                    )
                    parsedAny = true
                }
                if (!parsedAny) skipped++
            }
        }
        return UniversalCoursePreview(courses.toList(), skipped)
    }

    private fun extractInlineSections(text: String): IntRange? {
        inlineSectionPattern.find(text)?.let { m ->
            val a = m.groupValues[1].toInt()
            val b = m.groupValues[2].toInt()
            if (a in 1..30 && b in a..30) return a..b
        }
        val compact = text.replace(Regex("""\s+"""), "")
        for ((k, range) in bigSectionMap) {
            if (k in compact) return range
        }
        compactSectionCodePattern.find(text)?.let { m ->
            parseSections(m.groupValues[1])?.let { return it }
        }
        Regex("""第\s*(\d{1,2})\s*节""").find(text)?.let { m ->
            val n = m.groupValues[1].toInt()
            if (n in 1..30) return n..n
        }
        return null
    }

    /**
     * 解析标准二维网格课表（周一~周日 × 节次，适配正方/强智/树维/青果/URP 默认课表界面）。
     */
    private fun parseGridTables(tables: List<List<List<String>>>): UniversalCoursePreview {
        val courses = linkedSetOf<ImportCourseJsonModel>()
        var skipped = 0
        for (rows in tables) {
            if (rows.size < 2 || rows.size > maxRows) continue
            // 寻找包含 >= 5 个星期的表头行
            var headerRowIdx = -1
            var dayColMap = emptyMap<Int, Int>()
            for ((idx, row) in rows.take(10).withIndex()) {
                val map = mutableMapOf<Int, Int>()
                row.forEachIndexed { colIdx, cell ->
                    val d = parseGridDayHeader(cell)
                    if (d != null && d !in map.values) map[colIdx] = d
                }
                if (map.size >= 5) {
                    headerRowIdx = idx
                    dayColMap = map
                    break
                }
            }
            if (headerRowIdx < 0) continue

            val firstDayCol = dayColMap.keys.min()
            var fallbackSection = 1
            for (row in rows.drop(headerRowIdx + 1)) {
                if (row.all { it.isBlank() }) continue
                val labelText = row.take(firstDayCol).joinToString(" ").trim()
                val rowSections = parseGridRowSection(labelText) ?: (fallbackSection..fallbackSection)
                fallbackSection = (rowSections.last + 1).coerceAtMost(30)

                for ((colIdx, day) in dayColMap) {
                    val cellText = row.cell(colIdx)
                    if (cellText.isBlank()) continue
                    val parsedList = parseGridCell(cellText, day, rowSections)
                    if (parsedList.isEmpty()) {
                        if (cellText.length >= 4 && cellText != "无") skipped++
                    } else {
                        courses.addAll(parsedList)
                    }
                }
            }
        }
        return UniversalCoursePreview(courses.toList(), skipped)
    }

    private fun parseGridDayHeader(raw: String): Int? {
        val cleaned = raw.trim().replace(Regex("""[\s()（）\d\-/.]+"""), "")
        if (cleaned.isEmpty() || cleaned.length > 6) return null
        return when (cleaned.lowercase()) {
            "mon", "monday" -> 1
            "tue", "tues", "tuesday" -> 2
            "wed", "wednesday" -> 3
            "thu", "thur", "thurs", "thursday" -> 4
            "fri", "friday" -> 5
            "sat", "saturday" -> 6
            "sun", "sunday" -> 7
            else -> if (cleaned.startsWith("星期") || cleaned.startsWith("周") || cleaned.startsWith("礼拜")) {
                parseDay(cleaned)
            } else null
        }
    }

    private fun parseGridRowSection(label: String): IntRange? {
        val compact = label.replace(Regex("""\s+"""), "")
        for ((k, range) in bigSectionMap) {
            if (k in compact) return range
        }
        val m = Regex("""(\d{1,2})\s*[–—－\-~～至到]\s*(\d{1,2})""").find(compact)
        if (m != null) {
            val a = m.groupValues[1].toInt()
            val b = m.groupValues[2].toInt()
            if (a in 1..30 && b in a..30) return a..b
        }
        val single = Regex("""第?(\d{1,2})节?""").find(compact)
        if (single != null) {
            val n = single.groupValues[1].toInt()
            if (n in 1..30) return n..n
        }
        return null
    }

    private fun parseGridCell(
        cellText: String,
        day: Int,
        defaultSections: IntRange,
    ): List<ImportCourseJsonModel> {
        val blocks = cellText
            .split(Regex("""\n\s*\n|-{3,}|_{3,}"""))
            .map { it.trim() }
            .filter { it.isNotBlank() }

        val out = mutableListOf<ImportCourseJsonModel>()
        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue

            val weekMatch = inlineWeekPattern.find(block) ?: continue
            val weeks = parseWeeks(weekMatch.value)
            if (weeks.isEmpty()) continue

            val secMatch = inlineSectionPattern.find(block)
            val sections = if (secMatch != null) {
                val a = secMatch.groupValues[1].toInt()
                val b = secMatch.groupValues[2].toInt()
                if (a in 1..30 && b in a..30) a..b else defaultSections
            } else {
                defaultSections
            }

            // 第一行通常是课程名（去掉可能附带的节次/周次/前缀）
            val name = lines.first()
                .replace(inlineWeekPattern, "")
                .replace(inlineSectionPattern, "")
                .replace(Regex("""^(?:课程|科目)[名称]*[:：]\s*"""), "")
                .replace(Regex("""[★☆●◆■]+"""), "")
                .trim()
            if (name.isBlank()) continue

            var teacher = ""
            var room = ""
            for (line in lines.drop(1)) {
                val cleanLine = line
                    .replace(inlineWeekPattern, "")
                    .replace(inlineSectionPattern, "")
                    .trim()
                if (cleanLine.isBlank()) continue
                when {
                    cleanLine.startsWith("教师") || cleanLine.startsWith("老师") || cleanLine.startsWith("授课") -> {
                        teacher = cleanLine.replace(Regex("""^(?:授课|任课)?[教老]师[:：]?\s*"""), "").trim()
                    }
                    cleanLine.startsWith("地点") || cleanLine.startsWith("教室") || cleanLine.startsWith("场地") -> {
                        room = cleanLine.replace(Regex("""^(?:上课)?(?:地点|教室|场地)[:：]?\s*"""), "").trim()
                    }
                    teacher.isEmpty() && Regex("""(?:老师|教授|副教授|讲师|助教)$""").containsMatchIn(cleanLine) -> {
                        teacher = cleanLine
                    }
                    room.isEmpty() && Regex("""[A-Za-z0-9\-]{2,}|教学楼|教[A-Za-z0-9一二三四五六七八九十东中西南北]|楼|室|馆|场|区""").containsMatchIn(cleanLine) -> {
                        room = cleanLine
                    }
                    teacher.isEmpty() && cleanLine.length <= 12 -> {
                        teacher = cleanLine
                    }
                    room.isEmpty() -> {
                        room = cleanLine
                    }
                }
            }

            out += ImportCourseJsonModel(
                name = name.take(200),
                teacher = teacher.take(200),
                position = room.take(200),
                day = day,
                startSection = sections.first,
                endSection = sections.last,
                weeks = weeks,
            )
        }
        return out
    }

    private fun cleanHeader(text: String) = text.trimStart('\uFEFF').replace(headerNoise, "")

    private fun List<String>.cell(index: Int) = getOrNull(index).orEmpty().trim()

    private fun parseDay(text: String): Int? {
        val raw = text.trim()
        when (raw.lowercase()) {
            "mon", "monday" -> return 1
            "tue", "tues", "tuesday" -> return 2
            "wed", "wednesday" -> return 3
            "thu", "thur", "thurs", "thursday" -> return 4
            "fri", "friday" -> return 5
            "sat", "saturday" -> return 6
            "sun", "sunday" -> return 7
        }
        val value = raw.removePrefix("星期").removePrefix("礼拜").removePrefix("周").trim()
        val chinese = "一二三四五六日".indexOf(value.singleOrNull() ?: '\u0000')
        return when {
            chinese >= 0 -> chinese + 1
            value == "天" -> 7
            else -> value.toIntOrNull()?.takeIf { it in 1..7 }
        }
    }

    private fun parseSections(text: String): IntRange? {
        val compact = text.replace(Regex("[\\s()（）\\[\\]【】]"), "")
        for ((k, range) in bigSectionMap) {
            if (k == compact || k in compact) return range
        }
        val value = compact
            .replace(Regex("^(?:上午|下午|晚上|早|午|晚)"), "")
            .replace(Regex("[第节]"), "")
            .replace(rangeSeparator, "-")

        // 兼容「0102」「0304」「050607」这类强智/正方两位连续节次编码
        if (value.length >= 4 && value.length % 2 == 0 && value.all { it.isDigit() }) {
            val nums = value.chunked(2).mapNotNull { it.toIntOrNull() }
            if (nums.size == value.length / 2 && nums.all { it in 1..30 }) {
                val first = nums.first()
                val last = nums.last()
                if (last >= first && nums.zipWithNext().all { (a, b) -> b == a + 1 }) {
                    return first..last
                }
            }
        }

        // 兼容「1,2」「1、2、3」逗号/顿号分隔节次
        if (value.contains(',') || value.contains('，') || value.contains('、')) {
            val nums = value.split(',', '，', '、').filter { it.isNotBlank() }.map { it.toIntOrNull() ?: return null }
            if (nums.isNotEmpty() && nums.all { it in 1..30 }) {
                val min = nums.min()
                val max = nums.max()
                if (max >= min) return min..max
            }
        }

        val match = simpleRange.matchEntire(value) ?: return null
        val first = match.groupValues[1].toInt()
        val last = match.groupValues[2].toIntOrNull() ?: first
        return (first..last).takeIf { first in 1..30 && last in first..30 }
    }

    private fun parseWeeks(text: String): List<Int> {
        val value = text.replace(Regex("""[第周\s()（）\[\]【】]"""), "").replace(rangeSeparator, "-")
        val weeks = mutableSetOf<Int>()
        for (part in value.split(',', '，', '、', ';', '；').filter { it.isNotBlank() }) {
            val match = weekGroup.matchEntire(part) ?: return emptyList()
            val first = match.groupValues[1].toInt()
            val last = match.groupValues[2].toIntOrNull() ?: first
            if (first !in 1..30 || last !in first..30) return emptyList()
            val parity = when (match.groupValues[3]) {
                "单" -> 1
                "双" -> 0
                else -> null
            }
            weeks.addAll((first..last).filter { parity == null || it % 2 == parity })
        }
        return weeks.sorted()
    }

    /**
     * 通用网页表格提取脚本：
     *   1. 支持同源 iframe 与 colspan/rowspan 网格展开（正方/强智/树维/青果/URP）
     *   2. 自动合并 ElementUI / AntDesign / Layui / EasyUI / jqGrid 拆分为双 <table> 的表头与表体
     *   3. 支持现代纯 div 的 ARIA role="table" / role="grid" 课表结构
     */
    val webScript = """
        (() => {
            const tables = [];
            const expandTable = (table) => {
                const grid = [];
                const trs = Array.from(table.rows).filter(row => row.getClientRects().length);
                for (let r = 0; r < trs.length && r < 1000; r++) {
                    if (!grid[r]) grid[r] = [];
                    let c = 0;
                    const cells = Array.from(trs[r].cells).slice(0, 32);
                    for (const cell of cells) {
                        while (grid[r][c] !== undefined) c++;
                        const txt = (cell.innerText || '').trim().slice(0, 1200);
                        const rs = Math.min(Math.max(cell.rowSpan || 1, 1), 16);
                        const cs = Math.min(Math.max(cell.colSpan || 1, 1), 16);
                        for (let dr = 0; dr < rs; dr++) {
                            if (!grid[r + dr]) grid[r + dr] = [];
                            for (let dc = 0; dc < cs; dc++) {
                                grid[r + dr][c + dc] = (dr === 0 && dc === 0) ? txt : '';
                            }
                        }
                        c += cs;
                    }
                }
                return grid.map(row => row.map(v => v || ''));
            };
            const expandAriaTable = (el) => {
                const grid = [];
                const rows = Array.from(el.querySelectorAll('[role="row"]')).filter(r => r.getClientRects().length);
                for (let r = 0; r < rows.length && r < 1000; r++) {
                    const cells = Array.from(rows[r].querySelectorAll('[role="columnheader"],[role="rowheader"],[role="gridcell"],[role="cell"]')).slice(0, 32);
                    if (cells.length) {
                        grid.push(cells.map(c => (c.innerText || '').trim().slice(0, 1200)));
                    }
                }
                return grid;
            };
            const visit = (doc, depth) => {
                if (depth > 4 || tables.length >= 32) return;
                const docTables = [];
                for (const table of doc.querySelectorAll('table')) {
                    if (docTables.length >= 24) break;
                    if (!table.getClientRects().length || table.rows.length > 1000) continue;
                    const rows = expandTable(table);
                    if (rows.length) docTables.push({ el: table, rows });
                }
                // 兼容 ElementUI / AntDesign / EasyUI / jqGrid 表头与表体拆成相邻两个 <table>
                for (let i = 0; i < docTables.length && tables.length < 32; i++) {
                    const cur = docTables[i];
                    const next = docTables[i + 1];
                    if (next && cur.rows.length <= 2 && next.rows.length >= 1) {
                        const curCols = cur.rows[0]?.length || 0;
                        const nextCols = next.rows[0]?.length || 0;
                        if (curCols >= 3 && Math.abs(curCols - nextCols) <= 2) {
                            tables.push(cur.rows.concat(next.rows));
                        }
                    }
                    if (tables.length < 32) tables.push(cur.rows);
                }
                for (const aria of doc.querySelectorAll('[role="table"],[role="grid"]')) {
                    if (tables.length >= 32) break;
                    if (!aria.getClientRects().length || aria.tagName === 'TABLE') continue;
                    const rows = expandAriaTable(aria);
                    if (rows.length >= 2) tables.push(rows);
                }
                for (const frame of Array.from(doc.querySelectorAll('iframe, frame')).slice(0, 20)) {
                    try { if (frame.contentDocument) visit(frame.contentDocument, depth + 1); }
                    catch (_) {}
                }
            };
            visit(document, 0);
            const output = JSON.stringify(tables);
            return output.length <= 1000000 ? output : '[]';
        })()
    """.trimIndent()
}
