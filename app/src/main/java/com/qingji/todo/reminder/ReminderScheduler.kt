package com.qingji.todo.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import com.qingji.todo.data.AppPreferences
import com.qingji.todo.data.TodoItem
import com.qingji.todo.ui.MainActivity

object ReminderScheduler {

    const val CHANNEL_ID = "qingji_todo_reminders"
    const val EXTRA_TODO_ID = "extra_todo_id"
    const val EXTRA_TODO_TITLE = "extra_todo_title"
    const val EXTRA_TODO_NOTE = "extra_todo_note"
    const val EXTRA_IS_PRE_ALERT = "extra_is_pre_alert"

    private const val PRE_ALERT_LEAD_MILLIS = 10 * 60_000L

    fun ensureNotificationChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val existing = nm.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttr = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val channel = NotificationChannel(
            CHANNEL_ID,
            "待办准时提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "待办事项到期提醒，支持通知栏直接完成或推迟"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 220, 120, 220)
            setSound(soundUri, audioAttr)
            setShowBadge(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun schedule(context: Context, item: TodoItem) {
        val triggerAt = item.dueAtMillis ?: return
        if (!item.reminderEnabled || item.isCompleted) {
            cancel(context, item.id)
            return
        }
        val now = System.currentTimeMillis()
        if (triggerAt <= now) return

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val alarmIntent = buildAlarmPendingIntent(context, item.id, item.title, item.note, isPreAlert = false)

        try {
            if (canScheduleExactAlarms(context)) {
                val showIntent = PendingIntent.getActivity(
                    context,
                    requestCodeFor(item.id) + 100_000,
                    Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        putExtra(EXTRA_TODO_ID, item.id)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, showIntent), alarmIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, alarmIntent)
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, alarmIntent)
        }

        // 若开启灵动岛临期 10 分钟倒计时且距离到期超过 10 分钟，额外预约临期提醒
        val preAlertTime = triggerAt - PRE_ALERT_LEAD_MILLIS
        val preIntent = buildAlarmPendingIntent(context, item.id, item.title, item.note, isPreAlert = true)
        if (AppPreferences.isDynamicIslandPreAlertEnabled(context) && preAlertTime > now + 30_000L) {
            try {
                if (canScheduleExactAlarms(context)) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, preAlertTime, preIntent)
                } else {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, preAlertTime, preIntent)
                }
            } catch (_: SecurityException) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, preAlertTime, preIntent)
            }
        } else {
            alarmManager.cancel(preIntent)
        }
    }

    fun cancel(context: Context, todoId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val mainPending = buildAlarmPendingIntent(context, todoId, "", "", isPreAlert = false)
        alarmManager.cancel(mainPending)
        mainPending.cancel()

        val prePending = buildAlarmPendingIntent(context, todoId, "", "", isPreAlert = true)
        alarmManager.cancel(prePending)
        prePending.cancel()
    }

    fun dismissNotification(context: Context, todoId: Long) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(notificationIdFor(todoId))
    }

    fun notificationIdFor(todoId: Long): Int = (todoId % Int.MAX_VALUE).toInt().let {
        if (it == 0) 1 else kotlin.math.abs(it)
    }

    private fun requestCodeFor(todoId: Long): Int = notificationIdFor(todoId)

    private fun buildAlarmPendingIntent(
        context: Context,
        todoId: Long,
        title: String,
        note: String,
        isPreAlert: Boolean
    ): PendingIntent {
        val suffix = if (isPreAlert) "PRE_$todoId" else "$todoId"
        val reqCode = if (isPreAlert) requestCodeFor(todoId) + 500_000 else requestCodeFor(todoId)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = "com.qingji.todo.ACTION_REMINDER_$suffix"
            putExtra(EXTRA_TODO_ID, todoId)
            putExtra(EXTRA_TODO_TITLE, title)
            putExtra(EXTRA_TODO_NOTE, note)
            putExtra(EXTRA_IS_PRE_ALERT, isPreAlert)
        }
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
