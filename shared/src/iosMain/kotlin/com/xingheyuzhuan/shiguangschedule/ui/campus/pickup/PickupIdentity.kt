package com.xingheyuzhuan.shiguangschedule.ui.campus.pickup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/** ios 平台没有淘宝/拼多多 App，身份码入口直接报告不可用。 */
private object NoopPickupIdentity : PickupIdentity {
    override val refreshTick: Int = 0
    override fun installed(shop: PickupShop): Boolean = false
    override fun needsAppListPermission(): Boolean = false
    override fun requestAppListPermission() = Unit
    override fun openPermissionSettings() = Unit
    override fun open(shop: PickupShop): Boolean = false
    override fun openStore(shop: PickupShop) = Unit
    override fun alipayAvailable(): Boolean = false
    override fun openAlipay(): Boolean = false
}

@Composable
internal actual fun rememberPickupIdentity(): PickupIdentity = remember { NoopPickupIdentity }