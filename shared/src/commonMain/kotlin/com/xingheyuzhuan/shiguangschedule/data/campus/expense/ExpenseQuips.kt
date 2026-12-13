package com.xingheyuzhuan.shiguangschedule.data.campus.expense

/**
 * 奶龙的记账回话：确认「记住了」再顺嘴调侃一句。
 *
 * 规则：按分类 + 金额 + 时段挑一句话，尽量不连着重复。
 */
internal object ExpenseQuips {

    private val normal = listOf(
        "记住了！%s 花了 %.2f，钱包又薄了一层。",
        "记下了，%.2f 块。奶龙替你的余额默哀三秒。",
        "好的，%s %.2f，这钱花得值不值你心里有数。",
        "记账成功：%.2f。别问我为什么吃得比我多。",
        "记上了，%s 花了 %.2f。下个月别哭。",
    )

    private val big = listOf(
        "哇，%s 一次 %.2f！你是把食堂当自助餐了吗？",
        "%.2f！这一笔够奶龙吃十顿草了。",
        "记住了，%.2f。这么花，月底的泡面在等你。",
    )

    private val small = listOf(
        "%.2f，省得漂亮，奶龙给你点个赞。",
        "%s 才 %.2f，继续保持，别明天报复性消费。",
    )

    private val lateNight = listOf(
        "都这个点了还花 %.2f？奶龙不说你，你自己想。",
        "记下了，%.2f。夜里这顿，明天体重会替你记账。",
    )

    private val byCategory = mapOf(
        "餐饮" to listOf(
            "记住了！%s %.2f，又是吃。奶龙都不好意思提醒你了。",
            "%.2f 的饭钱，记上了。你食堂的频率比上课高。",
        ),
        "交通" to listOf(
            "记下了，%s %.2f。能走路就别打车，腿是免费的。",
        ),
        "购物" to listOf(
            "记住了，%s %.2f。购物车清空了吗？清空钱包了。",
        ),
        "学习" to listOf(
            "%s %.2f，这笔奶龙支持，花在书上比花在嘴上强。",
        ),
        "校园" to listOf(
            "记上了，%s %.2f。电费水费躲不掉，认了。",
        ),
    )

    /**
     * @param category 分类
     * @param amount   金额
     * @param hour     0~23
     * @param seed     用来换着花样，一般传笔数
     */
    fun reply(category: String, amount: Double, hour: Int, seed: Int): String {
        val pool = when {
            amount >= 100 -> big
            hour >= 22 || hour < 5 -> lateNight
            amount <= 5 -> small
            byCategory[category] != null && seed % 2 == 0 -> byCategory.getValue(category)
            else -> normal
        }
        val template = pool[seed.absoluteModulo(pool.size)]
        return try {
            template.format(category, amount)
        } catch (_: Exception) {
            "记住了！$category $amount"
        }
    }
}

private fun Int.absoluteModulo(n: Int): Int {
    if (n <= 0) return 0
    val v = this % n
    return if (v < 0) v + n else v
}
