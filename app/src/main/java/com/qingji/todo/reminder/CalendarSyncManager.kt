package com.qingji.todo.reminder

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.qingji.todo.data.AppPreferences
import com.qingji.todo.data.RepeatRule
import com.qingji.todo.data.TodoItem
import java.util.TimeZone

data class CalendarAccountInfo(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String,
    val isPrimary: Boolean,
    val visible: Boolean = true,
    val syncEvents: Boolean = true,
    val accessLevel: Int = CalendarContract.Calendars.CAL_ACCESS_OWNER
) {
    val labelWithAccount: String
        get() = when {
            accountName.isBlank() || accountName.equals(displayName, ignoreCase = true) -> displayName
            else -> "$displayName ($accountName)"
        }
}

data class CalendarSyncOutcome(
    val succeeded: Boolean,
    val eventId: Long? = null,
    val calendarName: String? = null,
    val errorMessage: String? = null
)

data class CalendarBatchSyncResult(
    val syncedCount: Int,
    val alreadySyncedCount: Int,
    val failedCount: Int,
    val totalEligible: Int,
    val calendarName: String?,
    val firstError: String? = null
)

/**
 * 系统日历同步管理器（深度适配 Android CalendarContract 与 vivo OriginOS 系统日历）
 *
 * 关键兼容性设计：
 * 1. 插入日程严格区分单次（仅写 DTEND，绝不带 DURATION/RRULE 键）与重复（仅写 RRULE + DURATION，绝不带 DTEND 键），
 *    避免 vivo/AOSP CalendarProvider2 因 ContentValues 同时包含 DTEND 与 null DURATION 抛出异常。
 * 2. 枚举设备全部可写日历，优先选择 VISIBLE=1 且非节假日/生日的本地或主账户日历，支持用户在设置中切换目标日历。
 * 3. 若主候选日历写入被拒或设备尚无任何可写日历，自动顺延尝试其他可写日历，或创建本地「轻记待办」日历兜底。
 */
object CalendarSyncManager {

    private const val DEFAULT_DURATION_MILLIS = 30 * 60_000L
    private const val DEFAULT_DURATION_RFC2445 = "PT30M"
    private const val LOCAL_FALLBACK_ACCOUNT = "QingJiTodo"
    private const val LOCAL_FALLBACK_NAME = "QingJiTodoCalendar"
    private const val LOCAL_FALLBACK_DISPLAY_NAME = "轻记待办"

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

