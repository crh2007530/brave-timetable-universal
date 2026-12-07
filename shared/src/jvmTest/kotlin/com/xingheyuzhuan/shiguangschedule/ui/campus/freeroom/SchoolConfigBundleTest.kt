package com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom

import com.xingheyuzhuan.shiguangschedule.data.campus.device.CampusCredentialStore
import com.xingheyuzhuan.shiguangschedule.ui.campus.services.KEY_CUSTOM_SERVICES
import com.xingheyuzhuan.shiguangschedule.ui.campus.services.KEY_HIDDEN_IDS
import com.xingheyuzhuan.shiguangschedule.ui.campus.services.ServiceShortcut
import com.xingheyuzhuan.shiguangschedule.ui.campus.services.parseCustomServicesJson
import com.xingheyuzhuan.shiguangschedule.ui.campus.services.serviceStoreKey
import com.xingheyuzhuan.shiguangschedule.ui.campus.services.shortcutsForSchool
import com.xingheyuzhuan.shiguangschedule.ui.schoolselection.list.UniversalCourseImport
import com.xingheyuzhuan.shiguangschedule.ui.schoolselection.list.WebImportFailureStage
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SchoolConfigBundleTest {
    private class MemoryStore : CampusCredentialStore {
        private val data = mutableMapOf<String, MutableMap<String, String>>()
        override fun read(provider: String): Map<String, String> = data[provider]?.toMap().orEmpty()
        override fun write(provider: String, values: Map<String, String>) {
            data.getOrPut(provider) { mutableMapOf() }.putAll(values)
        }
        override fun clear(provider: String) { data.remove(provider) }
    }

    @Test
    fun roundTripsAndAppliesFullSchoolConfigBundle() = runBlocking {
        val original = SchoolConfigBundle(
            school = CampusSchoolProfile(
                id = "demo_univ",
                name = "示例大学",
                jwxtUrl = "https://jwxt.demo.edu.cn/jwglxt",
                freeRoomUrl = "https://jwxt.demo.edu.cn/jwglxt/cdjy/cdjy_cxKxcdlb.html",
                portalUrl = "https://ehall.demo.edu.cn/",
                libraryUrl = "https://lib.demo.edu.cn/",
                engine = AcademicEngine.ZFSOFT,
                isCustom = true,
            ),
            services = listOf(
                ServiceShortcut("c_leave", "请销假", "https://xg.demo.edu.cn/leave", "📝", isCustom = true),
                ServiceShortcut("c_sport", "体测预约", "https://ty.demo.edu.cn/", "🏃", isCustom = true),
            ),
            hiddenServiceIds = setOf("net", "cpdaily"),
            timeSlots = listOf(
                BundleTimeSlot(1, "08:00", "08:45"),
                BundleTimeSlot(2, "08:55", "09:40"),
            ),
        )

        val sharedText = "这是我们学校的课表配置，复制导入即可：\n```json\n${serializeSchoolConfigBundle(original)}\n```"
        val parsed = assertNotNull(parseSchoolConfigBundle(sharedText))
        assertEquals("示例大学", parsed.school.name)
        assertEquals("https://jwxt.demo.edu.cn/jwglxt", parsed.school.jwxtUrl)
        assertEquals(2, parsed.services.size)
        assertEquals(setOf("net", "cpdaily"), parsed.hiddenServiceIds)
        assertEquals(2, parsed.timeSlots.size)

        // 新同学装好通用版后导入配置，立刻能从课表/考试/校园打开本校教务
        val store = MemoryStore()
        var appliedSlots: List<BundleTimeSlot> = emptyList()
        applySchoolConfigBundle(store, parsed) { slots -> appliedSlots = slots }

        val loaded = CampusSchoolProfileStore.load(store)
        assertEquals("示例大学", loaded.name)
        assertEquals("https://jwxt.demo.edu.cn/jwglxt", loaded.jwxtUrl)
        assertEquals("https://ehall.demo.edu.cn/", loaded.portalUrl)
        assertEquals(loaded.jwxtUrl, shortcutsForSchool(loaded).first().url)

        val savedSvc = store.read(serviceStoreKey(loaded))
        val restoredCustom = parseCustomServicesJson(savedSvc[KEY_CUSTOM_SERVICES].orEmpty())
        assertEquals(listOf("请销假", "体测预约"), restoredCustom.map { it.name })
        assertEquals("cpdaily,net", savedSvc[KEY_HIDDEN_IDS])
        assertEquals(2, appliedSlots.size)
    }

    @Test
    fun rejectsInvalidBundleAndFiltersBadTimeSlots() {
        assertNull(parseSchoolConfigBundle("""{"schoolName":"坏配置","jwxtUrl":"javascript:alert(1)"}"""))
        assertNull(parseSchoolConfigBundle("""{"schoolName":"","jwxtUrl":"https://jw.example.edu.cn/"}"""))

        val parsed = assertNotNull(
            parseSchoolConfigBundle(
                """
                {
                  "schoolName": "测试高校",
                  "jwxtUrl": "https://jw.test.edu.cn/",
                  "hiddenServiceIds": ["jwxt", "net", "unknown_id"],
                  "timeSlots": [
                    {"number": 1, "startTime": "08:30", "endTime": "09:15"},
                    {"number": 2, "startTime": "10:00", "endTime": "09:00"},
                    {"number": 99, "startTime": "10:00", "endTime": "10:45"}
                  ]
                }
                """.trimIndent()
            )
        )
        assertEquals(setOf("net"), parsed.hiddenServiceIds)
        assertEquals(1, parsed.timeSlots.size)
        assertEquals(1, parsed.timeSlots.single().number)
    }

    @Test
    fun webImportDiagnosticDistinguishesAllFourFailureStagesWithoutLeakingPrivacy() {
        val sensitiveUrl = "https://student2025001:secret@jwxt.demo.edu.cn:8443/jwglxt/kbcx?xh=2025001&token=abc"

        val (_, netDiag) = UniversalCourseImport.diagnoseWebImport("", sensitiveUrl, pageErrorCode = -2, desktopMode = false)
        assertNotNull(netDiag)
        assertEquals(WebImportFailureStage.NETWORK_ERROR, netDiag.stage)
        val netSummary = netDiag.toSafeSummary()
        assertTrue("host=jwxt.demo.edu.cn" in netSummary)
        assertTrue("stage=NETWORK_ERROR" in netSummary)
        assertTrue("code=ERR_-2" in netSummary)
        assertFalse("2025001" in netSummary)
        assertFalse("secret" in netSummary)
        assertFalse("token" in netSummary)

        val (_, loginDiag) = UniversalCourseImport.diagnoseWebImport(
            result = "[]",
            pageUrl = "https://authserver.demo.edu.cn/authserver/login?service=https%3A%2F%2Fjwxt.demo.edu.cn",
            desktopMode = false,
        )
        assertEquals(WebImportFailureStage.LOGIN_PAGE, loginDiag?.stage)

        val (_, noTableDiag) = UniversalCourseImport.diagnoseWebImport(
            result = "[]",
            pageUrl = "https://jwxt.demo.edu.cn/jwglxt/index.html",
            desktopMode = true,
        )
        assertEquals(WebImportFailureStage.NO_TABLE_FOUND, noTableDiag?.stage)
        assertTrue("mode=desktop" in noTableDiag!!.toSafeSummary())

        val (_, formatDiag) = UniversalCourseImport.diagnoseWebImport(
            result = """[[["公告标题","发布时间"],["放假通知","2026-12-07"]]]""",
            pageUrl = "https://jwxt.demo.edu.cn/jwglxt/notice.html",
            desktopMode = false,
        )
        assertEquals(WebImportFailureStage.UNSUPPORTED_FORMAT, formatDiag?.stage)
    }
}
