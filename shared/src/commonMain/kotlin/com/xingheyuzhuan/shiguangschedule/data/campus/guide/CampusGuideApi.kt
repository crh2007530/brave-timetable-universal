package com.xingheyuzhuan.shiguangschedule.data.campus.guide

import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.contentType
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal enum class GuideCategory(val id: String, val label: String) {
    CANTEEN("canteen", "校内食堂"),
    FOOD("food", "餐饮"),
    DRINKS("drinks", "奶茶咖啡"),
    NAILS("nails", "美甲"),
    HAIR("hair", "理发店"),
    INTERNET_CAFE("internet_cafe", "网吧"),
    CHESS_CARDS("chess_cards", "棋牌"),
    BILLIARDS("billiards", "台球"),
    BEADS("beads", "拼豆"),
    BOARD_GAMES("board_games", "桌游"),
    ARCADE("arcade", "电玩"),
    KTV("ktv", "KTV"),
    SPORTS("sports", "运动"),
    OTHER("other", "其他"),
}

internal enum class GuideSort(val label: String) {
    DEFAULT("默认排序"),
    NEAREST("步行时间"),
    LOWEST_PRICE("人均从低到高"),
    MOST_REVIEWED("评价最多"),
}

@Serializable
internal data class GuideReview(
    val text: String,
    val paidYuan: String = "",
    val id: String = "",
    val nickname: String = "",
    val postedOn: String = "",
    val status: String = "",
)

@Serializable
internal data class GuideOffer(
    val platform: String,
    val url: String,
    val priceYuan: String = "",
    val checkedOn: String = "",
    val validUntil: String = "",
) {
    val platformName: String
        get() = when (platform) {
            "meituan" -> "美团 / 大众点评"
            "douyin" -> "抖音"
            else -> ""
        }

    fun link(): String? {
        val hosts = when (platform) {
            "meituan" -> listOf("meituan.com", "meituan.net", "dianping.com")
            "douyin" -> listOf("douyin.com")
            else -> return null
        }
        if (url.any { it.isWhitespace() || it == '\\' || it.isISOControl() }) return null
        val parsed = runCatching { Url(url) }.getOrNull() ?: return null
        val host = parsed.host.lowercase()
        return url.takeIf {
            parsed.protocol == URLProtocol.HTTPS && parsed.port == 443 &&
                parsed.user == null && parsed.password == null &&
                hosts.any { host == it || host.endsWith(".$it") }
        }
    }

    fun validPrice(today: LocalDate): Double? {
        if (!GUIDE_PRICE.matches(priceYuan)) return null
        val first = runCatching { LocalDate.parse(checkedOn) }.getOrNull() ?: return null
        val last = runCatching { LocalDate.parse(validUntil) }.getOrNull() ?: return null
        return priceYuan.toDoubleOrNull()?.takeIf { today in first..last }
    }
}

@Serializable
internal data class GuideDeal(val title: String, val terms: String, val offers: List<GuideOffer>) {
    fun lowestComparablePrice(today: LocalDate): Double? {
        val quotes = offers.filter { it.link() != null }.mapNotNull { it.validPrice(today) }
        return quotes.minOrNull()?.takeIf { quotes.size >= 2 && quotes.distinct().size >= 2 }
    }
}

@Serializable
internal data class GuideShop(
    val id: String,
    val name: String,
    val category: String,
    val area: String,
    val address: String = "",
    val walkFrom: String = "",
    val walkMinutes: Int? = null,
    val averageYuan: String = "",
    val hours: String = "",
    val promoted: Boolean = false,
    val adSlot: String = "none",
    val promotedUntil: String = "",
    val perk: String = "",
    val coverUrl: String = "",
    val photos: List<String> = emptyList(),
    val deals: List<GuideDeal> = emptyList(),
    val reviewCount: Int = 0,
    val latestReview: GuideReview? = null,
) {
    val categoryLabel: String
        get() = GuideCategory.entries.firstOrNull { it.id == category }?.label ?: "其他"

    val isFeaturedAd: Boolean
        get() = adSlot == "featured" || (promoted && adSlot == "none")

    val isCategoryTopAd: Boolean
        get() = adSlot == "category_top"

    val allImages: List<String>
        get() = (listOf(coverUrl) + photos).map(String::trim).filter(String::isNotBlank).distinct()
}

