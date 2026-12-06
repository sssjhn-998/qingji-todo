package com.qingji.todo.reminder

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.qingji.todo.data.RepeatRule
import com.qingji.todo.data.TodoItem
import java.util.TimeZone

data class CalendarAccountInfo(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String,
    val isPrimary: Boolean
)

data class CalendarBatchSyncResult(
    val syncedCount: Int,
    val alreadySyncedCount: Int,
    val failedCount: Int,
    val totalEligible: Int,
    val calendarName: String?
)

/**
 * 系统日历同步管理器（适配 Android CalendarContract 与 vivo OriginOS 本地/系统日历）
 *
 * 特性：
 * - 自动甄选可写主日历（优先 IS_PRIMARY=1、可见、vivo/本地账户，避开节假日/生日只读日历）
 * - 完整映射标题、备注与子任务清单、默认 30 分钟时长、0/10 分钟提前提醒、RRULE 重复规则
 * - 若事件已在系统日历中被用户手动删除，更新时自动容错重建，删除时不崩溃
 */
object CalendarSyncManager {

    private const val DEFAULT_DURATION_MILLIS = 30 * 60_000L
    private const val DEFAULT_DURATION_RFC2445 = "PT30M"

    fun hasCalendarPermissions(context: Context): Boolean {
        val readGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
        val writeGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
        return readGranted && writeGranted
    }

    /** 将轻记重复规则映射为标准 RFC 5545 RRULE */
    fun toRRule(repeatRule: RepeatRule): String? = when (repeatRule) {
        RepeatRule.NONE -> null
        RepeatRule.DAILY -> "FREQ=DAILY"
        RepeatRule.WEEKDAYS -> "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"
        RepeatRule.WEEKLY -> "FREQ=WEEKLY"
        RepeatRule.MONTHLY -> "FREQ=MONTHLY"
    }

    /** 构建写入系统日历的备注与子任务摘要 */
    fun buildEventDescription(item: TodoItem): String {
        val parts = mutableListOf<String>()
        val cleanNote = item.note.trim()
        if (cleanNote.isNotEmpty()) {
            parts.add(cleanNote)
        }
        val subtasks = item.subtasks()
        if (subtasks.isNotEmpty()) {
            val summary = subtasks.joinToString("\n") { sub ->
                val mark = if (sub.isDone) "☑" else "☐"
                "$mark ${sub.title}"
            }
            parts.add("子任务：\n$summary")
        }
        parts.add("— 来自「轻记待办」")
        return parts.joinToString("\n\n")
    }

