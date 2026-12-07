package com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom

import com.xingheyuzhuan.shiguangschedule.data.campus.device.CampusCredentialStore
import com.xingheyuzhuan.shiguangschedule.ui.campus.services.shortcutsForSchool
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SchoolSelectionRegressionTest {
    private class MemoryStore : CampusCredentialStore {
        private val data = mutableMapOf<String, MutableMap<String, String>>()
        override fun read(provider: String): Map<String, String> = data[provider]?.toMap().orEmpty()
        override fun write(provider: String, values: Map<String, String>) {
            data.getOrPut(provider) { mutableMapOf() }.putAll(values)
        }
        override fun clear(provider: String) { data.remove(provider) }
    }

    @Test
    fun changingSchoolUpdatesAcademicServiceLinks() {
        val store = MemoryStore()
        CampusSchoolProfileStore.save(store, PresetSchools.CTGU)
        assertEquals(PresetSchools.CTGU.jwxtUrl, shortcutsForSchool(CampusSchoolProfileStore.load(store)).first().url)
        CampusSchoolProfileStore.save(store, PresetSchools.JXUTCM)
        val current = CampusSchoolProfileStore.load(store)
        assertEquals(PresetSchools.JXUTCM.jwxtUrl, shortcutsForSchool(current).first().url)
        assertTrue(shortcutsForSchool(current).none { "ctgu.edu.cn" in it.url })
    }

    @Test
    fun customSchoolSurvivesReloadAndUsesItsOwnAcademicUrl() {
        val store = MemoryStore()
        val custom = CampusSchoolProfile(
            id = "custom", name = "测试学校", jwxtUrl = "https://school.example/jwglxt", isCustom = true
        )
        CampusSchoolProfileStore.save(store, custom)
        val current = CampusSchoolProfileStore.load(store)
        assertEquals(custom.jwxtUrl, current.jwxtUrl)
        assertEquals(custom.jwxtUrl, shortcutsForSchool(current).first().url)
    }

    @Test
    fun oldJiangxiPresetUsesCurrentEntryAfterUpgrade() {
        val store = MemoryStore()
        store.write("universal_school", mapOf(
            "id" to "jxutcm",
            "freeRoomUrl" to "https://jwxt.jxutcm.edu.cn/jwglxt/cdjy/cdjy_cxKxcdlb.html",
            "isCustom" to "false",
        ))
        val current = CampusSchoolProfileStore.load(store)
        assertEquals("https://jiaowu.jxutcm.edu.cn/", current.jwxtUrl)
        assertEquals(current.jwxtUrl, current.resolvedFreeRoomPageUrl())
    }

    @Test
    fun ctguPresetUsesItsOwnAcademicAndPortalAddresses() {
        val store = MemoryStore()
        CampusSchoolProfileStore.save(store, PresetSchools.CTGU)
        val current = CampusSchoolProfileStore.load(store)
        assertEquals("三峡大学", current.name)
        assertEquals("http://jwxt.ctgu.edu.cn/", current.jwxtUrl)
        val shortcuts = shortcutsForSchool(current).associateBy { it.id }
        assertEquals(current.jwxtUrl, shortcuts.getValue("jwxt").url)
        assertEquals("https://portal.ctgu.edu.cn/", shortcuts.getValue("ehall").url)
    }
}
