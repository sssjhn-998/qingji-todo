package com.qingji.todo.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.qingji.todo.TodoApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val todoId = intent.getLongExtra(ReminderScheduler.EXTRA_TODO_ID, -1L)
        if (todoId <= 0L) return

        val action = intent.action ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as TodoApplication
                when (action) {
                    ACTION_MARK_DONE -> app.repository.markCompleted(todoId)
                    ACTION_SNOOZE_15M -> app.repository.snoozeReminder(todoId, 15)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_MARK_DONE = "com.qingji.todo.ACTION_NOTIFICATION_DONE"
        const val ACTION_SNOOZE_15M = "com.qingji.todo.ACTION_NOTIFICATION_SNOOZE_15M"
    }
}
