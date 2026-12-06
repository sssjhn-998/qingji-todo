package com.qingji.todo

import com.qingji.todo.data.TodoItem
import com.qingji.todo.util.DateGroupKind
import com.qingji.todo.util.DateTimeUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class DateIndexGroupingTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val nowMillis: Long = LocalDateTime.of(2026, 12, 5, 10, 0).atZone(zone).toInstant().toEpochMilli()

    private fun ts(day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun groupByDateSeparatesAfternoonsAcrossDifferentDays() {
        val items = listOf(
            TodoItem(id = 1, title = "昨日逾期", dueAtMillis = ts(4, 15, 0), isCompleted = false),
            TodoItem(id = 2, title = "今天下午开会", dueAtMillis = ts(5, 14, 0), isCompleted = false),
            TodoItem(id = 3, title = "明天下午看牙", dueAtMillis = ts(6, 15, 30), isCompleted = false),
            TodoItem(id = 4, title = "12月8日下午体检", dueAtMillis = ts(8, 16, 0), isCompleted = false),
            TodoItem(id = 5, title = "无时间灵感", dueAtMillis = null, isCompleted = false)
        )

        val groups = DateTimeUtil.groupByDate(items, nowMillis, zone)
        assertEquals(5, groups.size)
        assertEquals(DateGroupKind.OVERDUE, groups[0].kind)
        assertEquals(listOf(1L), groups[0].items.map { it.id })

        assertEquals(LocalDate.of(2026, 12, 5), groups[1].date)
        assertEquals("今天", groups[1].title)
        assertEquals(listOf(2L), groups[1].items.map { it.id })

        assertEquals(LocalDate.of(2026, 12, 6), groups[2].date)
        assertEquals("明天", groups[2].title)
        assertEquals(listOf(3L), groups[2].items.map { it.id })

        assertEquals(LocalDate.of(2026, 12, 8), groups[3].date)
        assertEquals("12月8日", groups[3].title)
        assertEquals(listOf(4L), groups[3].items.map { it.id })

        assertEquals(DateGroupKind.UNSCHEDULED, groups[4].kind)
        assertEquals(listOf(5L), groups[4].items.map { it.id })
    }

    @Test
    fun filterItemsForDateIsolatesTodayAndTomorrowAccurately() {
        val items = listOf(
            TodoItem(id = 1, title = "昨日逾期未完成", dueAtMillis = ts(4, 18, 0), isCompleted = false),
            TodoItem(id = 2, title = "今日上午", dueAtMillis = ts(5, 9, 0), isCompleted = false),
            TodoItem(id = 3, title = "今日下午", dueAtMillis = ts(5, 15, 0), isCompleted = false),
            TodoItem(id = 4, title = "明日下午", dueAtMillis = ts(6, 15, 0), isCompleted = false),
            TodoItem(id = 5, title = "全天无时间", dueAtMillis = null, isCompleted = false)
        )

        // 今日视图：包含往日未完成逾期 + 仅今日待办
        val (todayPriorOverdue, todayItems) = DateTimeUtil.filterItemsForDate(
            items = items,
            targetDate = LocalDate.of(2026, 12, 5),
            includePriorOverdueOnToday = true,
            nowMillis = nowMillis,
            zoneId = zone
        )
        assertEquals(listOf(1L), todayPriorOverdue.map { it.id })
        assertEquals(listOf(2L, 3L), todayItems.map { it.id })

        // 明日视图：不混入昨日逾期与今日事项，仅明日待办
        val (tomorrowPriorOverdue, tomorrowItems) = DateTimeUtil.filterItemsForDate(
            items = items,
            targetDate = LocalDate.of(2026, 12, 6),
            includePriorOverdueOnToday = true,
            nowMillis = nowMillis,
            zoneId = zone
        )
        assertTrue(tomorrowPriorOverdue.isEmpty())
        assertEquals(listOf(4L), tomorrowItems.map { it.id })
    }

    @Test
    fun buildDateTaskMarkersTracksPendingOverdueAndCompletedCounts() {
        val items = listOf(
            TodoItem(id = 1, title = "今日上午已逾期", dueAtMillis = ts(5, 8, 30), isCompleted = false),
            TodoItem(id = 2, title = "今日下午待办", dueAtMillis = ts(5, 14, 0), isCompleted = false),
            TodoItem(id = 3, title = "明日已完成", dueAtMillis = ts(6, 10, 0), isCompleted = true)
        )
        val markers = DateTimeUtil.buildDateTaskMarkers(items, nowMillis, zone)
        val dec5 = markers[LocalDate.of(2026, 12, 5)]!!
        assertEquals(2, dec5.pendingCount)
        assertEquals(1, dec5.overdueCount)
        assertEquals(0, dec5.completedCount)

        val dec6 = markers[LocalDate.of(2026, 12, 6)]!!
        assertEquals(0, dec6.pendingCount)
        assertEquals(0, dec6.overdueCount)
        assertEquals(1, dec6.completedCount)
    }
}
