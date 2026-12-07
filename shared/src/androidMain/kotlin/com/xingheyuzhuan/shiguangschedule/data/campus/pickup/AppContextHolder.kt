package com.xingheyuzhuan.shiguangschedule.data.campus.pickup

import android.content.Context

/**
 * 全局应用上下文持有者。
 *
 * 通知监听服务不是 Composable，拿不到 LocalContext，
 * 所以由 MyApplication 在 onCreate 时注入一次。
 */
object AppContextHolder {

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun require(): Context = appContext
        ?: error("AppContextHolder 未初始化，请在 MyApplication.onCreate 中调用 init()")
}
