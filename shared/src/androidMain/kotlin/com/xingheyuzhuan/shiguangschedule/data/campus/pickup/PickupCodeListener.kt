package com.xingheyuzhuan.shiguangschedule.data.campus.pickup

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * 取件码自动抓取。
 *
 * 监听菜鸟 / 拼多多 / 淘宝 / 抖音 / 京东的取件类通知，
 * 解析出取件码后写进 [PickupCodeBoard]，校园页直接显示，不用再跳 App。
 *
 * 只读取通知文本，不读其他内容，不联网。
 */
class PickupCodeListener : NotificationListenerService() {

    private companion object {
        val WATCHED = setOf(
            "com.cainiao.wireless",          // 菜鸟
            "com.xunmeng.pinduoduo",         // 拼多多
            "com.taobao.taobao",             // 淘宝
            "com.ss.android.ugc.aweme",      // 抖音
            "com.jingdong.app.mall",         // 京东
        )
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn ?: return
        val pkg = notification.packageName ?: return
        if (pkg !in WATCHED) return

        val text = collectText(notification.notification) ?: return

        // 已取件：把对应码从看板移除，避免堆积
        if (PickupCodeParser.isPickedUp(text)) {
            PickupCodeParser.parse(text)?.let { runCatching { PickupCodeBoard.remove(it) } }
            return
        }

        val code = PickupCodeParser.parse(text) ?: return

        runCatching {
            PickupCodeBoard.push(
                PickupCode(
                    code = code,
                    platform = platformName(pkg),
                    station = PickupCodeParser.station(text),
                    at = System.currentTimeMillis(),
                )
            )
        }
    }

    private fun collectText(notification: Notification): String? {
        val extras = notification.extras ?: return null
        val pieces = buildList {
            extras.getCharSequence(Notification.EXTRA_TITLE)?.let { add(it.toString()) }
            extras.getCharSequence(Notification.EXTRA_TEXT)?.let { add(it.toString()) }
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.let { add(it.toString()) }
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.let { add(it.toString()) }
            extras.getCharSequence(Notification.EXTRA_INFO_TEXT)?.let { add(it.toString()) }
        }
        return pieces.joinToString(" ").ifBlank { null }
    }

    private fun platformName(pkg: String): String = when (pkg) {
        "com.cainiao.wireless" -> "菜鸟"
        "com.xunmeng.pinduoduo" -> "拼多多"
        "com.taobao.taobao" -> "淘宝"
        "com.ss.android.ugc.aweme" -> "抖音"
        "com.jingdong.app.mall" -> "京东"
        else -> "快递"
    }
}
