package com.xingheyuzhuan.shiguangschedule.ui.campus.pickup

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.IntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * 唤起菜鸟 / 拼多多 / 淘宝的身份码页，并提供国产 ROM「读取应用列表」权限的直达授权入口。
 *
 * 身份码由对方 App 用自己的登录态渲染，第三方只能把那一页唤起；
 * 开屏广告属于对方 App，外部无法跳过。
 */
private object PickupResolver {

    const val PKG_CAINIAO = "com.cainiao.wireless"
    const val PKG_PINDUODUO = "com.xunmeng.pinduoduo"
    const val PKG_TAOBAO = "com.taobao.taobao"
    const val PKG_DOUYIN = "com.ss.android.ugc.aweme"
    const val PKG_JD = "com.jingdong.app.mall"
    const val PKG_ALIPAY = "com.eg.android.AlipayGphone"

    /** 工信部/泰尔标准定义的「读取应用列表」运行时权限（HyperOS/MIUI/ColorOS/OriginOS 等支持）。 */
    const val PERM_GET_INSTALLED_APPS = "com.android.permission.GET_INSTALLED_APPS"

    /** 淘宝要走 tbopen 中转，h5Url 必须整体 URL 编码，否则只打开首页。 */
    private const val TAOBAO_URI =
        "taobao://m.taobao.com/tbopen/index.html" +
            "?h5Url=https%3A%2F%2Fpages-fast.m.taobao.com%2Fwow%2Fz%2Funiapp%2F1011717" +
            "%2Flast-mile-fe%2Fend-collect-platform%2Fidentity-code%3Fx-ssr%3Dtrue"

    /** tab=ID_CODE 直达身份码页；entry_source=11 标记外部唤起。 */
    private const val PINDUODUO_URI =
        "pinduoduo://com.xunmeng.pinduoduo/mdkd/package?tab=ID_CODE&entry_source=11"

    /** 抖音商城「我的订单」列表，进待收货即可看快递取件码。 */
    private const val DOUYIN_URI = "snssdk1128://ecom_order_list"

    /** 京东订单列表页（JSON 参数做 URL 编码），进待收货即可看取件码。 */
    private const val JD_URI =
        "openapp.jdmobile://virtual?params=%7B%22category%22%3A%22jump%22%2C%22des%22%3A%22orderlist%22%7D"

    /**
     * 菜鸟的深链按常见形式依次尝试；
     * 都不成就退回「把菜鸟拉起来」，由用户点一下身份码。
     */
    private val CAINIAO_URIS = listOf(
        "cainiao://cainiao.com/identitycode",
        "cainiao://identitycode",
        "cainiaoglobal://identitycode",
    )

    fun packageOf(shop: PickupShop): String = when (shop) {
        PickupShop.CAINIAO -> PKG_CAINIAO
        PickupShop.PINDUODUO -> PKG_PINDUODUO
        PickupShop.TAOBAO -> PKG_TAOBAO
        PickupShop.DOUYIN -> PKG_DOUYIN
        PickupShop.JD -> PKG_JD
    }

    fun supportsAppListPermission(context: Context): Boolean = runCatching {
        context.packageManager.getPermissionInfo(PERM_GET_INSTALLED_APPS, 0)
        true
    }.getOrDefault(false)

    fun needsAppListPermission(context: Context): Boolean {
        if (!supportsAppListPermission(context)) return false
        return ContextCompat.checkSelfPermission(context, PERM_GET_INSTALLED_APPS) !=
            PackageManager.PERMISSION_GRANTED
    }

