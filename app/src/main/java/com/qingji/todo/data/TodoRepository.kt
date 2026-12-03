package com.qingji.todo.data

import android.content.Context
import com.qingji.todo.lockscreen.LockScreenTodoManager
import com.qingji.todo.reminder.ReminderScheduler
import com.qingji.todo.util.DateTimeUtil
import com.qingji.todo.widget.WidgetUpdater
import kotlinx.coroutines.flow.Flow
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
        subtasks: List<SubTask> = emptyList()
    ): Long {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return -1L

        val effectiveReminder = reminderEnabled && dueAtMillis != null
        val effectiveRepeat = if (dueAtMillis != null) repeatRule else RepeatRule.NONE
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
            subtasksJson = SubTaskCodec.encode(subtasks)
        )
        val newId = dao.insert(item)
        val saved = item.copy(id = newId)
        syncReminder(saved)
        syncExternalSurfaces()
        return newId
    }

    suspend fun updateTodo(item: TodoItem) {
        val cleanTitle = item.title.trim()
        if (cleanTitle.isEmpty()) return

        val normalized = item.copy(
            title = cleanTitle,
            note = item.note.trim(),
            reminderEnabled = item.reminderEnabled && item.dueAtMillis != null,
            repeatRule = if (item.dueAtMillis != null) item.repeatRule else RepeatRule.NONE.name
        )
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
            // 重复任务滚动到下一周期时自动重置子任务状态
            val resetSubs = existing.subtasks().map { it.copy(isDone = false) }
            val rolled = existing.copy(
                dueAtMillis = nextDue,
                isCompleted = false,
                completedAtMillis = null,
                subtasksJson = SubTaskCodec.encode(resetSubs)
            )
            dao.update(rolled)
            ReminderScheduler.dismissNotification(context, existing.id)
            syncReminder(rolled)
            syncExternalSurfaces()
            return
        }

        val updated = existing.copy(
            isCompleted = newCompleted,
            completedAtMillis = if (newCompleted) System.currentTimeMillis() else null
        )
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
        val updated = existing.copy(
            isCompleted = false,
            completedAtMillis = null,
            dueAtMillis = newDue,
            reminderEnabled = true
        )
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
        dao.update(existing.copy(subtasksJson = SubTaskCodec.encode(updatedSubs)))
        syncExternalSurfaces()
    }

    suspend fun markCompleted(id: Long) {
        val existing = dao.getById(id) ?: return
        if (!existing.isCompleted) {
            toggleComplete(id)
        } else {
            ReminderScheduler.cancel(context, id)
            ReminderScheduler.dismissNotification(context, id)
            syncExternalSurfaces()
        }
    }

    suspend fun snoozeReminder(id: Long, minutes: Int = 15) {
        val existing = dao.getById(id) ?: return
        val newDue = System.currentTimeMillis() + minutes * 60_000L
        val updated = existing.copy(
            isCompleted = false,
            completedAtMillis = null,
            dueAtMillis = newDue,
            reminderEnabled = true
        )
        dao.update(updated)
        ReminderScheduler.dismissNotification(context, id)
        ReminderScheduler.schedule(context, updated)
        syncExternalSurfaces()
    }

    suspend fun deleteTodo(item: TodoItem) {
        dao.deleteById(item.id)
        ReminderScheduler.cancel(context, item.id)
        ReminderScheduler.dismissNotification(context, item.id)
        syncExternalSurfaces()
    }

    suspend fun restoreTodo(item: TodoItem) {
        val id = dao.insert(item)
        val restored = item.copy(id = id)
        syncReminder(restored)
        syncExternalSurfaces()
    }

    suspend fun clearCompleted() {
        val all = dao.getAllSync()
        all.filter { it.isCompleted }.forEach {
            ReminderScheduler.cancel(context, it.id)
            ReminderScheduler.dismissNotification(context, it.id)
        }
        dao.deleteCompleted()
        syncExternalSurfaces()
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

    private fun syncReminder(item: TodoItem) {
        val due = item.dueAtMillis
        if (!item.isCompleted && item.reminderEnabled && due != null && due > System.currentTimeMillis()) {
            ReminderScheduler.schedule(context, item)
        } else {
            ReminderScheduler.cancel(context, item.id)
        }
    }
}
