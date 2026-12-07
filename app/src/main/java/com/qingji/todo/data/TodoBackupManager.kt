package com.qingji.todo.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 本地待办 JSON 一键备份与恢复（换机、重装无损迁移）
 */
object TodoBackupManager {

    private const val BACKUP_SCHEMA_VERSION = 5

    suspend fun exportToUri(context: Context, uri: Uri, items: List<TodoItem>): Result<Int> =
        withContext(Dispatchers.IO) {
            try {
                val root = JSONObject().apply {
                    put("app", "QingJiTodo")
                    put("schemaVersion", BACKUP_SCHEMA_VERSION)
                    put("exportedAtMillis", System.currentTimeMillis())
                    val arr = JSONArray()
                    items.forEach { item ->
                        arr.put(
                            JSONObject().apply {
                                put("title", item.title)
                                put("note", item.note)
                                if (item.dueAtMillis != null) put("dueAtMillis", item.dueAtMillis)
                                put("reminderEnabled", item.reminderEnabled)
                                put("isCompleted", item.isCompleted)
                                if (item.completedAtMillis != null) put("completedAtMillis", item.completedAtMillis)
                                put("createdAtMillis", item.createdAtMillis)
                                put("repeatRule", item.repeatRule)
                                put("category", item.category)
                                put("subtasksJson", item.subtasksJson)
                                put("syncToCalendar", item.syncToCalendar)
                                put("systemAlarmAdded", item.systemAlarmAdded)
                                put("imagePathsJson", item.imagePathsJson)
                            }
                        )
                    }
                    put("todos", arr)
                }

                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(root.toString(2).toByteArray(Charsets.UTF_8))
                    out.flush()
                } ?: return@withContext Result.failure(IllegalStateException("无法写入目标备份文件"))

                Result.success(items.size)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun importFromUri(context: Context, uri: Uri, repository: TodoRepository): Result<Int> =
        withContext(Dispatchers.IO) {
            try {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    ?: return@withContext Result.failure(IllegalStateException("无法读取所选备份文件"))

                val root = JSONObject(raw)
                val arr = root.optJSONArray("todos")
                    ?: return@withContext Result.failure(IllegalArgumentException("备份文件格式无效：缺少 todos 列表"))

                val existingKeys = repository.getAllSync()
                    .map { "${it.title}|${it.createdAtMillis}" }
                    .toMutableSet()

                var imported = 0
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val title = obj.optString("title").trim()
                    if (title.isEmpty()) continue
                    val created = obj.optLong("createdAtMillis", System.currentTimeMillis())
                    val dedupKey = "$title|$created"
                    if (dedupKey in existingKeys) continue
                    existingKeys.add(dedupKey)

                    val due = if (obj.has("dueAtMillis") && !obj.isNull("dueAtMillis")) {
                        obj.optLong("dueAtMillis")
                    } else null
                    val completedAt = if (obj.has("completedAtMillis") && !obj.isNull("completedAtMillis")) {
                        obj.optLong("completedAtMillis")
                    } else null

                    repository.restoreTodo(
                        TodoItem(
                            id = 0L,
                            title = title,
                            note = obj.optString("note", ""),
                            dueAtMillis = due,
                            reminderEnabled = obj.optBoolean("reminderEnabled", false) && due != null,
                            isCompleted = obj.optBoolean("isCompleted", false),
                            completedAtMillis = completedAt,
                            createdAtMillis = created,
                            repeatRule = RepeatRule.fromName(obj.optString("repeatRule")).name,
                            category = TodoCategory.fromName(obj.optString("category")).name,
                            subtasksJson = obj.optString("subtasksJson", "[]"),
                            syncToCalendar = obj.optBoolean("syncToCalendar", false) && due != null,
                            calendarEventId = null,
                            systemAlarmAdded = obj.optBoolean("systemAlarmAdded", false) && due != null,
                            imagePathsJson = obj.optString("imagePathsJson", "[]")
                        )
                    )
                    imported++
                }
                repository.rescheduleAllPendingReminders()
                Result.success(imported)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