    /**
     * 直接跳转到本应用的系统权限管理页：
     * 优先直达小米/HyperOS 权限管理页，其他系统退回标准应用详情页。
     */
    fun openPermissionSettings(context: Context) {
        val pkg = context.packageName
        val candidates = listOf(
            Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                putExtra("extra_pkgname", pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", pkg, null),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
        for (intent in candidates) {
            if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) {
                return
            }
        }
    }

    fun installed(context: Context, shop: PickupShop): Boolean = runCatching {
        context.packageManager.getPackageInfo(packageOf(shop), 0)
        true
    }.getOrDefault(false)

    /**
     * 不再因 installed() 误判而拦截点击，直接尝试拉起目标 App 的身份码页；
     * 若未安装则由 startActivity 失败并返回 false。
     */
    fun open(context: Context, shop: PickupShop): Boolean = when (shop) {
        PickupShop.CAINIAO -> openCainiao(context)
        else -> {
            val pkg = packageOf(shop)
            fire(context, Uri.parse(uriOf(shop)), pkg) || launchMain(context, pkg)
        }
    }

    private fun uriOf(shop: PickupShop): String = when (shop) {
        PickupShop.PINDUODUO -> PINDUODUO_URI
        PickupShop.TAOBAO -> TAOBAO_URI
        PickupShop.DOUYIN -> DOUYIN_URI
        PickupShop.JD -> JD_URI
        PickupShop.CAINIAO -> CAINIAO_URIS.first()
    }

    private fun openCainiao(context: Context): Boolean {
        for (uri in CAINIAO_URIS) {
            if (fire(context, Uri.parse(uri), PKG_CAINIAO)) return true
        }
        // 深链不认就拉起菜鸟主界面，让用户点「身份码」
        return launchMain(context, PKG_CAINIAO)
    }

    private fun fire(context: Context, uri: Uri, pkg: String): Boolean {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            )
            return true
        }
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, uri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            )
            return true
        }
        return false
    }

    private fun launchMain(context: Context, pkg: String): Boolean {
        runCatching {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return true
            }
        }
        // 兜底：部分系统限制 getLaunchIntentForPackage 时，直接发带包名的 LAUNCHER Intent
        return runCatching {
            val fallback = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
            true
        }.getOrDefault(false)
    }

    fun openStore(context: Context, shop: PickupShop) {
        val pkg = packageOf(shop)
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
                    .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            )
        }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://app.mi.com/details?id=$pkg"),
                    ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                )
            }
        }
    }

    fun alipayInstalled(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(PKG_ALIPAY, 0)
        true
    }.getOrDefault(false)

    /** 支付宝里搜「菜鸟」也能出身份码，作为菜鸟 App 未安装时的备选。 */
    fun openAlipay(context: Context): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("alipays://platformapi/startapp?appId=20000067"))
            .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

private class AndroidPickupIdentity(
    private val context: Context,
    private val refreshTickState: IntState,
    private val onRequestPermission: () -> Unit,
) : PickupIdentity {

    override val refreshTick: Int
        get() = refreshTickState.intValue

    override fun installed(shop: PickupShop): Boolean = PickupResolver.installed(context, shop)

    override fun needsAppListPermission(): Boolean = PickupResolver.needsAppListPermission(context)

    override fun requestAppListPermission() = onRequestPermission()

    override fun openPermissionSettings() = PickupResolver.openPermissionSettings(context)

    override fun open(shop: PickupShop): Boolean = PickupResolver.open(context, shop)

    override fun openStore(shop: PickupShop) = PickupResolver.openStore(context, shop)

    override fun alipayAvailable(): Boolean = PickupResolver.alipayInstalled(context)

    override fun openAlipay(): Boolean = PickupResolver.openAlipay(context)
}

@Composable
internal actual fun rememberPickupIdentity(): PickupIdentity {
    val context = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    val refreshTickState = remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTickState.intValue += 1
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshTickState.intValue += 1
        if (!granted) {
            PickupResolver.openPermissionSettings(context)
        }
    }

    return remember(context, permissionLauncher) {
        AndroidPickupIdentity(
            context = context,
            refreshTickState = refreshTickState,
            onRequestPermission = {
                if (PickupResolver.supportsAppListPermission(context)) {
                    runCatching {
                        permissionLauncher.launch(PickupResolver.PERM_GET_INSTALLED_APPS)
                    }.onFailure {
                        PickupResolver.openPermissionSettings(context)
                    }
                } else {
                    PickupResolver.openPermissionSettings(context)
                }
            },
        )
    }
}
