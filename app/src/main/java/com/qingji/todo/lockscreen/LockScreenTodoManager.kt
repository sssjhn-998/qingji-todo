package com.qingji.todo.lockscreen

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.qingji.todo.R
import com.qingji.todo.data.AppPreferences
import com.qingji.todo.data.TodoItem
import com.qingji.todo.reminder.NotificationActionReceiver
import com.qingji.todo.reminder.ReminderScheduler
import com.qingji.todo.ui.MainActivity
import com.qingji.todo.ui.QuickAddActivity
import com.qingji.todo.util.DateTimeUtil

/**
 * 适配 vivo OriginOS 锁屏机制的待办清单卡片管理器：
 * - 使用独立 IMPORTANCE_HIGH 静音通道（无声无震动，但不会被 OriginOS 折叠或隐藏出锁屏）
 * - 采用 CATEGORY_REMINDER + VISIBILITY_PUBLIC + 非强制常驻，确保亮屏锁屏页直接展示待办列表
 */
object LockScreenTodoManager {

    private const val LEGACY_CHANNEL_ID = "qingji_lockscreen_todo_board"
    const val CHANNEL_ID = "qingji_lockscreen_todo_v2"
    private const val NOTIFICATION_ID = 9002

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // 清理旧版低优先级通道，避免 OriginOS 沿用折叠隐藏策略
        try {
            if (nm.getNotificationChannel(LEGACY_CHANNEL_ID) != null) {
                nm.deleteNotificationChannel(LEGACY_CHANNEL_ID)
            }
        } catch (_: Exception) {
        }

        if (nm.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "锁屏待办清单卡片",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "在 vivo 锁屏界面直接展示今日未完成待办清单（静音不打扰）"
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
    }

    fun isChannelReady(context: Context): Boolean {
        ensureChannel(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = nm.getNotificationChannel(CHANNEL_ID) ?: return false
        return ch.importance >= NotificationManager.IMPORTANCE_DEFAULT &&
            ch.lockscreenVisibility != Notification.VISIBILITY_SECRET
    }

    fun refresh(context: Context, allItems: List<TodoItem>, forceRepush: Boolean = false): Boolean {
        val appContext = context.applicationContext
        ensureChannel(appContext)

        if (!AppPreferences.isLockScreenTodoEnabled(appContext)) {
            cancel(appContext)
            return false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }

        val pending = allItems.filter { !it.isCompleted }
        if (pending.isEmpty()) {
            if (!forceRepush) {
                cancel(appContext)
                return false
            }
            // 用户手动点击“测试锁屏显示”但当前没有待办时，仍推一条状态卡片方便验证锁屏可见性
            return postEmptyVerificationCard(appContext)
        }

        val now = System.currentTimeMillis()
        val overdueCount = pending.count { DateTimeUtil.isOverdue(it.dueAtMillis, false, now) }
        val topItem = pending.first()

        val headerTitle = if (overdueCount > 0) {
            "今日待办 · 剩余 ${pending.size} 项（$overdueCount 项逾期）"
        } else {
            "今日待办 · 剩余 ${pending.size} 项"
        }

        val inboxStyle = NotificationCompat.InboxStyle()
            .setBigContentTitle(headerTitle)
            .setSummaryText("轻记待办 · 锁屏清单")

        pending.take(5).forEach { item ->
            val timeTag = item.dueAtMillis?.let { due ->
                val label = DateTimeUtil.formatDueLabel(due, now)
                if (DateTimeUtil.isOverdue(due, false, now)) " · 逾期 $label" else " · $label"
            }.orEmpty()
            inboxStyle.addLine("○ ${item.title}$timeTag")
        }
        if (pending.size > 5) {
            inboxStyle.addLine("… 还有 ${pending.size - 5} 项待办")
        }

        val openAppIntent = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID + 1,
            Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val completeTopIntent = PendingIntent.getBroadcast(
            appContext,
            NOTIFICATION_ID + 2,
            Intent(appContext, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_MARK_DONE
                putExtra(ReminderScheduler.EXTRA_TODO_ID, topItem.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val quickAddIntent = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID + 3,
            Intent(appContext, QuickAddActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val summaryLine = "○ ${topItem.title}" + (topItem.dueAtMillis?.let {
            " · ${DateTimeUtil.formatDueLabel(it, now)}"
        }.orEmpty())

        if (forceRepush) {
            cancel(appContext)
        }

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_todo)
            .setContentTitle(headerTitle)
            .setContentText(summaryLine)
            .setStyle(inboxStyle)
            .setOngoing(false)
            .setAutoCancel(false)
            .setOnlyAlertOnce(!forceRepush)
            .setSilent(true)
            .setWhen(now)
            .setShowWhen(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent)
            .addAction(0, "完成首条", completeTopIntent)
            .addAction(0, "快速新建", quickAddIntent)
            .build()

        return try {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun postEmptyVerificationCard(context: Context): Boolean {
        val openAppIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID + 1,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_todo)
            .setContentTitle("轻记待办 · 锁屏清单已就绪")
            .setContentText("当前所有待办已清零，新建待办后将自动同步显示在锁屏界面")
            .setOngoing(false)
            .setAutoCancel(false)
            .setSilent(true)
            .setWhen(System.currentTimeMillis())
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun cancel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID)
    }
}
