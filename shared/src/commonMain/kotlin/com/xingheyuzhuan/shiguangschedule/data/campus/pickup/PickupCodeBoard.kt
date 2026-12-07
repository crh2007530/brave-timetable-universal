package com.xingheyuzhuan.shiguangschedule.data.campus.pickup

/**
 * 一条取件信息。
 *
 * @param code 取件码或身份码里的数字串
 * @param platform 来源平台（菜鸟 / 拼多多 / 淘宝 / 抖音 / 京东）
 * @param station 驿站或柜机，抓不到时为空
 * @param at 记录时间（毫秒）
 */
internal data class PickupCode(
    val code: String,
    val platform: String,
    val station: String = "",
    val at: Long = 0L,
)

/**
 * 取件码看板：把从通知栏 / 剪贴板拿到的取件码暂存在本地，
 * 供校园页直接显示，不需要每次跳去对方 App。
 *
 * 只保存码本身，不上传、不联网。
 */
internal expect object PickupCodeBoard {

    /** 最近的几条，按时间倒序。 */
    fun recent(limit: Int = 3): List<PickupCode>

    /** 记录一条，同码覆盖。 */
    fun push(entry: PickupCode)

    /** 取件完成或手动清掉某条。 */
    fun remove(code: String)

    fun clear()
}