    /** 查找设备上最优的可写主日历账户（兼容 vivo OriginOS 本地日历与各类云日历） */
    fun findBestWritableCalendar(context: Context): CalendarAccountInfo? {
        if (!hasCalendarPermissions(context)) return null
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.VISIBLE,
            CalendarContract.Calendars.IS_PRIMARY
        )
        val selection = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?"
        val selectionArgs = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())

        val candidates = mutableListOf<Pair<Int, CalendarAccountInfo>>()
        try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                null
            )?.use { cursor ->
                val idxId = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
                val idxDisplay = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                val idxAccName = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_NAME)
                val idxAccType = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_TYPE)
                val idxAccess = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)
                val idxVisible = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.VISIBLE)
                val idxPrimary = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.IS_PRIMARY)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idxId)
                    val displayName = cursor.getString(idxDisplay).orEmpty()
                    val accountName = cursor.getString(idxAccName).orEmpty()
                    val accountType = cursor.getString(idxAccType).orEmpty()
                    val accessLevel = cursor.getInt(idxAccess)
                    val visible = cursor.getInt(idxVisible) == 1
                    val isPrimary = cursor.getInt(idxPrimary) == 1

                    val combined = "$displayName $accountName $accountType".lowercase()
                    var score = 0
                    if (visible) score += 100
                    if (isPrimary) score += 60
                    if (accessLevel >= CalendarContract.Calendars.CAL_ACCESS_OWNER) score += 30
                    if (accountType == CalendarContract.ACCOUNT_TYPE_LOCAL ||
                        combined.contains("vivo") ||
                        combined.contains("local") ||
                        combined.contains("phone") ||
                        combined.contains("我的日历") ||
                        combined.contains("本地")
                    ) {
                        score += 25
                    }
                    if (combined.contains("holiday") ||
                        combined.contains("节假日") ||
                        combined.contains("birthday") ||
                        combined.contains("生日") ||
                        combined.contains("contact") ||
                        combined.contains("lunar") ||
                        combined.contains("农历") ||
                        combined.contains("weather") ||
                        combined.contains("subscribe")
                    ) {
                        score -= 120
                    }

                    candidates.add(
                        score to CalendarAccountInfo(
                            id = id,
                            displayName = displayName.ifBlank { accountName.ifBlank { "系统日历" } },
                            accountName = accountName,
                            accountType = accountType,
                            isPrimary = isPrimary
                        )
                    )
                }
            }
        } catch (_: Exception) {
            return null
        }

        return candidates.maxByOrNull { it.first }?.second
    }

    /** 判断指定日历事件是否仍然有效（未被用户在系统日历手动删除） */
    fun eventExists(context: Context, eventId: Long?): Boolean {
        if (eventId == null || eventId <= 0L || !hasCalendarPermissions(context)) return false
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.DELETED
        )
        return try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return false
                val deletedIdx = cursor.getColumnIndex(CalendarContract.Events.DELETED)
                val deleted = if (deletedIdx >= 0) cursor.getInt(deletedIdx) else 0
                deleted == 0
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * 创建或更新系统日历事件；返回生效的日历 eventId，失败或无权限返回 null
     */
    fun upsertEvent(context: Context, item: TodoItem): Long? {
        val startMillis = item.dueAtMillis ?: return null
        if (item.isCompleted || !hasCalendarPermissions(context)) return null

        val rrule = toRRule(item.repeatEnum())
        val description = buildEventDescription(item)
        val timeZoneId = TimeZone.getDefault().id

        // 若已有有效 eventId，优先原地更新
        val existingId = item.calendarEventId
        if (existingId != null && existingId > 0L && eventExists(context, existingId)) {
            val updateValues = buildEventContentValues(
                calendarId = null,
                title = item.title,
                description = description,
                startMillis = startMillis,
                rrule = rrule,
                timeZoneId = timeZoneId
            )
            try {
                val eventUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existingId)
                val updatedRows = context.contentResolver.update(eventUri, updateValues, null, null)
                if (updatedRows > 0) {
                    replaceEventReminders(context, existingId)
                    return existingId
                }
            } catch (_: Exception) {
                // 更新失败则降级为重新插入，确保同步链路健壮
            }
        }

        val calendar = findBestWritableCalendar(context) ?: return null
        val insertValues = buildEventContentValues(
            calendarId = calendar.id,
            title = item.title,
            description = description,
            startMillis = startMillis,
            rrule = rrule,
            timeZoneId = timeZoneId
        )

        return try {
            val insertedUri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, insertValues)
            val newEventId = insertedUri?.lastPathSegment?.toLongOrNull()
            if (newEventId != null && newEventId > 0L) {
                replaceEventReminders(context, newEventId)
                newEventId
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** 删除系统日历中对应事件（若已被用户在系统日历手动删除或无权限，静默容错不崩溃） */
    fun deleteEvent(context: Context, eventId: Long?): Boolean {
        if (eventId == null || eventId <= 0L || !hasCalendarPermissions(context)) return false
        return try {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            context.contentResolver.delete(uri, null, null) > 0
        } catch (_: Exception) {
            false
        }
    }

    private fun buildEventContentValues(
        calendarId: Long?,
        title: String,
        description: String,
        startMillis: Long,
        rrule: String?,
        timeZoneId: String
    ): ContentValues = ContentValues().apply {
        if (calendarId != null) {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
        }
        put(CalendarContract.Events.TITLE, title)
        put(CalendarContract.Events.DESCRIPTION, description)
        put(CalendarContract.Events.DTSTART, startMillis)
        put(CalendarContract.Events.EVENT_TIMEZONE, timeZoneId)
        put(CalendarContract.Events.HAS_ALARM, 1)
        if (rrule != null) {
            // RFC 5545 + Android CalendarProvider 规范：重复日程使用 DURATION 且置空 DTEND
            put(CalendarContract.Events.RRULE, rrule)
            put(CalendarContract.Events.DURATION, DEFAULT_DURATION_RFC2445)
            putNull(CalendarContract.Events.DTEND)
        } else {
            put(CalendarContract.Events.DTEND, startMillis + DEFAULT_DURATION_MILLIS)
            putNull(CalendarContract.Events.RRULE)
            putNull(CalendarContract.Events.DURATION)
        }
    }

    private fun replaceEventReminders(context: Context, eventId: Long) {
        try {
            context.contentResolver.delete(
                CalendarContract.Reminders.CONTENT_URI,
                "${CalendarContract.Reminders.EVENT_ID} = ?",
                arrayOf(eventId.toString())
            )
            listOf(0, 10).forEach { minutesBefore ->
                val reminderValues = ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, eventId)
                    put(CalendarContract.Reminders.MINUTES, minutesBefore)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                }
                context.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, reminderValues)
            }
        } catch (_: Exception) {
            // 部分精简 ROM 可能限制提醒写入，不影响主日程本身
        }
    }
}
