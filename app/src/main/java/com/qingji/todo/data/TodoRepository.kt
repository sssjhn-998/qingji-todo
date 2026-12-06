package com.qingji.todo.data

import android.content.Context
import com.qingji.todo.lockscreen.LockScreenTodoManager
import com.qingji.todo.reminder.CalendarBatchSyncResult
import com.qingji.todo.reminder.CalendarSyncManager
import com.qingji.todo.reminder.ReminderScheduler
import com.qingji.todo.util.DateTimeUtil
import com.qingji.todo.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

class TodoRepository(
    private val context: Context,
    private val dao: TodoDao
) {
    val todosFlow: Flow<List<TodoItem>> = dao.observeAll()

    suspend fun getAllSync(): List<TodoItem> = dao.getAllSync()

    suspend fun getById(id: Long): TodoItem? = dao.getById(id)

    suspend fun addTodo(
        title: String,
        note: String = "",
        dueAtMillis: Long? = null,
        reminderEnabled: Boolean = false,
        repeatRule: RepeatRule = RepeatRule.NONE,
        category: TodoCategory = TodoCategory.GENERAL,
        subtasks: List<SubTask> = emptyList(),
        syncToCalendar: Boolean = false,
        systemAlarmAdded: Boolean = false
    ): Long {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return -1L

        val effectiveReminder = reminderEnabled && dueAtMillis != null
        val effectiveRepeat = if (dueAtMillis != null) repeatRule else RepeatRule.NONE
        val effectiveCalendarSync = syncToCalendar && dueAtMillis != null
        val effectiveSystemAlarm = systemAlarmAdded && dueAtMillis != null
        val item = TodoItem(
            title = cleanTitle,
            note = note.trim(),
            dueAtMillis = dueAtMillis,
            reminderEnabled = effectiveReminder,
            isCompleted = false,
            completedAtMillis = null,
            createdAtMillis = System.currentTimeMillis(),
            repeatRule = effectiveRepeat.name,
            category = category.name,
            subtasksJson = SubTaskCodec.encode(subtasks),
            syncToCalendar = effectiveCalendarSync,
            calendarEventId = null,
            systemAlarmAdded = effectiveSystemAlarm
        )
        val newId = dao.insert(item)
        var saved = item.copy(id = newId)
        if (effectiveCalendarSync) {
            val eventId = withContext(Dispatchers.IO) {
                CalendarSyncManager.upsertEvent(context, saved)
            }
            if (eventId != null) {
                saved = saved.copy(calendarEventId = eventId)
                dao.update(saved)
            }
        }
        syncReminder(saved)
        syncExternalSurfaces()
        return newId
    }

    suspend fun updateTodo(item: TodoItem) {
        val cleanTitle = item.title.trim()
        if (cleanTitle.isEmpty()) return

        val previous = dao.getById(item.id)
        val oldEventId = item.calendarEventId ?: previous?.calendarEventId
        val hasDue = item.dueAtMillis != null
        val effectiveSync = item.syncToCalendar && hasDue

        var normalized = item.copy(
            title = cleanTitle,
            note = item.note.trim(),
            reminderEnabled = item.reminderEnabled && hasDue,
            repeatRule = if (hasDue) item.repeatRule else RepeatRule.NONE.name,
            syncToCalendar = effectiveSync,
            calendarEventId = oldEventId,
            systemAlarmAdded = item.systemAlarmAdded && hasDue
        )

        normalized = syncCalendarForItem(normalized, oldEventId)
        dao.update(normalized)
        syncReminder(normalized)
        syncExternalSurfaces()
    }

    suspend fun toggleComplete(id: Long) {
        val existing = dao.getById(id) ?: return
        val newCompleted = !existing.isCompleted

        val repeat = existing.repeatEnum()
        if (newCompleted && repeat != RepeatRule.NONE && existing.dueAtMillis != null) {
            val nextDue = repeat.nextOccurrence(existing.dueAtMillis)
            // 重复任务滚动到下一周期时自动重置子任务状态，并同步更新日历时间
            val resetSubs = existing.subtasks().map { it.copy(isDone = false) }
            var rolled = existing.copy(
                dueAtMillis = nextDue,
                isCompleted = false,
                completedAtMillis = null,
                subtasksJson = SubTaskCodec.encode(resetSubs)
            )
            rolled = syncCalendarForItem(rolled, existing.calendarEventId)
            dao.update(rolled)
            ReminderScheduler.dismissNotification(context, existing.id)
            syncReminder(rolled)
            syncExternalSurfaces()
            return
        }

        var updated = existing.copy(
            isCompleted = newCompleted,
            completedAtMillis = if (newCompleted) System.currentTimeMillis() else null
        )
        updated = syncCalendarForItem(updated, existing.calendarEventId)
        dao.update(updated)
        if (newCompleted) {
            ReminderScheduler.cancel(context, updated.id)
            ReminderScheduler.dismissNotification(context, updated.id)
        } else {
            syncReminder(updated)
        }
        syncExternalSurfaces()
    }

    /** 右滑手势顺延 1 天（未设时间则设为明早 09:00） */
    suspend fun postponeOneDay(id: Long): Long? {
        val existing = dao.getById(id) ?: return null
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val newDue = if (existing.dueAtMillis != null) {
            val base = maxOf(existing.dueAtMillis, now)
            Instant.ofEpochMilli(base).atZone(zone).plusDays(1).toInstant().toEpochMilli()
        } else {
            DateTimeUtil.tomorrowAt(9, 0)
        }
        var updated = existing.copy(
            isCompleted = false,
            completedAtMillis = null,
            dueAtMillis = newDue,
            reminderEnabled = true
        )
        updated = syncCalendarForItem(updated, existing.calendarEventId)
        dao.update(updated)
        ReminderScheduler.dismissNotification(context, id)
        syncReminder(updated)
        syncExternalSurfaces()
        return newDue
    }

    suspend fun toggleSubTask(todoId: Long, subTaskId: String) {
        val existing = dao.getById(todoId) ?: return
        val updatedSubs = existing.subtasks().map { sub ->
            if (sub.id == subTaskId) sub.copy(isDone = !sub.isDone) else sub
        }
        var updated = existing.copy(subtasksJson = SubTaskCodec.encode(updatedSubs))
        if (updated.syncToCalendar && !updated.isCompleted && updated.dueAtMillis != null) {
            updated = syncCalendarForItem(updated, existing.calendarEventId)
        }
        dao.update(updated)
        syncExternalSurfaces()
    }

    suspend fun markCompleted(id: Long) {
        val existing = dao.getById(id) ?: return
        if (!existing.isCompleted) {
            toggleComplete(id)
        } else {
            ReminderScheduler.cancel(context, id)
            ReminderScheduler.dismissNotification(context, id)
            if (existing.calendarEventId != null) {
                withContext(Dispatchers.IO) {
                    CalendarSyncManager.deleteEvent(context, existing.calendarEventId)
                }
                dao.update(existing.copy(calendarEventId = null))
            }
            syncExternalSurfaces()
        }
    }

    suspend fun snoozeReminder(id: Long, minutes: Int = 15) {
        val existing = dao.getById(id) ?: return
        val newDue = System.currentTimeMillis() + minutes * 60_000L
        var updated = existing.copy(
            isCompleted = false,
            completedAtMillis = null,
            dueAtMillis = newDue,
            reminderEnabled = true
        )
        updated = syncCalendarForItem(updated, existing.calendarEventId)
        dao.update(updated)
        ReminderScheduler.dismissNotification(context, id)
        ReminderScheduler.schedule(context, updated)
        syncExternalSurfaces()
    }

    suspend fun deleteTodo(item: TodoItem) {
        val latest = dao.getById(item.id)
        val eventIdToDelete = latest?.calendarEventId ?: item.calendarEventId
        dao.deleteById(item.id)
        ReminderScheduler.cancel(context, item.id)
        ReminderScheduler.dismissNotification(context, item.id)
        if (eventIdToDelete != null) {
            withContext(Dispatchers.IO) {
                CalendarSyncManager.deleteEvent(context, eventIdToDelete)
            }
        }
        syncExternalSurfaces()
    }

    suspend fun restoreTodo(item: TodoItem) {
        val cleanItem = item.copy(calendarEventId = null)
        val id = dao.insert(cleanItem)
        var restored = cleanItem.copy(id = id)
        if (!restored.isCompleted && restored.syncToCalendar && restored.dueAtMillis != null) {
            val eventId = withContext(Dispatchers.IO) {
                CalendarSyncManager.upsertEvent(context, restored)
            }
            if (eventId != null) {
                restored = restored.copy(calendarEventId = eventId)
                dao.update(restored)
            }
        }
        syncReminder(restored)
        syncExternalSurfaces()
    }

    suspend fun clearCompleted() {
        val all = dao.getAllSync()
        val completed = all.filter { it.isCompleted }
        completed.forEach {
            ReminderScheduler.cancel(context, it.id)
            ReminderScheduler.dismissNotification(context, it.id)
            if (it.calendarEventId != null) {
                withContext(Dispatchers.IO) {
                    CalendarSyncManager.deleteEvent(context, it.calendarEventId)
                }
            }
        }
        dao.deleteCompleted()
        syncExternalSurfaces()
    }

    /** 一键将所有未完成且有截止时间的待办同步至系统日历（自动跳过已存在事件避免重复写入） */
    suspend fun syncAllPendingTodosToCalendar(): CalendarBatchSyncResult = withContext(Dispatchers.IO) {
        val calendar = CalendarSyncManager.findBestWritableCalendar(context)
        val eligible = dao.getAllSync().filter { !it.isCompleted && it.dueAtMillis != null }
        if (calendar == null) {
            return@withContext CalendarBatchSyncResult(
                syncedCount = 0,
                alreadySyncedCount = 0,
                failedCount = eligible.size,
                totalEligible = eligible.size,
                calendarName = null
            )
        }

        var synced = 0
        var alreadySynced = 0
        var failed = 0

        eligible.forEach { item ->
            val exists = item.calendarEventId != null && CalendarSyncManager.eventExists(context, item.calendarEventId)
            val targetItem = item.copy(syncToCalendar = true)
            val eventId = CalendarSyncManager.upsertEvent(context, targetItem)
            if (eventId != null) {
                dao.update(targetItem.copy(calendarEventId = eventId))
                if (exists && eventId == item.calendarEventId) {
                    alreadySynced++
                } else {
                    synced++
                }
            } else {
                failed++
            }
        }

        CalendarBatchSyncResult(
            syncedCount = synced,
            alreadySyncedCount = alreadySynced,
            failedCount = failed,
            totalEligible = eligible.size,
            calendarName = calendar.displayName
        )
    }

    suspend fun syncExternalSurfaces() {
        val all = dao.getAllSync()
        LockScreenTodoManager.refresh(context, all)
        WidgetUpdater.refreshAll(context)
    }

    suspend fun rescheduleAllPendingReminders() {
        val items = dao.getPendingWithReminders()
        val now = System.currentTimeMillis()
        items.forEach { item ->
            val due = item.dueAtMillis ?: return@forEach
            if (due > now) {
                ReminderScheduler.schedule(context, item)
            }
        }
        syncExternalSurfaces()
    }

    private suspend fun syncCalendarForItem(item: TodoItem, previousEventId: Long?): TodoItem {
        val shouldHaveEvent = !item.isCompleted && item.syncToCalendar && item.dueAtMillis != null
        return withContext(Dispatchers.IO) {
            if (shouldHaveEvent) {
                val syncedId = CalendarSyncManager.upsertEvent(
                    context,
                    item.copy(calendarEventId = previousEventId ?: item.calendarEventId)
                )
                item.copy(calendarEventId = syncedId ?: previousEventId)
            } else {
                val idToRemove = previousEventId ?: item.calendarEventId
                if (idToRemove != null) {
                    CalendarSyncManager.deleteEvent(context, idToRemove)
                }
                item.copy(calendarEventId = null)
            }
        }
    }

    private fun syncReminder(item: TodoItem) {
        val due = item.dueAtMillis
        if (!item.isCompleted && item.reminderEnabled && due != null && due > System.currentTimeMillis()) {
            ReminderScheduler.schedule(context, item)
        } else {
            ReminderScheduler.cancel(context, item.id)
        }
    }
}
