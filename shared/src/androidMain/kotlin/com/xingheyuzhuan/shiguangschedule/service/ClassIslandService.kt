package com.xingheyuzhuan.shiguangschedule.service

import android.app.Notification
import android.app.PendingIntent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 课前「灵动岛」提醒：在屏幕顶部中间弹一颗黑色胶囊，显示课程与倒计时，几秒后自动消失。
 *
 * 需要悬浮窗权限（SYSTEM_ALERT_WINDOW）。没授权时静默跳过，普通通知照旧。
 */
class ClassIslandService : Service() {

    companion object {
        private const val CHANNEL_ID = "class_island"
        private const val FOREGROUND_ID = 8021
        const val EXTRA_TITLE = "island_title"
        const val EXTRA_SUBTITLE = "island_subtitle"
        const val EXTRA_HOLD_MS = "island_hold_ms"

        /** 悬浮窗权限是否已授予。 */
        fun canShow(context: Context): Boolean =
            Settings.canDrawOverlays(context)

        fun start(context: Context, title: String, subtitle: String, holdMs: Long = 9000L) {
            val intent = Intent(context, ClassIslandService::class.java).apply {
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_SUBTITLE, subtitle)
                putExtra(EXTRA_HOLD_MS, holdMs)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }
    }

    private var view: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private val dismiss = Runnable { finishSelf() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty()
        val subtitle = intent?.getStringExtra(EXTRA_SUBTITLE).orEmpty()
        val hold = intent?.getLongExtra(EXTRA_HOLD_MS, 9000L) ?: 9000L
        showIsland(title, subtitle, hold)
        return START_NOT_STICKY
    }

    /** 前台服务才允许在后台启动，通知本身尽量低调。 */
    private fun startAsForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "课前灵动岛", NotificationManager.IMPORTANCE_MIN
            ).apply { setShowBadge(false) }
            nm.createNotificationChannel(channel)
        }
        val granted = canShow(this)
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }
        val notification = builder
            .setContentTitle(if (granted) "课前提醒" else "课前提醒（灵动岛未开启）")
            .setContentText(if (granted) "正在显示灵动岛" else "点这里开启悬浮窗权限，才能显示灵动岛")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    if (granted) Intent(this, android.app.Activity::class.java)
                    else Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:$packageName")
                    ),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setVibrate(longArrayOf(0, 90, 60, 90))
                }
            }
            .build()
        runCatching { startForeground(FOREGROUND_ID, notification) }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun showIsland(title: String, subtitle: String, holdMs: Long) {
        vibrate()
        if (!canShow(this)) {
            // 没悬浮窗权限：保留那条提示通知，让用户自己去开；同时震动提醒已到点
            handler.postDelayed({ stopSelf() }, holdMs)
            return
        }
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(28).toFloat()
                setColor(Color.parseColor("#0B0B0B"))
            }
        }

        val dot = TextView(this).apply {
            text = "●"
            setTextColor(Color.parseColor("#7CE38B"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }

        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, 0, 0)
        }
        texts.addView(TextView(this).apply {
            text = title
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            maxLines = 1
        })
        if (subtitle.isNotBlank()) {
            texts.addView(TextView(this).apply {
                text = subtitle
                setTextColor(Color.parseColor("#B9C2BD"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                maxLines = 1
            })
        }

        pill.addView(dot)
        pill.addView(texts)
        pill.setOnClickListener { finishSelf() }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(58)
        }

        runCatching { wm.addView(pill, params) }
            .onSuccess {
                view = pill
                // 从 -60dp 滑入到顶部
                pill.translationY = -dp(60).toFloat()
                pill.alpha = 0f
                pill.animate().translationY(0f).alpha(1f).setDuration(240L).start()
                handler.postDelayed(dismiss, holdMs)
            }
            .onFailure { stopSelf() }
    }

    /** 课前提醒的触觉反馈：两短一长，能感觉到但不吵。 */
    private fun vibrate() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager
                manager.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as android.os.Vibrator
            }
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    android.os.VibrationEffect.createWaveform(longArrayOf(0, 110, 70, 110, 70, 220), -1)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(longArrayOf(0, 110, 70, 110, 70, 220), -1)
            }
        }
    }

    private fun finishSelf() {
        handler.removeCallbacks(dismiss)
        view?.let { v ->
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            runCatching { wm.removeView(v) }
        }
        view = null
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(dismiss)
        view?.let { v ->
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            runCatching { wm.removeView(v) }
        }
        view = null
        super.onDestroy()
    }
}
