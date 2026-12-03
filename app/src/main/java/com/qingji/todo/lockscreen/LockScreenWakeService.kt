package com.qingji.todo.lockscreen

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.qingji.todo.R
import com.qingji.todo.TodoApplication
import com.qingji.todo.data.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 锁屏小组件唤醒守护服务：
 * - 零耗电动态监听 ACTION_SCREEN_OFF / ACTION_SCREEN_ON
 * - 熄屏瞬间静默附着 LockScreenWidgetActivity（showWhenLocked=true, turnScreenOn=false）
 * - 下一次按下电源键亮屏时，无需解锁、不依赖系统是否隐藏锁屏通知，立即呈现苹果风毛玻璃待办小组件
 */
class LockScreenWakeService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var receiverRegistered = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action != Intent.ACTION_SCREEN_OFF && action != Intent.ACTION_SCREEN_ON) return
            if (!AppPreferences.isLockScreenTodoEnabled(this@LockScreenWakeService)) return

            serviceScope.launch {
                val app = application as TodoApplication
                val allItems = app.repository.getAllSync()
                val pending = allItems.filter { !it.isCompleted }

                // 同步刷新系统锁屏通知卡片（双保险）
                LockScreenTodoManager.refresh(this@LockScreenWakeService, allItems, forceRepush = false)

                if (pending.isEmpty()) return@launch
                if (!Settings.canDrawOverlays(this@LockScreenWakeService)) return@launch

                if (action == Intent.ACTION_SCREEN_ON) {
                    val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                    if (!km.isKeyguardLocked) return@launch
                }

                try {
                    startActivity(LockScreenWidgetActivity.createIntent(this@LockScreenWakeService, previewMode = false))
                } catch (_: Exception) {
                }
            }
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

    override fun onDestroy() {
        if (receiverRegistered) {
            try {
                unregisterReceiver(screenReceiver)
            } catch (_: Exception) {
            }
            receiverRegistered = false
        }
        serviceScope.cancel()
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

        fun syncState(context: Context) {
            val appContext = context.applicationContext
            if (AppPreferences.isLockScreenTodoEnabled(appContext) && Settings.canDrawOverlays(appContext)) {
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
    }
}
