package com.qingji.todo.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object DateTimeUtil {

    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
    private val monthDayTimeFmt = DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA)
    private val fullDateFmt = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm", Locale.CHINA)
    private val headerDateFmt = DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA)
    private val compactHeaderFmt = DateTimeFormatter.ofPattern("M月d日 EE", Locale.CHINA)

    fun formatHeaderDate(nowMillis: Long = System.currentTimeMillis()): String {
        val zdt = Instant.ofEpochMilli(nowMillis).atZone(zone)
        return zdt.format(headerDateFmt).replace("星期", "周")
    }

    fun formatCompactHeaderDate(nowMillis: Long = System.currentTimeMillis()): String {
        val zdt = Instant.ofEpochMilli(nowMillis).atZone(zone)
        return zdt.format(compactHeaderFmt).replace("星期", "周")
    }

    fun formatDueLabel(dueMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val nowDate = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val dueZdt = Instant.ofEpochMilli(dueMillis).atZone(zone)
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
