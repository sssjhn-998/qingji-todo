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
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.qingji.todo.R
import com.qingji.todo.data.AppPreferences
import com.qingji.todo.data.TodoItem
import com.qingji.todo.island.IslandAccessibilityService
import com.qingji.todo.reminder.NotificationActionReceiver
import com.qingji.todo.reminder.ReminderScheduler
import com.qingji.todo.ui.MainActivity
import com.qingji.todo.ui.QuickAddActivity
import com.qingji.todo.util.DateTimeUtil

/**
 * 适配 vivo OriginOS 锁屏机制的「苹果风小组件卡片」管理器：
 * - 采用 RemoteViews 自定义小组件外观（标题栏 + 数量 + 逾期胶囊 + 右上角蓝色 + 按钮 + 最多 4 条独立可勾选圆圈待办）
 * - 使用独立 IMPORTANCE_HIGH 静音通道（无声无震动，同时确保 OriginOS 亮屏锁屏页直接完整展示，不被折叠隐藏）
 */
object LockScreenTodoManager {

    private const val LEGACY_CHANNEL_ID = "qingji_lockscreen_todo_board"
    private const val LEGACY_CHANNEL_V2 = "qingji_lockscreen_todo_v2"
    const val CHANNEL_ID = "qingji_lockscreen_todo_v3"
    private const val NOTIFICATION_ID = 9002

    private data class RowSlots(
        val rowId: Int,
        val dividerId: Int?,
        val checkId: Int,
        val titleId: Int,
        val timeId: Int
    )

    private val ROW_SLOTS = listOf(
        RowSlots(R.id.ls_row_1, null, R.id.ls_check_1, R.id.ls_title_1, R.id.ls_time_1),
        RowSlots(R.id.ls_row_2, R.id.ls_div_2, R.id.ls_check_2, R.id.ls_title_2, R.id.ls_time_2),
        RowSlots(R.id.ls_row_3, R.id.ls_div_3, R.id.ls_check_3, R.id.ls_title_3, R.id.ls_time_3),
        RowSlots(R.id.ls_row_4, R.id.ls_div_4, R.id.ls_check_4, R.id.ls_title_4, R.id.ls_time_4)
    )

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        try {
            if (nm.getNotificationChannel(LEGACY_CHANNEL_ID) != null) {
                nm.deleteNotificationChannel(LEGACY_CHANNEL_ID)
            }
            if (nm.getNotificationChannel(LEGACY_CHANNEL_V2) != null) {
                nm.deleteNotificationChannel(LEGACY_CHANNEL_V2)
            }
        } catch (_: Exception) {
        }

        if (nm.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "锁屏待办小组件卡片",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "以苹果风小组件卡片形式在 vivo 锁屏界面直接展示并逐条勾选待办（静音不打扰）"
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

        // 若无障碍顶层锁屏液态毛玻璃小组件已接管，且并非手动测试通知，则不再推送重复的锁屏通知条（避免锁屏下方出现多余「轻记待办 · 1个通知」）
        if (!forceRepush && IslandAccessibilityService.isEnabled(appContext)) {
            cancel(appContext)
            return true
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
            return postWidgetCard(appContext, emptyList(), forceRepush = true)
        }

        return postWidgetCard(appContext, pending, forceRepush = forceRepush)
    }

