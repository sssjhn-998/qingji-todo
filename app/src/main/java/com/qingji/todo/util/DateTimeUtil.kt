package com.qingji.todo.util

import com.qingji.todo.data.TodoItem
import java.time.DayOfWeek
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

enum class DateGroupKind {
    OVERDUE,
    SCHEDULED_DATE,
    UNSCHEDULED
}

data class TodoDateGroup(
    val kind: DateGroupKind,
    val date: LocalDate?,
    val title: String,
    val subtitle: String?,
    val items: List<TodoItem>
)

data class DateTaskMarker(
    val pendingCount: Int,
    val overdueCount: Int,
    val completedCount: Int
) {
    val totalCount: Int get() = pendingCount + completedCount
}

object DateTimeUtil {

    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
    private val monthDayShortFmt = DateTimeFormatter.ofPattern("M/d", Locale.CHINA)
    private val fullDateShortFmt = DateTimeFormatter.ofPattern("yy/M/d", Locale.CHINA)
    private val monthDayTimeFmt = DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA)
    private val fullDateFmt = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm", Locale.CHINA)
    private val headerDateFmt = DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA)
    private val compactHeaderFmt = DateTimeFormatter.ofPattern("M月d日 EE", Locale.CHINA)

    fun toLocalDate(dueMillis: Long?, zoneId: ZoneId = zone): LocalDate? {
        if (dueMillis == null) return null
        return Instant.ofEpochMilli(dueMillis).atZone(zoneId).toLocalDate()
    }

    fun dateAt(date: LocalDate, hour: Int = 9, minute: Int = 0, zoneId: ZoneId = zone): Long {
        return date.atTime(hour, minute).atZone(zoneId).toInstant().toEpochMilli()
    }

    fun weekdayShort(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.MONDAY -> "周一"
        DayOfWeek.TUESDAY -> "周二"
        DayOfWeek.WEDNESDAY -> "周三"
        DayOfWeek.THURSDAY -> "周四"
        DayOfWeek.FRIDAY -> "周五"
        DayOfWeek.SATURDAY -> "周六"
        DayOfWeek.SUNDAY -> "周日"
    }

    fun weekdayChar(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.MONDAY -> "一"
        DayOfWeek.TUESDAY -> "二"
        DayOfWeek.WEDNESDAY -> "三"
        DayOfWeek.THURSDAY -> "四"
        DayOfWeek.FRIDAY -> "五"
        DayOfWeek.SATURDAY -> "六"
        DayOfWeek.SUNDAY -> "日"
    }

    fun formatDateSectionHeader(
        date: LocalDate,
        today: LocalDate = LocalDate.now(zone)
    ): Pair<String, String> {
        val md = "${date.monthValue}月${date.dayOfMonth}日"
        val wk = weekdayShort(date.dayOfWeek)
        return when (date) {
            today -> "今天" to "$md $wk"
            today.plusDays(1) -> "明天" to "$md $wk"
            today.plusDays(2) -> "后天" to "$md $wk"
            today.minusDays(1) -> "昨天" to "$md $wk"
            else -> if (date.year == today.year) {
                md to wk
            } else {
                "${date.year}年$md" to wk
            }
        }
    }

    fun formatDateChipLabel(
        date: LocalDate,
        today: LocalDate = LocalDate.now(zone)
    ): String = when (date) {
        today -> "今日"
        today.plusDays(1) -> "明日"
        today.plusDays(2) -> "后天"
        today.minusDays(1) -> "昨日"
        else -> "${date.monthValue}月${date.dayOfMonth}日"
    }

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

    /**
     * 按日期分组（用于“全部 / 计划 / 已完成”跨日期列表，避免不同日期的下午混在一个分组中）
     */
    fun groupByDate(
        items: List<TodoItem>,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = zone,
        descendingDates: Boolean = false
    ): List<TodoDateGroup> {
        if (items.isEmpty()) return emptyList()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()

        val priorOverdue = mutableListOf<TodoItem>()
        val byDate = mutableMapOf<LocalDate, MutableList<TodoItem>>()
        val unscheduled = mutableListOf<TodoItem>()

        items.forEach { item ->
            val dueDate = toLocalDate(item.dueAtMillis, zoneId)
            when {
                dueDate == null -> unscheduled.add(item)
                !descendingDates && !item.isCompleted && dueDate.isBefore(today) -> priorOverdue.add(item)
                else -> byDate.getOrPut(dueDate) { mutableListOf() }.add(item)
            }
        }

        val groups = mutableListOf<TodoDateGroup>()
        if (priorOverdue.isNotEmpty()) {
            groups.add(
                TodoDateGroup(
                    kind = DateGroupKind.OVERDUE,
                    date = null,
                    title = "已逾期",
                    subtitle = "往日未完成事项",
                    items = priorOverdue.sortedWith(
                        compareBy<TodoItem> { it.dueAtMillis ?: Long.MAX_VALUE }
                            .thenByDescending { it.createdAtMillis }
                    )
                )
            )
        }

        val sortedDates = if (descendingDates) {
            byDate.keys.sortedDescending()
        } else {
            byDate.keys.sorted()
        }
        sortedDates.forEach { date ->
            val (title, subtitle) = formatDateSectionHeader(date, today)
            val sortedItems = byDate[date].orEmpty().sortedWith(
                compareBy<TodoItem> { it.isCompleted }
                    .thenBy { it.dueAtMillis ?: Long.MAX_VALUE }
                    .thenByDescending { it.createdAtMillis }
            )
            groups.add(
                TodoDateGroup(
                    kind = DateGroupKind.SCHEDULED_DATE,
                    date = date,
                    title = title,
                    subtitle = subtitle,
                    items = sortedItems
                )
            )
        }

        if (unscheduled.isNotEmpty()) {
            groups.add(
                TodoDateGroup(
                    kind = DateGroupKind.UNSCHEDULED,
                    date = null,
                    title = "全天 / 未设时间",
                    subtitle = null,
                    items = unscheduled.sortedWith(
                        compareBy<TodoItem> { it.isCompleted }
                            .thenByDescending { it.createdAtMillis }
                    )
                )
            )
        }

        return groups
    }

    /**
     * 按指定日期筛选待办：返回 (往日逾期未完成, 当日待办)
     */
    fun filterItemsForDate(
        items: List<TodoItem>,
        targetDate: LocalDate,
        includePriorOverdueOnToday: Boolean = true,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = zone
    ): Pair<List<TodoItem>, List<TodoItem>> {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val priorOverdue = if (includePriorOverdueOnToday && targetDate == today) {
            items.filter { item ->
                val d = toLocalDate(item.dueAtMillis, zoneId)
                !item.isCompleted && d != null && d.isBefore(today)
            }.sortedBy { it.dueAtMillis ?: Long.MAX_VALUE }
        } else {
            emptyList()
        }
        val dayItems = items.filter { item ->
            toLocalDate(item.dueAtMillis, zoneId) == targetDate
        }.sortedWith(
            compareBy<TodoItem> { it.isCompleted }
                .thenBy { it.dueAtMillis ?: Long.MAX_VALUE }
                .thenByDescending { it.createdAtMillis }
        )
        return priorOverdue to dayItems
    }

    /** 汇总各日期的待办状态圆点标记（供 7 天索引条与全月日历使用） */
    fun buildDateTaskMarkers(
        items: List<TodoItem>,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = zone
    ): Map<LocalDate, DateTaskMarker> {
        val map = mutableMapOf<LocalDate, IntArray>() // [pending, overdue, completed]
        items.forEach { item ->
            val date = toLocalDate(item.dueAtMillis, zoneId) ?: return@forEach
            val counts = map.getOrPut(date) { IntArray(3) }
            if (item.isCompleted) {
                counts[2]++
            } else {
                counts[0]++
                if (isOverdue(item.dueAtMillis, false, nowMillis)) {
                    counts[1]++
                }
            }
        }
        return map.mapValues { (_, c) ->
            DateTaskMarker(pendingCount = c[0], overdueCount = c[1], completedCount = c[2])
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
