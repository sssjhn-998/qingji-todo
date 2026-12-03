package com.qingji.todo.util

import com.qingji.todo.data.RepeatRule
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

data class ParsedTodoSuggestion(
    val cleanedTitle: String,
    val dueAtMillis: Long,
    val repeatRule: RepeatRule,
    val summaryText: String
)

/**
 * 轻量级离线中文自然语言时间与周期解析器：
 * 支持“明天下午3点开会”、“今晚8点半取快递”、“30分钟后关火”、“工作日9点打卡”、“每周一10点周会”等表达。
 */
object NaturalLanguageTodoParser {

    private val relativeMinutesRegex = Regex("(\\d{1,3})\\s*(分钟|分)后")
    private val relativeHoursRegex = Regex("(\\d{1,2})\\s*(小时|个小时|时)后")
    private val repeatDailyRegex = Regex("(每天|每日)")
    private val repeatWeekdaysRegex = Regex("(工作日|每个工作日)")
    private val repeatWeeklyRegex = Regex("(每周|每星期)([一二三四五六日天])?")
    private val repeatMonthlyRegex = Regex("每月((\\d{1,2})[号日])?")
    private val dayKeywordRegex = Regex("(今天|今日|今晚|明早|明天|明日|后天|下周([一二三四五六日天])|周([一二三四五六日天]))")
    private val clockRegex = Regex("(凌晨|早上|早|上午|中午|下午|傍晚|晚上|晚)?\\s*(\\d{1,2})(?:[:：点时](\\d{1,2})?|(?:点|时)(半)?)")