    /** 列出设备上全部可写日历并按推荐优先级排序（优先可见、非节假日/生日、vivo 本地或主日历） */
    fun listWritableCalendars(context: Context): List<CalendarAccountInfo> {
        if (!hasCalendarPermissions(context)) return emptyList()

        val fullProjection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.VISIBLE,
            CalendarContract.Calendars.SYNC_EVENTS,
            CalendarContract.Calendars.IS_PRIMARY
        )
        val fallbackProjection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.VISIBLE
        )

        val scored = mutableListOf<Pair<Int, CalendarAccountInfo>>()
        val cursor = try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                fullProjection,
                null,
                null,
                null
            )
        } catch (_: Exception) {
            try {
                context.contentResolver.query(
                    CalendarContract.Calendars.CONTENT_URI,
                    fallbackProjection,
                    null,
                    null,
                    null
                )
            } catch (_: Exception) {
                null
            }
        }

        cursor?.use { c ->
            val idxId = c.getColumnIndex(CalendarContract.Calendars._ID)
            val idxDisplay = c.getColumnIndex(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
            val idxAccName = c.getColumnIndex(CalendarContract.Calendars.ACCOUNT_NAME)
            val idxAccType = c.getColumnIndex(CalendarContract.Calendars.ACCOUNT_TYPE)
            val idxAccess = c.getColumnIndex(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)
            val idxVisible = c.getColumnIndex(CalendarContract.Calendars.VISIBLE)
            val idxSync = c.getColumnIndex(CalendarContract.Calendars.SYNC_EVENTS)
            val idxPrimary = c.getColumnIndex(CalendarContract.Calendars.IS_PRIMARY)

            while (c.moveToNext()) {
                if (idxId < 0) continue
                val id = c.getLong(idxId)
                val accessLevel = if (idxAccess >= 0) c.getInt(idxAccess) else CalendarContract.Calendars.CAL_ACCESS_OWNER
                if (accessLevel < CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR) continue

                val displayName = if (idxDisplay >= 0) c.getString(idxDisplay).orEmpty() else ""
                val accountName = if (idxAccName >= 0) c.getString(idxAccName).orEmpty() else ""
                val accountType = if (idxAccType >= 0) c.getString(idxAccType).orEmpty() else ""
                val visible = if (idxVisible >= 0) c.getInt(idxVisible) != 0 else true
                val syncEvents = if (idxSync >= 0) c.getInt(idxSync) != 0 else true
                val isPrimary = if (idxPrimary >= 0) c.getInt(idxPrimary) == 1 else false

                val combined = "$displayName $accountName $accountType".lowercase()
                if (isSpecialReadOnlyLikeCalendar(combined)) continue

                var score = 0
                if (visible) score += 140
                if (syncEvents) score += 50
                if (isPrimary) score += 55
                if (accessLevel >= CalendarContract.Calendars.CAL_ACCESS_OWNER) score += 30
                val isOwnFallback = accountName == LOCAL_FALLBACK_ACCOUNT
                if (!isOwnFallback && (
                        accountType == CalendarContract.ACCOUNT_TYPE_LOCAL ||
                            combined.contains("vivo") ||
                            combined.contains("bbk") ||
                            combined.contains("local") ||
                            combined.contains("phone") ||
                            combined.contains("我的日历") ||
                            combined.contains("本地") ||
                            combined.contains("手机")
                        )
                ) {
                    score += 45
                }
                if (isOwnFallback) {
                    score += 10
                }

                scored.add(
                    score to CalendarAccountInfo(
                        id = id,
                        displayName = displayName.ifBlank { accountName.ifBlank { "系统日历" } },
                        accountName = accountName,
                        accountType = accountType,
                        isPrimary = isPrimary,
                        visible = visible,
                        syncEvents = syncEvents,
                        accessLevel = accessLevel
                    )
                )
            }
        }

        return scored.sortedByDescending { it.first }.map { it.second }
    }

    /** 查找当前生效的目标日历（优先用户显式选择，否则按优先级取最佳可见可写日历） */
    fun findBestWritableCalendar(context: Context): CalendarAccountInfo? {
        val calendars = listWritableCalendars(context)
        if (calendars.isEmpty()) return null
        val preferredId = AppPreferences.getSelectedCalendarId(context)
        if (preferredId > 0L) {
            calendars.firstOrNull { it.id == preferredId }?.let { return it }
        }
        return calendars.first()
    }

    /** 判断指定日历事件是否仍然有效（未被用户在系统日历手动删除） */
    fun eventExists(context: Context, eventId: Long?): Boolean {
        if (eventId == null || eventId <= 0L || !hasCalendarPermissions(context)) return false
        return getEventMeta(context, eventId) != null
    }

    /**
     * 创建或更新系统日历事件，并返回带详细诊断信息的结果
     */
    fun upsertEventWithResult(context: Context, item: TodoItem): CalendarSyncOutcome {
        val startMillis = item.dueAtMillis
            ?: return CalendarSyncOutcome(succeeded = false, errorMessage = "待办未设置时间")
        if (item.isCompleted) {
            return CalendarSyncOutcome(succeeded = false, errorMessage = "已完成待办无需同步")
        }
        if (!hasCalendarPermissions(context)) {
            return CalendarSyncOutcome(succeeded = false, errorMessage = "尚未授予系统日历读写权限")
        }

        val rrule = toRRule(item.repeatEnum())
        val description = buildEventDescription(item)
        val timeZoneId = TimeZone.getDefault().id

        val orderedCalendars = buildOrderedTargetCalendars(context)
        val preferredCalendar = orderedCalendars.firstOrNull()

        // 1. 若已有有效事件、且目标日历一致、且重复模式未切换（单次<->重复），直接原地更新
        val existingId = item.calendarEventId
        if (existingId != null && existingId > 0L) {
            val existingMeta = getEventMeta(context, existingId)
            val sameCalendar = preferredCalendar == null || existingMeta?.calendarId == preferredCalendar.id
            val sameRecurrenceKind = existingMeta != null && ((existingMeta.rrule != null) == (rrule != null))

            if (existingMeta != null && sameCalendar && sameRecurrenceKind) {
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
                        return CalendarSyncOutcome(
                            succeeded = true,
                            eventId = existingId,
                            calendarName = preferredCalendar?.displayName ?: "系统日历"
                        )
                    }
                } catch (_: Exception) {
                    // 更新失败则安全降级为删旧建新
                }
            } else if (existingMeta != null) {
                // 目标日历切换或单次/重复模式切换，先删除旧事件再重建，彻底规避 DTEND/DURATION 冲突
                deleteEvent(context, existingId)
            }
        }

        // 2. 依次尝试候选可写日历，若全部失败则尝试创建本地兜底日历后再写入
        val candidates = if (orderedCalendars.isNotEmpty()) {
            orderedCalendars
        } else {
            listOfNotNull(createLocalFallbackCalendar(context))
        }

        if (candidates.isEmpty()) {
            return CalendarSyncOutcome(
                succeeded = false,
                errorMessage = "未检测到可写的系统日历账户，请先打开一次系统「日历」应用初始化账户"
            )
        }

        var lastError: String? = null
        for (cal in candidates) {
            val attempt = insertIntoCalendar(
                context = context,
                calendar = cal,
                title = item.title,
                description = description,
                startMillis = startMillis,
                rrule = rrule,
                timeZoneId = timeZoneId
            )
            if (attempt.succeeded) return attempt
            lastError = attempt.errorMessage
        }

        // 3. 若已有系统日历均拒绝写入，尝试创建本地「轻记待办」日历作为最后兜底
        if (candidates.none { it.accountName == LOCAL_FALLBACK_ACCOUNT }) {
            val fallbackCal = createLocalFallbackCalendar(context)
            if (fallbackCal != null) {
                val attempt = insertIntoCalendar(
                    context = context,
                    calendar = fallbackCal,
                    title = item.title,
                    description = description,
                    startMillis = startMillis,
                    rrule = rrule,
                    timeZoneId = timeZoneId
                )
                if (attempt.succeeded) return attempt
                lastError = attempt.errorMessage
            }
        }

        return CalendarSyncOutcome(
            succeeded = false,
            errorMessage = lastError ?: "系统日历拒绝写入，请检查系统日历权限设置"
        )
    }

    /** 兼容旧调用签名，返回写入成功的 eventId 或 null */
    fun upsertEvent(context: Context, item: TodoItem): Long? =
        upsertEventWithResult(context, item).eventId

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

    /** 打开系统日历并跳转到指定时间戳对应日期 */
    fun openSystemCalendar(context: Context, epochMillis: Long = System.currentTimeMillis()): Boolean {
        val builder = CalendarContract.CONTENT_URI.buildUpon()
        builder.appendPath("time")
        ContentUris.appendId(builder, epochMillis)
        val intent = Intent(Intent.ACTION_VIEW).setData(builder.build()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun buildOrderedTargetCalendars(context: Context): List<CalendarAccountInfo> {
        val all = listWritableCalendars(context)
        if (all.isEmpty()) return emptyList()
        val preferredId = AppPreferences.getSelectedCalendarId(context)
        if (preferredId <= 0L) return all
        val preferred = all.firstOrNull { it.id == preferredId } ?: return all
        return listOf(preferred) + all.filterNot { it.id == preferredId }
    }

    private fun insertIntoCalendar(
        context: Context,
        calendar: CalendarAccountInfo,
        title: String,
        description: String,
        startMillis: Long,
        rrule: String?,
        timeZoneId: String
    ): CalendarSyncOutcome {
        val insertValues = buildEventContentValues(
            calendarId = calendar.id,
            title = title,
            description = description,
            startMillis = startMillis,
            rrule = rrule,
            timeZoneId = timeZoneId
        )
        return try {
            val insertedUri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, insertValues)
            val newEventId = insertedUri?.lastPathSegment?.toLongOrNull()
            if (newEventId != null && newEventId > 0L) {
                // 确保该日历在系统日历中保持可见状态，避免写入后被隐藏
                ensureCalendarVisible(context, calendar)
                replaceEventReminders(context, newEventId)
                CalendarSyncOutcome(
                    succeeded = true,
                    eventId = newEventId,
                    calendarName = calendar.displayName
                )
            } else {
                CalendarSyncOutcome(
                    succeeded = false,
                    errorMessage = "日历「${calendar.displayName}」返回空事件 ID"
                )
            }
        } catch (e: Exception) {
            CalendarSyncOutcome(
                succeeded = false,
                errorMessage = "写入「${calendar.displayName}」失败：${e.message ?: e.javaClass.simpleName}"
            )
        }
    }

    private fun ensureCalendarVisible(context: Context, calendar: CalendarAccountInfo) {
        if (calendar.visible) return
        try {
            val calUri = ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calendar.id)
            val values = ContentValues().apply {
                put(CalendarContract.Calendars.VISIBLE, 1)
                put(CalendarContract.Calendars.SYNC_EVENTS, 1)
            }
            context.contentResolver.update(calUri, values, null, null)
        } catch (_: Exception) {
        }
    }

    private fun createLocalFallbackCalendar(context: Context): CalendarAccountInfo? {
        if (!hasCalendarPermissions(context)) return null
        return try {
            val uri = CalendarContract.Calendars.CONTENT_URI.buildUpon()
                .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_FALLBACK_ACCOUNT)
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
                .build()
            val values = ContentValues().apply {
                put(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_FALLBACK_ACCOUNT)
                put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
                put(CalendarContract.Calendars.NAME, LOCAL_FALLBACK_NAME)
                put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, LOCAL_FALLBACK_DISPLAY_NAME)
                put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFF007AFF.toInt())
                put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
                put(CalendarContract.Calendars.OWNER_ACCOUNT, LOCAL_FALLBACK_ACCOUNT)
                put(CalendarContract.Calendars.VISIBLE, 1)
                put(CalendarContract.Calendars.SYNC_EVENTS, 1)
                put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, TimeZone.getDefault().id)
            }
            val inserted = context.contentResolver.insert(uri, values)
            val newId = inserted?.lastPathSegment?.toLongOrNull() ?: return null
            CalendarAccountInfo(
                id = newId,
                displayName = LOCAL_FALLBACK_DISPLAY_NAME,
                accountName = LOCAL_FALLBACK_ACCOUNT,
                accountType = CalendarContract.ACCOUNT_TYPE_LOCAL,
                isPrimary = false,
                visible = true,
                syncEvents = true
            )
        } catch (_: Exception) {
            null
        }
    }

    private data class ExistingEventMeta(
        val calendarId: Long,
        val rrule: String?
    )

    private fun getEventMeta(context: Context, eventId: Long): ExistingEventMeta? {
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.CALENDAR_ID,
            CalendarContract.Events.RRULE,
            CalendarContract.Events.DELETED
        )
        return try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                val deletedIdx = cursor.getColumnIndex(CalendarContract.Events.DELETED)
                val deleted = if (deletedIdx >= 0) cursor.getInt(deletedIdx) else 0
                if (deleted != 0) return null
                val calIdx = cursor.getColumnIndex(CalendarContract.Events.CALENDAR_ID)
                val rruleIdx = cursor.getColumnIndex(CalendarContract.Events.RRULE)
                val calId = if (calIdx >= 0) cursor.getLong(calIdx) else -1L
                val rrule = if (rruleIdx >= 0) cursor.getString(rruleIdx)?.takeIf { it.isNotBlank() } else null
                ExistingEventMeta(calendarId = calId, rrule = rrule)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun isSpecialReadOnlyLikeCalendar(combinedLower: String): Boolean {
        return combinedLower.contains("holiday") ||
            combinedLower.contains("节假日") ||
            combinedLower.contains("birthday") ||
            combinedLower.contains("生日") ||
            combinedLower.contains("contacts@group") ||
            combinedLower.contains("contact") ||
            combinedLower.contains("lunar") ||
            combinedLower.contains("农历") ||
            combinedLower.contains("huangli") ||
            combinedLower.contains("黄历") ||
            combinedLower.contains("weather") ||
            combinedLower.contains("天气") ||
            combinedLower.contains("subscribe") ||
            combinedLower.contains("订阅")
    }

    /**
     * 严格构建插入/更新 ContentValues：
     * - 绝不把 DTEND 与 DURATION 键同时放入同一个 ContentValues（即便是 null），避免 vivo OriginOS CalendarProvider 校验拒绝。
     */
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
        put(CalendarContract.Events.ALL_DAY, 0)
        put(CalendarContract.Events.STATUS, CalendarContract.Events.STATUS_CONFIRMED)
        put(CalendarContract.Events.AVAILABILITY, CalendarContract.Events.AVAILABILITY_BUSY)
        put(CalendarContract.Events.HAS_ALARM, 1)
        if (rrule != null) {
            put(CalendarContract.Events.RRULE, rrule)
            put(CalendarContract.Events.DURATION, DEFAULT_DURATION_RFC2445)
        } else {
            put(CalendarContract.Events.DTEND, startMillis + DEFAULT_DURATION_MILLIS)
            put(CalendarContract.Events.EVENT_END_TIMEZONE, timeZoneId)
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
