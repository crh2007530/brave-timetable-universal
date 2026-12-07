package com.xingheyuzhuan.shiguangschedule.ui.campus.services

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ServiceShortcutConfigTest {

    @Test
    fun parsesDoubaoMarkdownReplyAndResolvesIcons() {
        val doubaoReply = """
            根据你们学校办事大厅整理了常用服务：
            ```json
            [
              { "title": "请销假", "icon": "leave", "url": "https://xg.example.edu.cn/leave" },
              { "title": "体测预约", "url": "https://ty.example.edu.cn/book" },
              { "title": "校车时刻", "icon": "", "url": "http://bus.example.edu.cn/" },
              { "title": "社团活动", "icon": "🎨", "url": "https://club.example.edu.cn/" }
            ]
            ```
            复制到 App 校园页里点「+ 定制」即可导入！
        """.trimIndent()

        val items = parseCustomServicesJson(doubaoReply)
        assertEquals(4, items.size)
        assertEquals("请销假", items[0].name)
        assertEquals("📝", items[0].emoji)
        assertEquals("https://xg.example.edu.cn/leave", items[0].url)
        assertTrue(items[0].isCustom)

        assertEquals("🏃", items[1].emoji)
        assertEquals("🚌", items[2].emoji)
        assertEquals("🎨", items[3].emoji)
    }

    @Test
    fun rejectsUnsafeSchemesAndDeduplicates() {
        val raw = """
            {
              "services": [
                { "title": "危险脚本", "url": "javascript:alert(1)" },
                { "title": "本地文件", "url": "file:///sdcard/a.html" },
                { "title": "带密码网址", "url": "https://user:pass@evil.example.com/" },
                { "title": "空链接", "url": "" },
                { "title": "宿舍报修", "url": "https://hq.example.edu.cn/repair" },
                { "title": "宿舍报修", "url": "https://hq.example.edu.cn/repair" }
              ]
            }
        """.trimIndent()

        val items = parseCustomServicesJson(raw)
        assertEquals(1, items.size)
        assertEquals("宿舍报修", items.single().name)
        assertEquals("🔧", items.single().emoji)
    }

    @Test
    fun roundTripsCustomServicesThroughSerializer() {
        val original = listOf(
            ServiceShortcut("c_leave", "请销假", "https://xg.example.edu.cn/leave", "📝", isCustom = true),
            ServiceShortcut("c_seat", "图书馆占座", "https://seat.example.edu.cn/", "💺", isCustom = true),
        )
        val json = serializeCustomServicesJson(original)
        val restored = parseCustomServicesJson(json)
        assertEquals(2, restored.size)
        assertEquals("请销假", restored[0].name)
        assertEquals("📝", restored[0].emoji)
        assertEquals("https://xg.example.edu.cn/leave", restored[0].url)
        assertEquals("图书馆占座", restored[1].name)
        assertEquals("💺", restored[1].emoji)
    }
}