    fun parse(input: String, nowMillis: Long = System.currentTimeMillis()): ParsedTodoSuggestion? {
        val text = input.trim()
        if (text.length < 2) return null

        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMillis), zone)
        var working = text

        // 1. 相对时间：X分钟后 / X小时后
        relativeMinutesRegex.find(working)?.let { m ->
            val mins = m.groupValues[1].toLongOrNull() ?: return@let
            if (mins in 1..720) {
                val target = now.plusMinutes(mins).withSecond(0).withNano(0).toInstant().toEpochMilli()
                val cleaned = working.removeRange(m.range).trim().ifBlank { text }
                return ParsedTodoSuggestion(
                    cleanedTitle = cleaned,
                    dueAtMillis = target,
                    repeatRule = RepeatRule.NONE,
                    summaryText = DateTimeUtil.formatDueLabel(target, nowMillis)
                )
            }
        }
        relativeHoursRegex.find(working)?.let { m ->
            val hrs = m.groupValues[1].toLongOrNull() ?: return@let
            if (hrs in 1..48) {
                val target = now.plusHours(hrs).withSecond(0).withNano(0).toInstant().toEpochMilli()
                val cleaned = working.removeRange(m.range).trim().ifBlank { text }
                return ParsedTodoSuggestion(
                    cleanedTitle = cleaned,
                    dueAtMillis = target,
                    repeatRule = RepeatRule.NONE,
                    summaryText = DateTimeUtil.formatDueLabel(target, nowMillis)
                )
            }
        }

        // 2. 重复周期识别
        var repeat = RepeatRule.NONE
        var targetDate: LocalDate? = null
        var hasTimeSignal = false

        repeatDailyRegex.find(working)?.let { m ->
            repeat = RepeatRule.DAILY
            hasTimeSignal = true
            working = working.removeRange(m.range)
        }
        if (repeat == RepeatRule.NONE) {
            repeatWeekdaysRegex.find(working)?.let { m ->
                repeat = RepeatRule.WEEKDAYS
                hasTimeSignal = true
                working = working.removeRange(m.range)
            }
        }
        if (repeat == RepeatRule.NONE) {
            repeatWeeklyRegex.find(working)?.let { m ->
                repeat = RepeatRule.WEEKLY
                hasTimeSignal = true
                val dow = parseChineseDayOfWeek(m.groupValues[2])
                if (dow != null) {
                    targetDate = now.toLocalDate().with(TemporalAdjusters.nextOrSame(dow))
                }
                working = working.removeRange(m.range)
            }
        }
        if (repeat == RepeatRule.NONE) {
            repeatMonthlyRegex.find(working)?.let { m ->
                repeat = RepeatRule.MONTHLY
                hasTimeSignal = true
                val day = m.groupValues[2].toIntOrNull()?.coerceIn(1, 28)
                if (day != null) {
                    var candidate = now.toLocalDate().withDayOfMonth(day)
                    if (candidate.isBefore(now.toLocalDate())) candidate = candidate.plusMonths(1)
                    targetDate = candidate
                }
                working = working.removeRange(m.range)
            }
        }

        // 3. 日期词识别（今天/今晚/明早/明天/后天/周X）
        var periodHintFromDay = ""
        dayKeywordRegex.find(working)?.let { m ->
            hasTimeSignal = true
            val kw = m.groupValues[1]
            targetDate = when {
                kw == "今天" || kw == "今日" -> now.toLocalDate()
                kw == "今晚" -> {
                    periodHintFromDay = "晚上"
                    now.toLocalDate()
                }
                kw == "明早" -> {
                    periodHintFromDay = "早上"
                    now.toLocalDate().plusDays(1)
                }
                kw == "明天" || kw == "明日" -> now.toLocalDate().plusDays(1)
                kw == "后天" -> now.toLocalDate().plusDays(2)
                kw.startsWith("下周") -> {
                    val dow = parseChineseDayOfWeek(m.groupValues[2])
                    if (dow != null) now.toLocalDate().plusWeeks(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                        .with(TemporalAdjusters.nextOrSame(dow))
                    else now.toLocalDate().plusWeeks(1)
                }
                kw.startsWith("周") -> {
                    val dow = parseChineseDayOfWeek(m.groupValues[3])
                    if (dow != null) now.toLocalDate().with(TemporalAdjusters.nextOrSame(dow)) else now.toLocalDate()
                }
                else -> targetDate
            }
            working = working.removeRange(m.range)
        }

        // 4. 具体钟点识别（支持“下午3点”、“9点半”、“18:30”、“晚上8点”）
        var hour: Int? = null
        var minute = 0
        clockRegex.find(working)?.let { m ->
            val rawHour = m.groupValues[2].toIntOrNull() ?: return@let
            val hasColonOrDian = m.value.contains(":") || m.value.contains("：") || m.value.contains("点") || m.value.contains("时")
            if (!hasColonOrDian) return@let
            if (rawHour !in 0..23) return@let

            val period = m.groupValues[1].ifBlank { periodHintFromDay }
            val adjustedHour = when (period) {
                "下午", "傍晚", "晚上", "晚" -> if (rawHour in 1..11) rawHour + 12 else rawHour
                "中午" -> if (rawHour in 1..4) rawHour + 12 else rawHour
                else -> rawHour
            }.coerceIn(0, 23)

            val min = when {
                m.groupValues[4] == "半" -> 30
                m.groupValues[3].isNotBlank() -> (m.groupValues[3].toIntOrNull() ?: 0).coerceIn(0, 59)
                else -> 0
            }
            hour = adjustedHour
            minute = min
            hasTimeSignal = true
            working = working.removeRange(m.range)
        }

        if (!hasTimeSignal) return null

        val resolvedHour = hour ?: when (periodHintFromDay) {
            "晚上" -> 20
            "早上" -> 9
            else -> 9
        }
        val resolvedDate = targetDate ?: now.toLocalDate()
        var targetZdt = resolvedDate.atTime(resolvedHour, minute).atZone(zone)
        if (!targetZdt.isAfter(now)) {
            targetZdt = if (targetDate == null) targetZdt.plusDays(1) else targetZdt
        }
        if (repeat == RepeatRule.WEEKDAYS) {
            while (targetZdt.dayOfWeek == DayOfWeek.SATURDAY || targetZdt.dayOfWeek == DayOfWeek.SUNDAY) {
                targetZdt = targetZdt.plusDays(1)
            }
        }

        val dueMillis = targetZdt.toInstant().toEpochMilli()
        val cleaned = working.replace(Regex("\\s+"), " ").trim(' ', '，', ',', '：', ':').ifBlank { text }
        val timeLabel = DateTimeUtil.formatDueLabel(dueMillis, nowMillis)
        val summary = if (repeat != RepeatRule.NONE) "$timeLabel · ${repeat.label}" else timeLabel

        return ParsedTodoSuggestion(
            cleanedTitle = cleaned,
            dueAtMillis = dueMillis,
            repeatRule = repeat,
            summaryText = summary
        )
    }

    private fun parseChineseDayOfWeek(ch: String): DayOfWeek? = when (ch) {
        "一" -> DayOfWeek.MONDAY
        "二" -> DayOfWeek.TUESDAY
        "三" -> DayOfWeek.WEDNESDAY
        "四" -> DayOfWeek.THURSDAY
        "五" -> DayOfWeek.FRIDAY
        "六" -> DayOfWeek.SATURDAY
        "日", "天" -> DayOfWeek.SUNDAY
        else -> null
    }
}
