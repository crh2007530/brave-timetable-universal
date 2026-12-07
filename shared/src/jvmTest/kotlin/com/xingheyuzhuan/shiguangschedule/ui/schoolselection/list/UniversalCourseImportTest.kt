package com.xingheyuzhuan.shiguangschedule.ui.schoolselection.list

import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.PresetSchools
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.extractOrigin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UniversalCourseImportTest {
    @Test
    fun preservesCustomSchoolUrlAndKnownPreset() {
        val url = assertNotNull(SchoolImportUrl.parse(" HTTPS://portal.example.edu.cn:9443/Academic?mode=curr#list "))
        val profile = url.asCampusProfile(PresetSchools.CTGU)
        assertEquals("portal.example.edu.cn", profile.name)
        assertEquals("https://portal.example.edu.cn:9443/Academic?mode=curr#list", profile.jwxtUrl)
        assertTrue(profile.libraryUrl.isEmpty())
        assertEquals("https://portal.example.edu.cn:9443", extractOrigin("https://portal.example.edu.cn:9443?mode=curr"))
        assertEquals(
            PresetSchools.CTGU,
            assertNotNull(SchoolImportUrl.parse(PresetSchools.CTGU.jwxtUrl)).asCampusProfile(PresetSchools.JXUTCM),
        )
        assertNull(SchoolImportUrl.parse("https://user:password@portal.example.edu.cn"))
        assertNull(SchoolImportUrl.parse("file:///storage/emulated/0/course.html"))
    }

    @Test
    fun readsMultipleWeeksAndSkipsRowsWithoutTiming() {
        val text = listOf(
            "课表明细",
            "课程名称\t星期\t节次\t周次\t教师\t教室",
            "电子技术\t星期六\t第3–4节\t第1-9周(单)、12周\t张老师\tA204",
            "实验\t周二\t第1节\t\t李老师\t实验室",
            "电子技术\t星期六\t第3–4节\t第1-9周(单)、12周\t张老师\tA204",
        ).joinToString("\r\n")
        val preview = UniversalCourseImport.fromPastedTable(text)
        val course = preview.courses.single()
        assertEquals(1, preview.skippedRows)
        assertEquals(6, course.day)
        assertEquals(3, course.startSection)
        assertEquals(4, course.endSection)
        assertEquals(listOf(1, 3, 5, 7, 9, 12), course.weeks)
        assertEquals("A204", course.position)
    }

    @Test
    fun importsOnlyCourseDetailsFromWebTables() {
        val preview = UniversalCourseImport.fromWeb(
            """[[["课程名称","成绩"],["数学","91"]],
                [["教室","上课周次","课程","上课节次","周几"],
                ["B302","2-8双","大学物理","5-6","二"],
                ["B302","2-8","课程未排","8-2","二"]]]"""
        )
        assertEquals(listOf(2, 4, 6, 8), preview.courses.single().weeks)
        assertEquals(1, preview.skippedRows)
        assertTrue(UniversalCourseImport.fromWeb("null").courses.isEmpty())
        assertTrue(UniversalCourseImport.fromWeb("""[[["用户名","密码"]]]""").courses.isEmpty())
    }

    @Test
    fun importsStandardWeeklyGridTimetableFromWeb() {
        val gridJson = """[[
            ["节次","星期一","星期二","星期三","星期四","星期五","星期六","星期日"],
            ["第1-2节","中医基础理论\n1-16周(单)\n王教授\n明德楼301","","高等数学\n(1-2节) 2-12周双\n李老师\n教B202","","","",""]
        ]]"""
        val preview = UniversalCourseImport.fromWeb(gridJson)
        assertEquals(2, preview.courses.size)
        val first = preview.courses[0]
        assertEquals("中医基础理论", first.name)
        assertEquals(1, first.day)
        assertEquals(1, first.startSection)
        assertEquals(2, first.endSection)
        assertEquals(listOf(1, 3, 5, 7, 9, 11, 13, 15), first.weeks)
        assertEquals("明德楼301", first.position)
        val second = preview.courses[1]
        assertEquals("高等数学", second.name)
        assertEquals(3, second.day)
        assertEquals(listOf(2, 4, 6, 8, 10, 12), second.weeks)
    }

    @Test
    fun importsDoubaoAiJsonWithMarkdownFencesAndProse() {
        val doubaoReply = """
            好的，已为你整理好本学期课表：
            ```json
            [
              {
                "name": "中药学",
                "day": 2,
                "startSection": 3,
                "endSection": 4,
                "weeks": [1, 2, 3, 4, 5, 6],
                "teacher": "陈老师",
                "position": "岐黄楼205"
              },
              {
                "name": "方剂学",
                "day": "周五",
                "sections": "5-6",
                "weeks": "1-8周(双)",
                "teacher": "周老师",
                "position": "岐黄楼301"
              }
            ]
            ```
            直接粘贴回课表 App 就可以导入啦！
        """.trimIndent()
        val preview = UniversalCourseImport.fromPastedTable(doubaoReply)
        assertEquals(2, preview.courses.size)
        assertEquals("中药学", preview.courses[0].name)
        assertEquals(2, preview.courses[0].day)
        assertEquals("方剂学", preview.courses[1].name)
        assertEquals(5, preview.courses[1].day)
        assertEquals(listOf(2, 4, 6, 8), preview.courses[1].weeks)
    }

    @Test
    fun importsCombinedTimeColumnAndCompactSectionCodes() {
        val tableJson = """[[
            ["课程名称","任课教师","上课时间","上课地点"],
            ["数据结构","李明","星期一 第1-2节(1-16周)\n周三 0304 2-12周(双)","实验楼302"],
            ["大学英语","Wang","Friday 上午1-2节 1-8周(单)","外语楼101"]
        ]]"""
        val preview = UniversalCourseImport.fromWeb(tableJson)
        assertEquals(3, preview.courses.size)
        val first = preview.courses[0]
        assertEquals("数据结构", first.name)
        assertEquals(1, first.day)
        assertEquals(1, first.startSection)
        assertEquals(2, first.endSection)
        assertEquals((1..16).toList(), first.weeks)
        assertEquals("实验楼302", first.position)

        val second = preview.courses[1]
        assertEquals(3, second.day)
        assertEquals(3, second.startSection)
        assertEquals(4, second.endSection)
        assertEquals(listOf(2, 4, 6, 8, 10, 12), second.weeks)

        val third = preview.courses[2]
        assertEquals("大学英语", third.name)
        assertEquals(5, third.day)
        assertEquals(1, third.startSection)
        assertEquals(2, third.endSection)
        assertEquals(listOf(1, 3, 5, 7), third.weeks)
    }

    @Test
    fun importsCompactAndCommaSectionFormatsInDetailTable() {
        val text = listOf(
            "课程名\t星期\t节次\t周次\t地点",
            "线性代数\tMon\t050607\t1-8周\t教A-101",
            "体育\t周四\t下午5、6节\t2-10双\t操场",
            "概率论\t礼拜三\t第一大节\t1-16周\t教B-202",
        ).joinToString("\n")
        val preview = UniversalCourseImport.fromPastedTable(text)
        assertEquals(3, preview.courses.size)
        assertEquals(1, preview.courses[0].day)
        assertEquals(5, preview.courses[0].startSection)
        assertEquals(7, preview.courses[0].endSection)
        assertEquals(4, preview.courses[1].day)
        assertEquals(5, preview.courses[1].startSection)
        assertEquals(6, preview.courses[1].endSection)
        assertEquals(3, preview.courses[2].day)
        assertEquals(1, preview.courses[2].startSection)
        assertEquals(2, preview.courses[2].endSection)
    }

    @Test
    fun webScriptHandlesSplitHeaderTablesAndAriaGrids() {
        val script = UniversalCourseImport.webScript
        assertTrue("cur.rows.concat(next.rows)" in script)
        assertTrue("""[role="table"],[role="grid"]""" in script)
    }
}
