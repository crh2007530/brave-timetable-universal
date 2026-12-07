package com.xingheyuzhuan.shiguangschedule.data.campus.pickup

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

/**
 * 驿站取件短信抓取。
 *
 * 学校驿站的到达短信基本都带取件码，例如：
 *   「【菜鸟驿站】您的包裹已到南门驿站，取件码 3-2-1234，请及时领取」
 * 收到就写进 [PickupCodeBoard]，校园页直接显示。
 *
 * 只解析含取件关键词的短信，其它短信一律忽略、不保存、不上传。
 */
class PickupSmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        val sender = messages.firstOrNull()?.originatingAddress.orEmpty()
        val body = messages.joinToString("") { it.messageBody.orEmpty() }
        if (body.isBlank()) return

        if (PickupCodeParser.isPickedUp(body)) {
            PickupCodeParser.parse(body)?.let { runCatching { PickupCodeBoard.remove(it) } }
            return
        }

        val code = PickupCodeParser.parse(body) ?: return

        runCatching {
            PickupCodeBoard.push(
                PickupCode(
                    code = code,
                    platform = PickupCodeParser.platformOf(body, sender),
                    station = PickupCodeParser.station(body),
                    at = System.currentTimeMillis(),
                )
            )
        }
    }
}