@Serializable
internal data class GuideDirectory(
    val name: String,
    val shops: List<GuideShop>,
    val merchantContact: String = "",
    val reviewsEnabled: Boolean = false,
    val reportsEnabled: Boolean = false,
)

@Serializable
internal data class GuideReviewPage(val reviews: List<GuideReview>, val nextCursor: String? = null)

@Serializable
internal data class GuideProfile(val nickname: String, val pendingNickname: String = "")

@Serializable
private data class OwnGuideReview(val review: GuideReview? = null)

internal val GUIDE_PRICE = Regex("[0-9]{1,4}(\\.[0-9]{1,2})?")
internal val GUIDE_ACCESS_CODE = Regex("[A-Za-z0-9_-]{43}")
private val GUIDE_SHOP_ID = Regex("[a-z0-9_-]{1,48}")
private val GUIDE_REVIEW_ID = Regex("[a-f0-9]{32}")
private val GUIDE_MEDIA_PATH = Regex("/media/[a-f0-9]{32}\\.(jpg|png|webp)")
private val GUIDE_METRIC_EVENTS = setOf("impression", "detail", "map", "deal", "perk")

internal fun GuideDirectory.filteredShops(
    category: GuideCategory?,
    area: String?,
    query: String = "",
    walkFrom: String? = null,
    maxWalk: Int? = null,
    maxPrice: Int? = null,
    sort: GuideSort = GuideSort.DEFAULT,
): List<GuideShop> {
    val keywords = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val filtered = shops.filter { shop ->
        (category == null || shop.category == category.id) &&
            (area == null || shop.area == area) &&
            (walkFrom == null || shop.walkFrom == walkFrom) &&
            (maxWalk == null || shop.walkMinutes?.let { it <= maxWalk } == true) &&
            (maxPrice == null || shop.averageYuan.toDoubleOrNull()?.let { it <= maxPrice } == true) &&
            keywords.all { keyword ->
                listOf(shop.name, shop.categoryLabel, shop.area, shop.address, shop.perk).any {
                    it.contains(keyword, ignoreCase = true)
                }
            }
    }
    return when (sort) {
        GuideSort.DEFAULT -> filtered
        GuideSort.NEAREST -> filtered.sortedBy { it.walkMinutes ?: Int.MAX_VALUE }
        GuideSort.LOWEST_PRICE -> filtered.sortedBy { it.averageYuan.toDoubleOrNull() ?: Double.MAX_VALUE }
        GuideSort.MOST_REVIEWED -> filtered.sortedByDescending { it.reviewCount }
    }
}

/** 根据当前是否选中了分类，分层筛选推广位（首页精选 / 分类置顶）。 */
internal fun GuideDirectory.promotedShops(
    category: GuideCategory?,
    area: String?,
    query: String = "",
    walkFrom: String? = null,
    maxWalk: Int? = null,
    maxPrice: Int? = null,
): List<GuideShop> {
    val candidates = filteredShops(category, area, query, walkFrom, maxWalk, maxPrice)
    return if (category != null) {
        (candidates.filter { it.isCategoryTopAd } + candidates.filter { it.isFeaturedAd })
            .distinctBy { it.id }
            .take(3)
    } else {
        candidates.filter { it.isFeaturedAd }.take(3)
    }
}

internal class GuideApiException(val code: Int) : Exception("校园指南服务 HTTP $code")

internal class CampusGuideApi(private val client: HttpClient, baseUrl: String) {
    private val base = baseUrl.trimEnd('/')
    private val json = Json { ignoreUnknownKeys = true }
    private val imageCache = LinkedHashMap<String, ByteArray>()

