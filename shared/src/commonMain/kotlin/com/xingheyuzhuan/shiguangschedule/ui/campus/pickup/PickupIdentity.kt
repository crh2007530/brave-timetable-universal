package com.xingheyuzhuan.shiguangschedule.ui.campus.pickup

import androidx.compose.runtime.Composable

/**
 * 快递取件「身份码」快捷入口。
 *
 * 身份码必须由淘宝 / 拼多多自己的 App 显示（需要登录态），
 * 这里只负责把对应 App 唤起，不在本地生成任何码。
 *
 * 唤起方式参考 MIT 项目 SchedR 的 `data/pickup/IdentityCode.kt`，
 * 详见仓库根目录 CREDITS.md。
 */
internal interface PickupIdentity {

    /** 权限变化或返回前台时递增，用于触发界面自动重新检测安装状态。 */
    val refreshTick: Int

    /** 设备上是否检测到对应 App。 */
    fun installed(shop: PickupShop): Boolean

    /** 当前系统是否支持且尚未授予「读取应用列表」权限。 */
    fun needsAppListPermission(): Boolean

    /** 申请「读取应用列表」权限；若系统未弹窗或被拒绝，则直接跳转到权限设置页。 */
    fun requestAppListPermission()

    /** 直接跳转到本应用的系统权限管理页。 */
    fun openPermissionSettings()

    /** 直接尝试唤起身份码页面（不因安装检测失败而拦截）；返回 false 表示未安装或唤起失败。 */
    fun open(shop: PickupShop): Boolean

    /** 引导去应用商店。 */
    fun openStore(shop: PickupShop)

    /** 支付宝里也能出菜鸟身份码，作为备选。 */
    fun alipayAvailable(): Boolean

    fun openAlipay(): Boolean
}

internal enum class PickupShop(val label: String, val hint: String) {
    CAINIAO("菜鸟", "身份码 / 取件码"),
    PINDUODUO("拼多多", "身份码 / 取件码"),
    TAOBAO("淘宝", "身份码 / 取件码"),
    DOUYIN("抖音", "订单 / 取件码"),
    JD("京东", "订单 / 取件码"),
}

@Composable
internal expect fun rememberPickupIdentity(): PickupIdentity
