package com.xingheyuzhuan.shiguangschedule.data.campus.guide

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CampusGuideTest {
    @Test
    fun categoryAndAreaFiltersCanBeCombined() {
        val directory = GuideDirectory("测试商圈", listOf(
            GuideShop("a", "甲", "billiards", "东区"),
            GuideShop("b", "乙", "billiards", "南区"),
            GuideShop("c", "丙", "beads", "东区"),
        ))

        assertEquals(listOf("a"), directory.filteredShops(GuideCategory.BILLIARDS, "东区").map { it.id })
        assertEquals(listOf("a", "c"), directory.filteredShops(null, "东区").map { it.id })
        assertEquals(listOf("a", "b"), directory.filteredShops(GuideCategory.BILLIARDS, null).map { it.id })
        assertEquals(listOf("a", "b", "c"), directory.filteredShops(null, null).map { it.id })
    }

    @Test
    fun budgetAndWalkingFiltersRequireKnownValuesAndKeepNaturalOrdering() {
        val directory = GuideDirectory("校门口", listOf(
            GuideShop("a", "拼豆社", "beads", "东区", walkFrom = "东门", walkMinutes = 9, averageYuan = "19.90", promoted = true),
            GuideShop("b", "拼豆工房", "beads", "东区", walkFrom = "东门", walkMinutes = 4, averageYuan = "18"),
            GuideShop("c", "拼豆手作", "beads", "东区", walkFrom = "南门", walkMinutes = 2, averageYuan = "12"),
            GuideShop("d", "拼豆手工", "beads", "东区", walkFrom = "东门", walkMinutes = 3),
        ))
        val shops = directory.filteredShops(
            GuideCategory.BEADS, "东区", "拼豆 东区", "东门", 10, 20, GuideSort.NEAREST,
        )
        assertEquals(listOf("b", "a"), shops.map { it.id })
    }

    @Test
    fun pricesCompareOnlyWhenTwoPlatformQuotesAreCurrent() {
        val now = LocalDate(2026, 12, 13)
        val meituan = GuideOffer("meituan", "https://www.meituan.com/", "19.90", "2026-12-01", "2026-12-13")
        val douyin = GuideOffer("douyin", "https://v.douyin.com/example/", "20", "2026-12-10", "2026-12-15")
        val deal = GuideDeal("台球一小时", "平日同一时段", listOf(meituan, douyin))
        assertEquals(19.9, deal.lowestComparablePrice(now))
        assertNull(deal.lowestComparablePrice(LocalDate(2026, 12, 14)))
        assertNull(douyin.copy(url = "https://www.douyin.com.example.org").link())
        assertNull(douyin.copy(url = "https://someone@douyin.com").link())
    }
}
