package com.xingheyuzhuan.shiguangschedule.data.campus.expense

/** 记一笔消费。 */
internal data class Expense(
    val id: String,
    val amount: Double,
    val category: String,
    val note: String,
    val atMillis: Long,
    val source: String,
)

/** 语音/文字记账解析结果。 */
internal data class ExpenseParseResult(
    val amount: Double?,
    val category: String,
    val note: String,
)

/**
 * 把「今天吃饭花了十五块」这类口语解析成金额 + 分类。
 */
internal object ExpenseParser {

    private val cats = listOf(
        "餐饮" to listOf("吃", "饭", "食堂", "外卖", "奶茶", "咖啡", "早餐", "午饭", "晚饭", "夜宵", "零食", "水果"),
        "交通" to listOf("打车", "出租", "滴滴", "公交", "地铁", "高铁", "火车", "机票", "共享单车", "骑车"),
        "购物" to listOf("淘宝", "京东", "拼多多", "买", "超市", "快递", "网购", "商场"),
        "学习" to listOf("书", "教材", "打印", "文具", "网课", "考试", "报名"),
        "娱乐" to listOf("电影", "游戏", "唱歌", "ktv", "健身", "旅游", "门票"),
        "通讯" to listOf("话费", "流量", "宽带"),
        "校园" to listOf("电费", "水费", "洗衣", "洗澡", "校园卡", "充卡", "宿舍"),
        "医疗" to listOf("药", "医院", "看病", "体检"),
    )

    private const val DEFAULT_CATEGORY = "其他"

    private const val CN = "零一二两三四五六七八九十百千万"
    private const val CN_DIGIT = "一二三四五六七八九"

    fun parse(text: String): ExpenseParseResult {
        val t = text.trim()
        if (t.isEmpty()) return ExpenseParseResult(null, DEFAULT_CATEGORY, "")

        val amount = extractAmount(t)
        val category = cats.firstOrNull { (_, words) -> words.any { t.contains(it, ignoreCase = true) } }
            ?.first ?: DEFAULT_CATEGORY

        return ExpenseParseResult(amount, category, t.take(40))
    }

    /** 从一句话里抠出金额。 */
    fun extractAmount(text: String): Double? {
        // 0a) 「十八块五」：块后的个位数是角
        Regex("[$CN]+\\s*[块元]\\s*[$CN_DIGIT]").find(text)?.let { m ->
            val s = m.value
            val idx = s.indexOfFirst { it == '块' || it == '元' }
            if (idx > 0) {
                val yuan = cnToNumber(s.substring(0, idx).trim())
                val jiao = cnToNumber(s.substring(idx + 1).trim())
                if (yuan != null && yuan > 0) return yuan + (jiao ?: 0.0) / 10.0
            }
        }

        // 0b) 「15块3」
        Regex("""(\d+(?:\.\d{1,2})?)\s*[块元]\s*(\d)""").find(text)?.let { m ->
            val yuan = m.groupValues[1].toDoubleOrNull()
            val jiao = m.groupValues[2].toDoubleOrNull()
            if (yuan != null && yuan > 0) return yuan + (jiao ?: 0.0) / 10.0
        }

        // 1) 阿拉伯数字
        Regex("""\d+(?:\.\d{1,2})?""").findAll(text).lastOrNull()?.let { m ->
            val v = m.value.toDoubleOrNull()
            if (v != null && v > 0) return v
        }

        // 2) 中文数字 + 块/元
        Regex("[$CN]+\\s*[块元]").find(text)?.let { m ->
            val raw = m.value.dropLast(1).trim()
            cnToNumber(raw)?.let { if (it > 0) return it }
        }

        // 3) 纯中文数字兜底
        Regex("[$CN]{2,}").find(text)?.let { m ->
            cnToNumber(m.value)?.let { if (it > 0) return it }
        }

        return null
    }

    /** 中文数字转 Double：十五→15，一百二→120，两千→2000。 */
    fun cnToNumber(raw: String): Double? {
        if (raw.isEmpty()) return null
        val digits = mapOf(
            '零' to 0.0, '一' to 1.0, '二' to 2.0, '两' to 2.0, '三' to 3.0, '四' to 4.0,
            '五' to 5.0, '六' to 6.0, '七' to 7.0, '八' to 8.0, '九' to 9.0,
        )

        var total = 0.0
        var section = 0.0
        var number = 0.0
        var seenAny = false
        var lastUnit: Char? = null
        var zeroAfterUnit = false

        for (ch in raw) {
            when {
                digits.containsKey(ch) -> {
                    number = digits.getValue(ch)
                    if (ch == '零') zeroAfterUnit = true
                    seenAny = true
                }
                ch == '十' -> {
                    section += (if (number == 0.0) 1.0 else number) * 10
                    number = 0.0
                    seenAny = true
                    zeroAfterUnit = false
                    lastUnit = '十'
                }
                ch == '百' -> {
                    section += (if (number == 0.0) 1.0 else number) * 100
                    number = 0.0
                    seenAny = true
                    zeroAfterUnit = false
                    lastUnit = '百'
                }
                ch == '千' -> {
                    section += (if (number == 0.0) 1.0 else number) * 1000
                    number = 0.0
                    seenAny = true
                    zeroAfterUnit = false
                    lastUnit = '千'
                }
                ch == '万' -> {
                    total += (section + number) * 10000
                    section = 0.0
                    number = 0.0
                    seenAny = true
                    zeroAfterUnit = false
                    lastUnit = '万'
                }
            }
        }

        if (!seenAny) return null

        // 口语省略：一百二 = 120，三千五 = 3500
        if (!zeroAfterUnit && number in 1.0..9.0 && lastUnit != null) {
            number *= when (lastUnit) {
                '百' -> 10.0
                '千' -> 100.0
                '万' -> 1000.0
                else -> 1.0
            }
        }

        return total + section + number
    }
}
