package com.qingji.todo.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

enum class RepeatRule(val label: String) {
    NONE("不重复"),
    DAILY("每天"),
    WEEKDAYS("工作日"),
    WEEKLY("每周"),
    MONTHLY("每月");

    fun nextOccurrence(fromMillis: Long): Long {
        val zone = ZoneId.systemDefault()
        val base = Instant.ofEpochMilli(fromMillis).atZone(zone)
        val now = Instant.now().atZone(zone)
        var candidate = base
        do {
            candidate = when (this) {
                NONE -> return fromMillis
                DAILY -> candidate.plusDays(1)
                WEEKDAYS -> {
                    var next = candidate.plusDays(1)
                    while (next.dayOfWeek == DayOfWeek.SATURDAY || next.dayOfWeek == DayOfWeek.SUNDAY) {
                        next = next.plusDays(1)
                    }
                    next
                }
                WEEKLY -> candidate.plusWeeks(1)
                MONTHLY -> candidate.plusMonths(1)
            }
        } while (!candidate.isAfter(now))
        return candidate.toInstant().toEpochMilli()
    }

    companion object {
        fun fromName(raw: String?): RepeatRule {
            return entries.firstOrNull { it.name == raw } ?: NONE
        }
    }
}
