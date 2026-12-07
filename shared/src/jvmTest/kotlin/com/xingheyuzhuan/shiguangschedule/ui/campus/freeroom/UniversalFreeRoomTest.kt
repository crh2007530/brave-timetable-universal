package com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom

import com.xingheyuzhuan.shiguangschedule.ui.schoolselection.list.SchoolImportUrl
import com.xingheyuzhuan.shiguangschedule.ui.schoolselection.list.findSchoolImports
import school_index.Adapter
import school_index.AdapterCategory
import school_index.School
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class UniversalFreeRoomTest {

    @Test
    fun detectAcademicEngine_recognizesMajorChineseAcademicSystems() {
        assertEquals(
            AcademicEngine.ZFSOFT,
            detectAcademicEngine("https://jwxt.jxutcm.edu.cn/jwglxt/xtgl/index_initMenu.html")
        )
        assertEquals(
            AcademicEngine.EAMS,
            detectAcademicEngine("https://academic.example.edu/eams/homeExt.action")
        )
        assertEquals(
            AcademicEngine.QZ,
            detectAcademicEngine("https://jw.example.edu.cn/jsxsd/framework/xsMain.jsp")
        )
        assertEquals(
            AcademicEngine.WEB_ONLY,
            detectAcademicEngine("https://custom.univ.edu.cn/portal")
        )
    }

    @Test
    fun isAcademicLoginUrl_distinguishesLoginAndSessionPages() {
        assertTrue(isAcademicLoginUrl("https://jwxt.jxutcm.edu.cn/jwglxt/xtgl/login_slogin.html"))
        assertTrue(isAcademicLoginUrl("https://authserver.example.edu.cn/authserver/login"))
        assertFalse(isAcademicLoginUrl("https://jwxt.jxutcm.edu.cn/jwglxt/xtgl/index_initMenu.html"))
        assertFalse(isAcademicLoginUrl("https://jwxt.jxutcm.edu.cn/jwglxt/cdjy/cdjy_cxKxcdlb.html"))
    }

    @Test
    fun sectionPresetBitmasks_matchZfsoftSpec() {
        val byId = UniversalFreeRoomApi.SECTION_PRESETS.associateBy { it.id }
        assertEquals(3, byId["1-2"]?.zfBitmask)
        assertEquals(12, byId["3-4"]?.zfBitmask)
        assertEquals(48, byId["5-6"]?.zfBitmask)
        assertEquals(192, byId["7-8"]?.zfBitmask)
        assertEquals(768, byId["9-10"]?.zfBitmask)
        assertEquals(1023, byId["all"]?.zfBitmask)
    }

    @Test
    fun jxutcmPreset_andUrlFallbackMatchUniversalZfAdapter() {
        val jx = PresetSchools.JXUTCM
        assertEquals(AcademicEngine.AUTO, jx.engine)
        assertEquals(
            "https://jiaowu.jxutcm.edu.cn/",
            jx.resolvedFreeRoomPageUrl()
        )

        val zfGeneral = School(
            id = "zf_general",
            name = "正方教务通用",
            initial = "Z",
            resource_folder = "zhengfang_jiaowu",
            adapters = listOf(
                Adapter(
                    adapter_id = "zhengfang_01",
                    adapter_name = "新正方教务通用",
                    category = AdapterCategory.GENERAL_TOOL,
                    asset_js_path = "zhengfang_01.js",
                )
            )
        )
        val parsed = SchoolImportUrl.parse("https://jwxt.jxutcm.edu.cn/jwglxt")
        assertNotNull(parsed)
        val matches = findSchoolImports(parsed, listOf(zfGeneral))
        assertEquals(1, matches.size)
        assertEquals("zhengfang_jiaowu/zhengfang_01.js", matches.first().destination.assetJsPath)
        assertEquals("https://jwxt.jxutcm.edu.cn/jwglxt", matches.first().destination.initialUrl)
    }

    @Test
    fun zfQueryScript_embedsWeekAndSectionBitmasks() {
        val script = UniversalFreeRoomApi.zfQueryScript(
            xnm = "2026",
            xqm = "3",
            gnmkdm = "N2155",
            week = 5,
            dayOfWeek = 2,
            jcdMask = 12,
            buildingId = "01",
        )
        assertTrue("'zcd', '16'" in script) // 1 << (5 - 1) = 16
        assertTrue("'xqj', '2'" in script)
        assertTrue("'jcd', '12'" in script)
        assertTrue("'lh', '01'" in script)
        assertTrue("location.pathname.match" in script)
    }

    @Test
    fun freeRoomScriptsSupportWebVpnContextPathsAndAriaTables() {
        assertTrue("location.pathname.match" in UniversalFreeRoomApi.eamsDiscoverScript())
        assertTrue("location.pathname.match" in UniversalFreeRoomApi.eamsQueryScript("2026-12-07"))
        assertTrue("location.pathname.match" in UniversalFreeRoomApi.qzDiscoverScript())
        assertTrue("location.pathname.match" in UniversalFreeRoomApi.qzQueryScript(1, 1, 1, 2))
        val extract = UniversalFreeRoomApi.webExtractTableScript()
        assertTrue("""[role="table"],[role="grid"]""" in extract)
        assertTrue("cur.concat(next)" in extract)
    }
}
