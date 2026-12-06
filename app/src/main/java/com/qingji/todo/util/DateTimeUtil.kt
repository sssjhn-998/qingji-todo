package com.qingji.todo.util

import com.qingji.todo.data.TodoItem
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class DayPeriod(
    val sectionLabel: String,
    val shortLabel: String,
    val sortOrder: Int
) {
    MORNING(sectionLabel = "上午", shortLabel = "上午", sortOrder = 0),
    AFTERNOON(sectionLabel = "下午", shortLabel = "下午", sortOrder = 1),
    EVENING(sectionLabel = "晚上", shortLabel = "晚上", sortOrder = 2),
    UNSCHEDULED(sectionLabel = "全天 / 未设时间", shortLabel = "全天", sortOrder = 3)
}

data class TodoPeriodGroup(
    val period: DayPeriod,
    val items: List<TodoItem>
)

object DateTimeUtil {

    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
    private val monthDayShortFmt = DateTimeFormatter.ofPattern("M/d", Locale.CHINA)
    private val fullDateShortFmt = DateTimeFormatter.ofPattern("yy/M/d", Locale.CHINA)
    private val monthDayTimeFmt = DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA)
    private val fullDateFmt = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm", Locale.CHINA)
    private val headerDateFmt = DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA)
    private val compactHeaderFmt = DateTimeFormatter.ofPattern("M月d日 EE", Locale.CHINA)

    fun getDayPeriod(dueMillis: Long?, zoneId: ZoneId = zone): DayPeriod {
        if (dueMillis == null) return DayPeriod.UNSCHEDULED
        val hour = Instant.ofEpochMilli(dueMillis).atZone(zoneId).hour
        return when {
            hour < 12 -> DayPeriod.MORNING
            hour < 18 -> DayPeriod.AFTERNOON
            else -> DayPeriod.EVENING
        }
    }

    fun formatTimeOnly(dueMillis: Long, zoneId: ZoneId = zone): String {
        return Instant.ofEpochMilli(dueMillis).atZone(zoneId).format(timeFmt)
    }

    fun formatShortDateTag(
        dueMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = zone
    ): String? {
        val nowDate = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val dueZdt = Instant.ofEpochMilli(dueMillis).atZone(zoneId)
        val dueDate = dueZdt.toLocalDate()
        return when {
            dueDate == nowDate -> null
            dueDate == nowDate.plusDays(1) -> "明天"
            dueDate == nowDate.minusDays(1) -> "昨天"
            dueDate.year == nowDate.year -> dueZdt.format(monthDayShortFmt)
            else -> dueZdt.format(fullDateShortFmt)
        }
    }

    fun groupByDayPeriod(
        items: List<TodoItem>,
        zoneId: ZoneId = zone
    ): List<TodoPeriodGroup> {
        if (items.isEmpty()) return emptyList()
        return items
            .groupBy { getDayPeriod(it.dueAtMillis, zoneId) }
            .entries
            .sortedBy { it.key.sortOrder }
            .map { (period, periodItems) ->
                val sorted = periodItems.sortedWith(
                    compareBy<TodoItem> { it.isCompleted }
                        .thenBy { it.dueAtMillis ?: Long.MAX_VALUE }
                        .thenByDescending { it.createdAtMillis }
                )
                TodoPeriodGroup(period = period, items = sorted)
            }
    }

    fun formatHeaderDate(nowMillis: Long = System.currentTimeMillis()): String {
        val zdt = Instant.ofEpochMilli(nowMillis).atZone(zone)
        return zdt.format(headerDateFmt).replace("星期", "周")
    }

    fun formatCompactHeaderDate(nowMillis: Long = System.currentTimeMillis()): String {
        val zdt = Instant.ofEpochMilli(nowMillis).atZone(zone)
        return zdt.format(compactHeaderFmt).replace("星期", "周")
    }

    fun formatDueLabel(
        dueMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = zone
    ): String {
        val nowDate = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val dueZdt = Instant.ofEpochMilli(dueMillis).atZone(zoneId)
        val dueDate = dueZdt.toLocalDate()
        val timePart = dueZdt.format(timeFmt)

        return when {
            dueDate == nowDate -> "今天 $timePart"
            dueDate == nowDate.plusDays(1) -> "明天 $timePart"
            dueDate == nowDate.minusDays(1) -> "昨天 $timePart"
            dueDate.year == nowDate.year -> dueZdt.format(monthDayTimeFmt)
            else -> dueZdt.format(fullDateFmt)
        }
    }

    fun isOverdue(dueMillis: Long?, isCompleted: Boolean, nowMillis: Long = System.currentTimeMillis()): Boolean {
        return !isCompleted && dueMillis != null && dueMillis < nowMillis
    }

    fun isDueToday(dueMillis: Long?, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (dueMillis == null) return false
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val dueDate = Instant.ofEpochMilli(dueMillis).atZone(zone).toLocalDate()
        return dueDate == today
    }

    fun nextQuickTimeToday(hour: Int, minute: Int = 0): Long {
        val now = ZonedDateTime.now(zone)
        var target = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
        if (!target.isAfter(now.plusMinutes(1))) {
            target = target.plusDays(1)
        }
        return target.toInstant().toEpochMilli()
    }

    fun tomorrowAt(hour: Int, minute: Int = 0): Long {
        val target = LocalDate.now(zone)
            .plusDays(1)
            .atTime(hour, minute)
            .atZone(zone)
        return target.toInstant().toEpochMilli()
    }

    fun inHours(hours: Long): Long {
        return ZonedDateTime.now(zone)
            .plusHours(hours)
            .withSecond(0)
            .withNano(0)
            .toInstant()
            .toEpochMilli()
    }
}
