package com.qingji.todo.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "todos")
data class TodoItem(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val note: String = "",
    val dueAtMillis: Long? = null,
    val reminderEnabled: Boolean = false,
    val isCompleted: Boolean = false,
    val completedAtMillis: Long? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val repeatRule: String = RepeatRule.NONE.name,
    val category: String = TodoCategory.GENERAL.name,
    val subtasksJson: String = "[]",
    val syncToCalendar: Boolean = false,
    val calendarEventId: Long? = null,
    val systemAlarmAdded: Boolean = false,
    val imagePathsJson: String = "[]"
) {
    fun repeatEnum(): RepeatRule = RepeatRule.fromName(repeatRule)
    fun categoryEnum(): TodoCategory = TodoCategory.fromName(category)
    fun subtasks(): List<SubTask> = SubTaskCodec.decode(subtasksJson)
    fun imagePaths(): List<String> = ImagePathCodec.decode(imagePathsJson)
}
