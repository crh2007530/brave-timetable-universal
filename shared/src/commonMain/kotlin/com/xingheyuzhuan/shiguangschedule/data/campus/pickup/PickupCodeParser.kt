package com.xingheyuzhuan.shiguangschedule.data.campus.pickup

/**
 * 从任意文本里抽出取件码。
 *
 * 各平台文案不统一，这里只做保守匹配，匹配不到宁可返回 null，不猜：
 *   取件码 123456 / 取货码：A1234 / 出库码 3-2-1234
 *   带「取件 / 取货 / 驿站 / 货架 / 柜机 / 出库」关键词的 4~12 位数字串
 */
internal object PickupCodeParser {

    private val keywordPattern = Regex("取件|取货|出库|驿站|货架|柜机|自提|待取|包裹")

    /** 显式字段：允许字母、数字和横杠（驿站常见 3-2-1234 这种货架号）。 */
    private val explicitPattern = Regex(
        "(?:取件码|取货码|提货码|出库码|取件凭证|货架号)\\s*[:：]?\\s*([0-9A-Za-z][0-9A-Za-z-]{3,14})"
    )

    /** 兜底：短信里常见「取件码 3-2-1234」或纯 6~8 位。 */
    private val loosePattern = Regex("(\\d{1,2}-\\d{1,2}-\\d{3,5}|\\b\\d{6,8}\\b)")

    private val pinduoduo = Regex("拼多多|多多")
    private val cainiao = Regex("菜鸟")
    private val taobao = Regex("淘宝|天猫")
    private val douyin = Regex("抖音")
    private val jd = Regex("京东")

    fun parse(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val normalized = text.replace('\u00A0', ' ').replace('\u3000', ' ')

        explicitPattern.find(normalized)?.groupValues?.getOrNull(1)?.let { hit ->
            val cleaned = hit.trim().trimEnd('，', ',', '。', '.', '！', '!')
            if (cleaned.length >= 4) return cleaned
        }

        if (keywordPattern.containsMatchIn(normalized)) {
            loosePattern.find(normalized)?.groupValues?.getOrNull(1)?.let { return it }
        }
        return null
    }

    /** 这条文本是不是「已取件」通知——命中就把对应码从看板里移除。 */
    fun isPickedUp(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return Regex("已取件|已取出|取件成功|已签收|已领取|取出成功|已完成取件").containsMatchIn(text)
    }

    /** 猜平台：短信里常写「菜鸟驿站」「拼多多」，号段兜底。 */
    fun platformOf(text: String?, sender: String? = null): String {
        val body = text.orEmpty()
        return when {
            cainiao.containsMatchIn(body) -> "菜鸟"
            pinduoduo.containsMatchIn(body) -> "拼多多"
            jd.containsMatchIn(body) -> "京东"
            douyin.containsMatchIn(body) -> "抖音"
            taobao.containsMatchIn(body) -> "淘宝"
            sender?.startsWith("106") == true -> "驿站短信"
            else -> "快递"
        }
    }

    /** 从文本里猜驿站名，例如「菜鸟驿站（南门）」→ 南门。 */
    fun station(text: String?): String {
        if (text.isNullOrBlank()) return ""
        Regex("驿站\\s*[（(]([^)）]{1,12})[)）]").find(text)?.groupValues?.getOrNull(1)?.let {
            return it.trim()
        }
        Regex("([\\u4e00-\\u9fa5]{2,6})驿站").find(text)?.groupValues?.getOrNull(1)?.let {
            return it.trim() + "驿站"
        }
        return ""
    }
}
