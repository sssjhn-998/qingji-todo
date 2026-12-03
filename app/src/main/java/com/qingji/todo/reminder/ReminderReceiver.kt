package com.qingji.todo.reminder

import android.Manifest
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.qingji.todo.R
import com.qingji.todo.TodoApplication
import com.qingji.todo.data.AppPreferences
import com.qingji.todo.island.DynamicIslandOverlayService
import com.qingji.todo.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val todoId = intent.getLongExtra(ReminderScheduler.EXTRA_TODO_ID, -1L)
        if (todoId <= 0L) return

        val fallbackTitle = intent.getStringExtra(ReminderScheduler.EXTRA_TODO_TITLE).orEmpty()
        val fallbackNote = intent.getStringExtra(ReminderScheduler.EXTRA_TODO_NOTE).orEmpty()
        val isPreAlert = intent.getBooleanExtra(ReminderScheduler.EXTRA_IS_PRE_ALERT, false)

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val appContext = context.applicationContext
                val app = appContext as TodoApplication
                val item = app.repository.getById(todoId)
                if (item != null && item.isCompleted) return@launch

                val title = item?.title ?: fallbackTitle.ifBlank { "待办提醒" }
                val note = item?.note ?: fallbackNote
                val dueMillis = item?.dueAtMillis ?: System.currentTimeMillis()

                // 临期前 10 分钟：仅在解锁桌面时悄然弹出紧凑倒计时灵动胶囊，不响铃不打扰
                if (isPreAlert) {
                    val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                    if (!km.isKeyguardLocked &&
                        AppPreferences.isDynamicIslandEnabled(appContext) &&
                        AppPreferences.isDynamicIslandPreAlertEnabled(appContext)
                    ) {
                        withContext(Dispatchers.Main) {
                            DynamicIslandOverlayService.showReminder(
                                context = appContext,
                                todoId = todoId,
                                title = title,
                                note = note,
                                dueMillis = dueMillis,
                                isDemo = false,
                                isPreAlert = true
                            )
                        }
                    }
                    return@launch
                }

                // 正式到期：弹出高优先级通知 + 主线程拉起展开式灵动岛 + 刷新桌面/锁屏
                showNotification(appContext, todoId, title, note)

                if (AppPreferences.isDynamicIslandEnabled(appContext)) {
                    withContext(Dispatchers.Main) {
                        DynamicIslandOverlayService.showReminder(
                            context = appContext,
                            todoId = todoId,
                            title = title,
                            note = note,
                            dueMillis = dueMillis,
                            isDemo = false,
                            isPreAlert = false
                        )
                    }
                }

                app.repository.syncExternalSurfaces()
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun showNotification(context: Context, todoId: Long, title: String, note: String) {
        ReminderScheduler.ensureNotificationChannel(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val notifId = ReminderScheduler.notificationIdFor(todoId)

        val openIntent = PendingIntent.getActivity(
            context,
            notifId + 10_000,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_EDIT_TODO_ID, todoId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val doneIntent = PendingIntent.getBroadcast(
            context,
            notifId + 20_000,
            Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_MARK_DONE
                putExtra(ReminderScheduler.EXTRA_TODO_ID, todoId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = PendingIntent.getBroadcast(
            context,
            notifId + 30_000,
            Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_SNOOZE_15M
                putExtra(ReminderScheduler.EXTRA_TODO_ID, todoId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = note.ifBlank { "点击查看详情，或直接勾选完成" }

        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_todo)
            .setContentTitle(title)
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(openIntent)
            .addAction(0, "已完成", doneIntent)
            .addAction(0, "推迟15分钟", snoozeIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        } catch (_: SecurityException) {
        }
    }
}
