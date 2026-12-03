package com.qingji.todo.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.qingji.todo.TodoApplication
import com.qingji.todo.lockscreen.LockScreenWakeService
import com.qingji.todo.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootRescheduleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as TodoApplication
                app.repository.rescheduleAllPendingReminders()
                WidgetUpdater.refreshAll(context.applicationContext)
                LockScreenWakeService.syncState(context.applicationContext)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
