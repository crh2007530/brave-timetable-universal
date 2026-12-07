package com.xingheyuzhuan.shiguangschedule.data.campus.device

import androidx.compose.runtime.Composable

/**
 * 校园设备的凭证存储。
 *
 * 存的是服务商 token、上次查询到的设备和进行中的订单。
 * U净 的订单号必须跨进程存活：订单丢了，蓝牙启动时服务端不签发指令，
 * 用户会看到「点了启动但机器没反应」。
 *
 * 实现按平台走系统自带的键值存储（SharedPreferences / Preferences / NSUserDefaults），
 * 都是明文；token 本身时效有限，风险与官方 App 的 storage 同级。
 */
internal interface CampusCredentialStore {

    /** 读取某个服务商的全部键值。 */
    fun read(provider: String): Map<String, String>

    /** 合并写入（不清除未列出的键）。 */
    fun write(provider: String, values: Map<String, String>)

    /** 清空某个服务商。 */
    fun clear(provider: String)
}

@Composable
internal expect fun rememberCampusCredentialStore(): CampusCredentialStore
