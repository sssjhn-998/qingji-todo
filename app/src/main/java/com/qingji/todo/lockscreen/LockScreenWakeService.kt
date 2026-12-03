package com.qingji.todo.lockscreen

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.qingji.todo.R
import com.qingji.todo.data.AppPreferences
import com.qingji.todo.island.IslandAccessibilityService

/**
 * 锁屏小组件唤醒守护服务（防划掉后台版）：
 * - 当无障碍顶层服务（IslandAccessibilityService）已开启时，锁屏监听直接由系统托管的无障碍服务承接，
 *   无需额外保活通知且彻底免疫划掉后台；
 * - 未开启无障碍时，本服务以 stopWithTask=false 运行，并在 onTaskRemoved 时通过 AlarmManager 自动复活。
 */
class LockScreenWakeService : Service() {

    private var receiverRegistered = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            LockScreenTriggerCoordinator.onScreenEvent(this@LockScreenWakeService, action)
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        promoteForeground()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        receiverRegistered = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!AppPreferences.isLockScreenTodoEnabled(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        promoteForeground()
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // 用户从最近任务划掉 App 时，如未启用无障碍系统级托管，自动安排 1.2 秒后复活守护并补刷锁屏卡片
        if (AppPreferences.isLockScreenTodoEnabled(this) && !IslandAccessibilityService.isEnabled(this)) {
            scheduleRevive(this)
        }
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            try {
                unregisterReceiver(screenReceiver)
            } catch (_: Exception) {
            }
            receiverRegistered = false
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun promoteForeground() {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_todo)
            .setContentTitle("锁屏待办小组件已就绪")
            .setContentText("按电源键亮屏自动展示今日待办小组件")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    FOREGROUND_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(FOREGROUND_ID, notification)
            }
        } catch (_: Exception) {
        }
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "锁屏小组件守护服务",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = "用于在按下电源键亮屏时自动展示锁屏待办小组件（静音低占用）"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "qingji_lockscreen_wake_daemon"
        private const val FOREGROUND_ID = 9005
        private const val REVIVE_REQ_CODE = 9006

        fun syncState(context: Context) {
            val appContext = context.applicationContext
            // 如果独立进程无障碍顶层服务已启用，则直接由 :island 系统级托管锁屏监听，无需额外常驻服务
            val handledByAccessibility = IslandAccessibilityService.isEnabled(appContext)
            if (AppPreferences.isLockScreenTodoEnabled(appContext) &&
                Settings.canDrawOverlays(appContext) &&
                !handledByAccessibility
            ) {
                try {
                    ContextCompat.startForegroundService(
                        appContext,
                        Intent(appContext, LockScreenWakeService::class.java)
                    )
                } catch (_: Exception) {
                }
            } else {
                try {
                    appContext.stopService(Intent(appContext, LockScreenWakeService::class.java))
                } catch (_: Exception) {
                }
            }
        }

        private fun scheduleRevive(context: Context) {
            try {
                val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val pi = PendingIntent.getBroadcast(
                    context,
                    REVIVE_REQ_CODE,
                    Intent(context, LockScreenReviveReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val triggerAt = SystemClock.elapsedRealtime() + 1_200L
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
            } catch (_: Exception) {
            }
        }
    }
}