    fun resolveImageUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank() || trimmed.any { it.isWhitespace() || it == '\\' }) return null
        if (GUIDE_MEDIA_PATH.matches(trimmed)) return "$base$trimmed"
        val parsed = runCatching { Url(trimmed) }.getOrNull() ?: return null
        return trimmed.takeIf {
            parsed.protocol == URLProtocol.HTTPS && parsed.user == null && parsed.password == null
        }
    }

    suspend fun loadImageBytes(rawUrl: String): ByteArray? {
        val url = resolveImageUrl(rawUrl) ?: return null
        imageCache[url]?.let { return it }
        val bytes = runCatching {
            val response = client.get(url)
            if (response.status.value == 200) {
                val data = response.readRawBytes()
                if (data.size in 12..(5 * 1024 * 1024)) data else null
            } else null
        }.getOrNull() ?: return null
        if (imageCache.size >= 40) {
            imageCache.keys.firstOrNull()?.let { imageCache.remove(it) }
        }
        imageCache[url] = bytes
        return bytes
    }

    suspend fun directory(): GuideDirectory = decode(client.get("$base/v1/directory"))

    suspend fun recordEvent(shop: GuideShop, event: String) {
        if (event !in GUIDE_METRIC_EVENTS || !shop.id.matches(GUIDE_SHOP_ID)) return
        runCatching {
            client.post(shopUrl(shop, "event")) { body("event" to event) }
        }
    }

    suspend fun reviews(shop: GuideShop, before: String? = null): GuideReviewPage =
        decode(client.get(shopUrl(shop, "reviews")) { before?.let { parameter("before", it) } })

    suspend fun profile(key: String): GuideProfile =
        decode(client.get("$base/v1/profile") { bearerAuth(key) })

    suspend fun updateNickname(key: String, nickname: String): GuideProfile =
        decode(client.put("$base/v1/profile") {
            bearerAuth(key)
            body("nickname" to nickname)
        })

    suspend fun deleteAccount(key: String) =
        verify(client.delete("$base/v1/profile") { bearerAuth(key) }, 204)

    suspend fun myReview(shop: GuideShop, key: String): GuideReview? =
        decode<OwnGuideReview>(client.get(shopUrl(shop, "my-review")) { bearerAuth(key) }).review

    suspend fun publish(shop: GuideShop, key: String, text: String, paidYuan: String) =
        verify(client.put(shopUrl(shop, "my-review")) {
            bearerAuth(key)
            body("text" to text, "paidYuan" to paidYuan)
        }, 204)

    suspend fun deleteReview(shop: GuideShop, key: String) =
        verify(client.delete(shopUrl(shop, "my-review")) { bearerAuth(key) }, 204)

    suspend fun report(review: GuideReview, reason: String, details: String) {
        require(review.id.matches(GUIDE_REVIEW_ID))
        verify(client.post("$base/v1/reviews/${review.id}/reports") {
            body("reason" to reason, "details" to details)
        }, 204)
    }

    suspend fun correct(shop: GuideShop, details: String) =
        verify(client.post(shopUrl(shop, "corrections")) { body("details" to details) }, 204)

    suspend fun submitShop(
        name: String,
        category: String,
        area: String,
        address: String = "",
        averageYuan: String = "",
        recommendNote: String = "",
    ) = verify(
        client.post("$base/v1/submissions") {
            body(
                "name" to name,
                "category" to category,
                "area" to area,
                "address" to address,
                "averageYuan" to averageYuan,
                "recommendNote" to recommendNote,
            )
        },
        204,
    )

    private fun shopUrl(shop: GuideShop, action: String): String {
        require(shop.id.matches(GUIDE_SHOP_ID))
        return "$base/v1/shops/${shop.id}/$action"
    }

    private fun HttpRequestBuilder.body(vararg properties: Pair<String, String>) {
        contentType(ContentType.Application.Json)
        setBody(buildJsonObject { properties.forEach { (key, value) -> put(key, value) } }.toString())
    }

    private suspend fun verify(response: HttpResponse, expected: Int) {
        if (response.status.value != expected) {
            response.bodyAsText()
            throw GuideApiException(response.status.value)
        }
    }

    private suspend inline fun <reified T> decode(response: HttpResponse): T {
        verify(response, 200)
        return json.decodeFromString<T>(response.bodyAsText())
    }
}
