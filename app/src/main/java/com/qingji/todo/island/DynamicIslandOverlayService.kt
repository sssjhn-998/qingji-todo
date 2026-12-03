package com.qingji.todo.island

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import com.qingji.todo.R

/**
 * 灵动岛统一调度与回退服务：
 * - 优先检测 IslandAccessibilityService（TYPE_ACCESSIBILITY_OVERLAY，真正绘制在状态栏之上并包裹前置挖孔）
 * - 未开启无障碍置顶时，自动回退为 TYPE_APPLICATION_OVERLAY 悬浮在状态栏安全区下方 4dp
 */
class DynamicIslandOverlayService : Service(), LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private var controller: DynamicIslandHostController? = null

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISMISS) {
            controller?.dismiss()
            stopOverlayService()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val todoId = intent?.getLongExtra(EXTRA_TODO_ID, -1L) ?: -1L
        val title = intent?.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: "有一项待办已到期"
        val note = intent?.getStringExtra(EXTRA_NOTE).orEmpty()
        val dueMillis = intent?.getLongExtra(EXTRA_DUE_MILLIS, System.currentTimeMillis()) ?: System.currentTimeMillis()
        val preAlert = intent?.getBooleanExtra(EXTRA_IS_PRE_ALERT, false) ?: false

        promoteForeground(title, preAlert)

        if (controller == null) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            controller = DynamicIslandHostController(
                context = this,
                windowType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                wrapCameraHole = false,
                lifecycleOwner = this,
                savedStateOwner = this,
                onDismissed = { stopOverlayService() }
            )
        }

        controller?.showTask(
            todoId = todoId,
            title = title,
            note = note,
            dueMillis = dueMillis,
            isPreAlert = preAlert
        )
        return START_NOT_STICKY
    }

    private fun stopOverlayService() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        stopSelf()
    }

    private fun promoteForeground(title: String, isPreAlert: Boolean) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_todo)
            .setContentTitle(if (isPreAlert) "灵动岛临期倒计时中" else "灵动岛提醒中")
            .setContentText(title)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    FOREGROUND_NOTIF_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(FOREGROUND_NOTIF_ID, notification)
            }
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        controller?.destroy()
        controller = null
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "桌面灵动岛到时提示",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "qingji_dynamic_island_overlay"
        private const val FOREGROUND_NOTIF_ID = 9001
        private const val ACTION_DISMISS = "com.qingji.todo.ACTION_ISLAND_DISMISS"
        private const val EXTRA_TODO_ID = "extra_todo_id"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_NOTE = "extra_note"
        private const val EXTRA_DUE_MILLIS = "extra_due_millis"
        private const val EXTRA_IS_PRE_ALERT = "extra_is_pre_alert"

        fun showReminder(
            context: Context,
            todoId: Long,
            title: String,
            note: String,
            dueMillis: Long,
            isDemo: Boolean = false,
            isPreAlert: Boolean = false
        ): Boolean {
            val effectiveId = if (isDemo) -1L else todoId
            // 优先使用独立进程无障碍最高层级图层（TYPE_ACCESSIBILITY_OVERLAY）：真正绘制在状态栏之上并包裹前置镜头
            if (IslandAccessibilityService.isEnabled(context)) {
                IslandAccessibilityService.dispatchShowTask(
                    context = context,
                    todoId = effectiveId,
                    title = title,
                    note = note,
                    dueMillis = dueMillis,
                    isPreAlert = isPreAlert
                )
                return true
            }

            if (!Settings.canDrawOverlays(context)) return false
            val intent = Intent(context, DynamicIslandOverlayService::class.java).apply {
                putExtra(EXTRA_TODO_ID, effectiveId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_NOTE, note)
                putExtra(EXTRA_DUE_MILLIS, dueMillis)
                putExtra(EXTRA_IS_PRE_ALERT, isPreAlert)
            }
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun dismiss(context: Context) {
            IslandAccessibilityService.dispatchDismiss(context)
            try {
                context.startService(
                    Intent(context, DynamicIslandOverlayService::class.java).apply {
                        action = ACTION_DISMISS
                    }
                )
            } catch (_: Exception) {
            }
        }
    }
}