    private fun postWidgetCard(
        appContext: Context,
        pending: List<TodoItem>,
        forceRepush: Boolean
    ): Boolean {
        val now = System.currentTimeMillis()
        val overdueCount = pending.count { DateTimeUtil.isOverdue(it.dueAtMillis, false, now) }

        val openAppIntent = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID + 1,
            Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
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

        val redColor = ContextCompat.getColor(appContext, R.color.widget_preview_red)
        val subTextColor = ContextCompat.getColor(appContext, R.color.widget_preview_subtext)

        // 1. 紧凑态小组件卡片（锁屏折叠或通知较多时显示）
        val collapsedViews = RemoteViews(appContext.packageName, R.layout.lockscreen_widget_collapsed).apply {
            setOnClickPendingIntent(R.id.ls_collapsed_root, openAppIntent)
            setOnClickPendingIntent(R.id.ls_collapsed_add, quickAddIntent)
            setTextViewText(R.id.ls_collapsed_count, pending.size.toString())

            val topItem = pending.firstOrNull()
            if (topItem == null) {
                setImageViewResource(R.id.ls_collapsed_check, R.drawable.ic_widget_check_on)
                setTextViewText(R.id.ls_collapsed_title, "今日待办已清零，点击右侧 + 新建")
                setTextViewText(R.id.ls_collapsed_time, "锁屏小组件已就绪")
                setTextColor(R.id.ls_collapsed_time, subTextColor)
                setOnClickPendingIntent(R.id.ls_collapsed_check, openAppIntent)
            } else {
                val overdue = DateTimeUtil.isOverdue(topItem.dueAtMillis, false, now)
                setImageViewResource(
                    R.id.ls_collapsed_check,
                    if (overdue) R.drawable.ic_widget_check_overdue else R.drawable.ic_widget_check_off
                )
                setTextViewText(R.id.ls_collapsed_title, topItem.title)
                val timeLabel = topItem.dueAtMillis?.let { due ->
                    val formatted = DateTimeUtil.formatDueLabel(due, now)
                    if (overdue) "逾期 $formatted" else formatted
                } ?: if (pending.size > 1) "还有 ${pending.size - 1} 项" else "随时处理"
                setTextViewText(R.id.ls_collapsed_time, timeLabel)
                setTextColor(R.id.ls_collapsed_time, if (overdue) redColor else subTextColor)
                setOnClickPendingIntent(
                    R.id.ls_collapsed_check,
                    buildCompletePendingIntent(appContext, topItem.id, requestCode = NOTIFICATION_ID + 90)
                )
            }
        }

        // 2. 展开态完整苹果风小组件卡片（最多 4 条，每条圆圈可独立点击勾选完成）
        val expandedViews = RemoteViews(appContext.packageName, R.layout.lockscreen_widget_expanded).apply {
            setOnClickPendingIntent(R.id.ls_expanded_root, openAppIntent)
            setOnClickPendingIntent(R.id.ls_add_btn, quickAddIntent)
            setTextViewText(R.id.ls_header_count, pending.size.toString())

            if (overdueCount > 0) {
                setViewVisibility(R.id.ls_overdue_badge, View.VISIBLE)
                setTextViewText(R.id.ls_overdue_badge, "$overdueCount 项逾期")
            } else {
                setViewVisibility(R.id.ls_overdue_badge, View.GONE)
            }

            if (pending.isEmpty()) {
                setViewVisibility(R.id.ls_empty_text, View.VISIBLE)
                ROW_SLOTS.forEach { slot ->
                    setViewVisibility(slot.rowId, View.GONE)
                    slot.dividerId?.let { setViewVisibility(it, View.GONE) }
                }
                setViewVisibility(R.id.ls_more_footer, View.GONE)
            } else {
                setViewVisibility(R.id.ls_empty_text, View.GONE)
                val visibleItems = pending.take(ROW_SLOTS.size)
                ROW_SLOTS.forEachIndexed { idx, slot ->
                    val item = visibleItems.getOrNull(idx)
                    if (item == null) {
                        setViewVisibility(slot.rowId, View.GONE)
                        slot.dividerId?.let { setViewVisibility(it, View.GONE) }
                    } else {
                        setViewVisibility(slot.rowId, View.VISIBLE)
                        slot.dividerId?.let { setViewVisibility(it, View.VISIBLE) }

                        val overdue = DateTimeUtil.isOverdue(item.dueAtMillis, false, now)
                        setImageViewResource(
                            slot.checkId,
                            if (overdue) R.drawable.ic_widget_check_overdue else R.drawable.ic_widget_check_off
                        )
                        setTextViewText(slot.titleId, item.title)

                        val dueText = item.dueAtMillis?.let { due ->
                            val formatted = DateTimeUtil.formatDueLabel(due, now)
                            if (overdue) "逾期 $formatted" else formatted
                        }.orEmpty()
                        if (dueText.isBlank()) {
                            setViewVisibility(slot.timeId, View.GONE)
                        } else {
                            setViewVisibility(slot.timeId, View.VISIBLE)
                            setTextViewText(slot.timeId, dueText)
                            setTextColor(slot.timeId, if (overdue) redColor else subTextColor)
                        }

                        // 每条待办的圆圈独立绑定唯一 requestCode，防止 PendingIntent 互相覆盖
                        setOnClickPendingIntent(
                            slot.checkId,
                            buildCompletePendingIntent(
                                appContext,
                                item.id,
                                requestCode = NOTIFICATION_ID + 100 + idx
                            )
                        )
                    }
                }

                if (pending.size > ROW_SLOTS.size) {
                    setViewVisibility(R.id.ls_more_footer, View.VISIBLE)
                    setTextViewText(
                        R.id.ls_more_footer,
                        "还有 ${pending.size - ROW_SLOTS.size} 项待办 · 点击查看全部"
                    )
                } else {
                    setViewVisibility(R.id.ls_more_footer, View.GONE)
                }
            }
        }

        val fallbackTitle = if (pending.isEmpty()) {
            "提醒事项 · 当前已清零"
        } else if (overdueCount > 0) {
            "提醒事项 ${pending.size} · $overdueCount 项逾期"
        } else {
            "提醒事项 · 剩余 ${pending.size} 项"
        }
        val fallbackText = pending.firstOrNull()?.title ?: "点击右上角 + 快速新建待办"

        if (forceRepush) {
            cancel(appContext)
        }

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_todo)
            .setContentTitle(fallbackTitle)
            .setContentText(fallbackText)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(collapsedViews)
            .setCustomBigContentView(expandedViews)
            .setOngoing(false)
            .setAutoCancel(false)
            .setOnlyAlertOnce(!forceRepush)
            .setWhen(now)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent)
            .build()

        return try {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun buildCompletePendingIntent(
        context: Context,
        todoId: Long,
        requestCode: Int
    ): PendingIntent {
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_MARK_DONE
                putExtra(ReminderScheduler.EXTRA_TODO_ID, todoId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun cancel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID)
    }
}
