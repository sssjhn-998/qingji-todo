package com.qingji.todo.util

import com.qingji.todo.data.RepeatRule
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

data class ParsedTodoSuggestion(
    val cleanedTitle: String,
    val dueAtMillis: Long,
    val repeatRule: RepeatRule,
    val summaryText: String
) {
    /** 用于编辑框胶囊同时预览识别时间与清洗后的事项标题 */
    fun previewLabel(rawInput: String = ""): String {
        val trimmedRaw = rawInput.trim()
        return if (cleanedTitle.isNotBlank() && cleanedTitle != trimmedRaw) {
            "$summaryText · $cleanedTitle"
        } else {
            summaryText
        }
    }
}

/**
 * 轻量级离线中文自然语言时间与周期解析器（完整支持中文数字与阿拉伯数字混写）：
 * - 钟点与分钟：三点、上午三点、下午三点半、晚上八点十五、8点半、8点一刻、8点三刻、9点零5分、14:30、12点整等
 * - 相对时间：半小时后、一刻钟后、一个半小时后、两小时后、2个小时后、三十分钟后、15分钟后等
 * - 日期表达：今天/今日/今早/今晚/今下午、明天/明日/明早/明晚/明下午、后天/大后天、本周X/这周X/周X/星期X/下周X/下星期X、X月X日/X月X号、下个月X号等
 * - 重复周期：每天/每日、工作日/每个工作日、每周X/每星期X、每月X号/每月X日等
 */
object NaturalLanguageTodoParser {

    private const val NUM_1_12 = "(?:1[0-2]|0?[1-9]|十[一二12]?|[一二三四五六七八九])"
    private const val NUM_1_31 =
        "(?:3[01]|[12][0-9]|0?[1-9]|三十[一1]?|二十[一二三四五六七八九1-9]?|十[一二三四五六七八九1-9]?|[一二三四五六七八九])"
    private const val NUM_0_23 =
        "(?:2[0-3]|[01]?[0-9]|二十[一二三1-3]?|十[一二三四五六七八九1-9]?|[零〇一二两兩三四五六七八九])"
    private const val NUM_0_59 =
        "(?:[0-5]?[0-9]|[二三四五2-5]十[一二三四五六七八九1-9]?|十[一二三四五六七八九1-9]?|[零〇][一二三四五六七八九0-9]|[零〇一二两兩三四五六七八九])"
    private const val BARE_MINUTE =
        "(?:[0-5][0-9]|[零〇][一二三四五六七八九0-9]|[二三四五2-5]十[一二三四五六七八九1-9]?|十[一二三四五六七八九1-9]?)"
    private const val REL_NUM =
        "(?:[0-9]{1,3}|[一二两兩三四五六七八九]?百(?:[零〇][一二三四五六七八九]|[一二三四五六七八九]十[一二三四五六七八九]?|十[一二三四五六七八九]?)?|[二三四五六七八九2-9]十[一二三四五六七八九1-9]?|十[一二三四五六七八九1-9]?|[一二两兩三四五六七八九])"

    private const val PERIOD_WITH_CLOCK =
        "(凌晨|清晨|清早|一大早|大早|早上|早晨|早间|早|上午|中午|正午|午间|下午|午后|傍晚|黄昏|晚上|晚间|夜里|深夜|半夜|晚)"
    private const val UNIT_LOOKAHEAD_GUARD =
        "(?![个位次天月年周点时块元毛件本份张杯瓶盒袋套台辆项条小时])"

    // 1. 相对时间正则
    private val relativeHalfHourRegex = Regex("(?:过\\s*)?半(?:个)?(?:小时|钟头)(?:以)?后")
    private val relativeQuarterHourRegex = Regex("(?:过\\s*)?一刻钟(?:以)?后")
    private val relativeHourAndHalfRegex = Regex("(?:过\\s*)?($REL_NUM)\\s*(?:个)?半\\s*(?:小时|钟头)(?:以)?后")
    private val relativeDecimalHourRegex = Regex("(?:过\\s*)?(\\d{1,2})\\.5\\s*(?:个)?(?:小时|钟头)(?:以)?后")
    private val relativeMinutesRegex = Regex("(?:过\\s*)?($REL_NUM)\\s*(?:分钟|分)(?:以)?后")
    private val relativeHoursRegex = Regex("(?:过\\s*)?($REL_NUM)\\s*(?:个小时|小时|个钟头|钟头|时)(?:以)?后")

    // 2. 重复周期正则
    private val repeatDailyRegex = Regex("(?:每天|每日)")
    private val repeatWeekdaysRegex = Regex("(?:每个工作日|每工作日|工作日)")
    private val repeatWeeklyRegex = Regex("(?:每周|每星期|每礼拜)([一二三四五六日天])?")
    private val repeatMonthlyRegex = Regex("每月(?:($NUM_1_31)[号日])?")

    // 3. 明确日期与日期词正则
    private val monthDayRegex = Regex("(?<!\\d)($NUM_1_12)月($NUM_1_31)[日号]")
    private val nextMonthDayRegex = Regex("(?:下个月|下月)($NUM_1_31)[日号]")
    private val dayKeywordRegex = Regex(
        "(大后天|后天|今早|今晨|今下午|今晚|今天|今日|明早|明晨|明下午|明晚|明天|明日|" +
            "下(?:个)?(?:周|星期|礼拜)([一二三四五六日天])|" +
            "(?:本周|这周|本星期|这星期|周|星期|礼拜)([一二三四五六日天]))"
    )

    // 4. 具体钟点正则（先匹配 半/一刻/三刻/整 与显式 分，彻底规避“8点半”分支遮挡 Bug）
    private val clockRegex = Regex(
        "(?:$PERIOD_WITH_CLOCK\\s*)?" +
            "(?<!\\d)($NUM_0_23)" +
            "(?:" +
            "[:：]([0-5]?[0-9])" +
            "|" +
            "(?:点钟|点|时)\\s*(半|一刻|三刻|整)" +
            "|" +
            "(?:点钟|点|时)\\s*($NUM_0_59)\\s*分(?:钟)?" +
            "|" +
            "(?:点钟|点|时)\\s*($BARE_MINUTE)$UNIT_LOOKAHEAD_GUARD" +
            "|" +
            "(?:点钟|点|时)" +
            ")"
    )

    // 5. 无具体钟点时的独立时段词（避免误匹配单字“早/晚”以及“下午茶”）
    private val standalonePeriodRegex =
        Regex("(凌晨|清晨|清早|一大早|大早|早上|早晨|上午|中午|正午|下午(?!茶)|傍晚|黄昏|晚上|夜里|深夜|半夜)")

    private val leadingConnectorRegex = Regex("^(?:在|于)\\s+")

    fun parse(
        input: String,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ParsedTodoSuggestion? {
        val text = input.trim()
        if (text.length < 2) return null

        val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
        var working = text

        // 1. 相对时间：半小时后 / 一刻钟后 / 一个半小时后 / X分钟后 / X小时后
        parseRelativeTime(working, text, now, nowMillis, zoneId)?.let { return it }

        // 2. 重复周期识别
        var repeat = RepeatRule.NONE
        var targetDate: LocalDate? = null
        var hasTimeSignal = false
        var explicitMonthlyDay: Int? = null

        repeatDailyRegex.find(working)?.let { m ->
            repeat = RepeatRule.DAILY
            hasTimeSignal = true
            working = removeMatch(working, m.range)
        }
        if (repeat == RepeatRule.NONE) {
            repeatWeekdaysRegex.find(working)?.let { m ->
                repeat = RepeatRule.WEEKDAYS
                hasTimeSignal = true
                working = removeMatch(working, m.range)
            }
        }
        if (repeat == RepeatRule.NONE) {
            repeatWeeklyRegex.find(working)?.let { m ->
                repeat = RepeatRule.WEEKLY
                hasTimeSignal = true
                val dow = parseChineseDayOfWeek(m.groupValues[1])
                if (dow != null) {
                    targetDate = now.toLocalDate().with(TemporalAdjusters.nextOrSame(dow))
                }
                working = removeMatch(working, m.range)
            }
        }
        if (repeat == RepeatRule.NONE) {
            repeatMonthlyRegex.find(working)?.let { m ->
                repeat = RepeatRule.MONTHLY
                hasTimeSignal = true
                val day = parseChineseOrArabicInt(m.groupValues[1])?.takeIf { it in 1..31 }
                if (day != null) {
                    explicitMonthlyDay = day
                    targetDate = resolveMonthlyDate(now.toLocalDate(), day)
                }
                working = removeMatch(working, m.range)
            }
        }

        // 3. 日期识别：X月X日(号) / 下个月X号 / 今天/今晚/明早/明天/后天/大后天/周X/下周X
        var periodHintFromDay = ""

        monthDayRegex.find(working)?.let { m ->
            val month = parseChineseOrArabicInt(m.groupValues[1])
            val day = parseChineseOrArabicInt(m.groupValues[2])
            if (month != null && day != null && month in 1..12 && day in 1..31) {
                val today = now.toLocalDate()
                val thisYearMax = YearMonth.of(today.year, month).lengthOfMonth()
                if (day <= thisYearMax) {
                    var candidate = LocalDate.of(today.year, month, day)
                    if (candidate.isBefore(today)) {
                        val nextYearMax = YearMonth.of(today.year + 1, month).lengthOfMonth()
                        candidate = LocalDate.of(today.year + 1, month, day.coerceAtMost(nextYearMax))
                    }
                    targetDate = candidate
                    hasTimeSignal = true
                    working = removeMatch(working, m.range)
                }
            }
        }

        if (targetDate == null) {
            nextMonthDayRegex.find(working)?.let { m ->
                val day = parseChineseOrArabicInt(m.groupValues[1])
                if (day != null && day in 1..31) {
                    val nextMonth = YearMonth.from(now.toLocalDate()).plusMonths(1)
                    targetDate = nextMonth.atDay(day.coerceAtMost(nextMonth.lengthOfMonth()))
                    hasTimeSignal = true
                    working = removeMatch(working, m.range)
                }
            }
        }

        if (targetDate == null) {
            dayKeywordRegex.find(working)?.let { m ->
                val kw = m.groupValues[1]
                val today = now.toLocalDate()
                val parsedDate = when {
                    kw == "大后天" -> today.plusDays(3)
                    kw == "后天" -> today.plusDays(2)
                    kw == "今早" || kw == "今晨" -> {
                        periodHintFromDay = "早上"
                        today
                    }
                    kw == "今下午" -> {
                        periodHintFromDay = "下午"
                        today
                    }
                    kw == "今晚" -> {
                        periodHintFromDay = "晚上"
                        today
                    }
                    kw == "今天" || kw == "今日" -> today
                    kw == "明早" || kw == "明晨" -> {
                        periodHintFromDay = "早上"
                        today.plusDays(1)
                    }
                    kw == "明下午" -> {
                        periodHintFromDay = "下午"
                        today.plusDays(1)
                    }
                    kw == "明晚" -> {
                        periodHintFromDay = "晚上"
                        today.plusDays(1)
                    }
                    kw == "明天" || kw == "明日" -> today.plusDays(1)
                    kw.startsWith("下") -> {
                        val dow = parseChineseDayOfWeek(m.groupValues[2])
                        if (dow != null) {
                            today.plusWeeks(1)
                                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                                .with(TemporalAdjusters.nextOrSame(dow))
                        } else {
                            today.plusWeeks(1)
                        }
                    }
                    else -> {
                        val dow = parseChineseDayOfWeek(m.groupValues[3])
                        if (dow != null) today.with(TemporalAdjusters.nextOrSame(dow)) else null
                    }
                }
                if (parsedDate != null) {
                    targetDate = parsedDate
                    hasTimeSignal = true
                    working = removeMatch(working, m.range)
                }
            }
        }

        // 4. 具体钟点识别
        var hour: Int? = null
        var minute = 0
        var rawClockHour: Int? = null
        var resolvedPeriod = ""
        var eveningMidnightRollDay = false

        val clockMatch = clockRegex.findAll(working).firstOrNull { m ->
            !isLikelyNonTimeYiDian(working, m, periodHintFromDay, targetDate, repeat)
        }
        clockMatch?.let { m ->
            val periodRaw = m.groupValues[1]
            val parsedHour = parseChineseOrArabicInt(m.groupValues[2])
            if (parsedHour != null && parsedHour in 0..23) {
                val colonMin = m.groupValues[3]
                val wordMin = m.groupValues[4]
                val explicitMin = m.groupValues[5]
                val bareMin = m.groupValues[6]

                val parsedMinute = when {
                    colonMin.isNotBlank() -> colonMin.toIntOrNull()
                    wordMin == "半" -> 30
                    wordMin == "一刻" -> 15
                    wordMin == "三刻" -> 45
                    wordMin == "整" -> 0
                    explicitMin.isNotBlank() -> parseChineseOrArabicInt(explicitMin)
                    bareMin.isNotBlank() -> parseChineseOrArabicInt(bareMin)
                    else -> 0
                }

                if (parsedMinute != null && parsedMinute in 0..59) {
                    val effectivePeriod = periodRaw.ifBlank { periodHintFromDay }
                    val (adjHour, rollNextDay) = adjustHourForPeriod(parsedHour, effectivePeriod)
                    hour = adjHour
                    minute = parsedMinute
                    rawClockHour = parsedHour
                    resolvedPeriod = effectivePeriod
                    eveningMidnightRollDay = rollNextDay
                    hasTimeSignal = true
                    working = removeMatch(working, m.range)
                }
            }
        }

        // 5. 无具体钟点时的独立时段词（如“明天下午看牙”、“明天中午开会”）
        var standalonePeriod = ""
        if (hour == null) {
            standalonePeriodRegex.find(working)?.let { m ->
                standalonePeriod = m.groupValues[1]
                hasTimeSignal = true
                working = removeMatch(working, m.range)
            }
        }

        if (!hasTimeSignal) return null

        val effectivePeriod = when {
            resolvedPeriod.isNotBlank() -> resolvedPeriod
            standalonePeriod.isNotBlank() -> standalonePeriod
            periodHintFromDay.isNotBlank() -> periodHintFromDay
            else -> ""
        }

        val resolvedHour = hour ?: defaultHourForPeriod(effectivePeriod)
        var resolvedDate = targetDate ?: now.toLocalDate()
        if (eveningMidnightRollDay) {
            resolvedDate = resolvedDate.plusDays(1)
        }

        var targetZdt = resolvedDate.atTime(resolvedHour, minute).atZone(zoneId)

        // 若目标时间已过，根据是否指明日期/时段/重复规则合理向后推算
        if (!targetZdt.isAfter(now)) {
            targetZdt = when {
                targetDate == null && repeat == RepeatRule.NONE -> {
                    val rh = rawClockHour
                    if (rh != null && effectivePeriod.isBlank() && rh in 1..6) {
                        val pmCandidate = targetZdt.withHour(rh + 12)
                        if (pmCandidate.isAfter(now)) pmCandidate else pmCandidate.plusDays(1)
                    } else {
                        targetZdt.plusDays(1)
                    }
                }
                repeat == RepeatRule.DAILY -> targetZdt.plusDays(1)
                repeat == RepeatRule.WEEKDAYS -> targetZdt.plusDays(1)
                repeat == RepeatRule.WEEKLY -> targetZdt.plusWeeks(1)
                repeat == RepeatRule.MONTHLY -> {
                    val nextMonth = YearMonth.from(targetZdt.toLocalDate()).plusMonths(1)
                    val desiredDay = explicitMonthlyDay ?: targetZdt.dayOfMonth
                    nextMonth.atDay(desiredDay.coerceAtMost(nextMonth.lengthOfMonth()))
                        .atTime(resolvedHour, minute)
                        .atZone(zoneId)
                }
                else -> targetZdt
            }
        }

        if (repeat == RepeatRule.WEEKDAYS) {
            while (targetZdt.dayOfWeek == DayOfWeek.SATURDAY || targetZdt.dayOfWeek == DayOfWeek.SUNDAY) {
                targetZdt = targetZdt.plusDays(1)
            }
        }

        val dueMillis = targetZdt.toInstant().toEpochMilli()
        val cleaned = cleanRemainingTitle(working, text)
        val timeLabel = DateTimeUtil.formatDueLabel(dueMillis, nowMillis, zoneId)
        val summary = if (repeat != RepeatRule.NONE) "$timeLabel · ${repeat.label}" else timeLabel

        return ParsedTodoSuggestion(
            cleanedTitle = cleaned,
            dueAtMillis = dueMillis,
            repeatRule = repeat,
            summaryText = summary
        )
    }

    /** 解析中文数字、阿拉伯数字及中阿混写整数（支持 0 ~ 999，如“三”、“两”、“十二”、“十五”、“零5”、“二十五”） */
    internal fun parseChineseOrArabicInt(raw: String): Int? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        if (s.all { it in '0'..'9' }) return s.toIntOrNull()

        val stripped = if (s.length > 1 && (s[0] == '零' || s[0] == '〇')) s.substring(1) else s
        if (stripped.all { it in '0'..'9' }) return stripped.toIntOrNull()

        var total = 0
        var current: Int? = null
        var prevAsciiDigit = false
        var consumedAny = false

        for (ch in stripped) {
            when (ch) {
                '百' -> {
                    val mult = current ?: 1
                    total += mult * 100
                    current = null
                    prevAsciiDigit = false
                    consumedAny = true
                }
                '十' -> {
                    val mult = current ?: 1
                    total += mult * 10
                    current = null
                    prevAsciiDigit = false
                    consumedAny = true
                }
                else -> {
                    val d = singleDigitValue(ch) ?: return null
                    val isAscii = ch in '0'..'9'
                    current = when {
                        current == null -> d
                        prevAsciiDigit && isAscii -> current * 10 + d
                        total > 0 && current == 0 -> d
                        else -> return null
                    }
                    prevAsciiDigit = isAscii
                    consumedAny = true
                }
            }
        }
        if (!consumedAny) return null
        return total + (current ?: 0)
    }

    private fun singleDigitValue(ch: Char): Int? = when (ch) {
        in '0'..'9' -> ch - '0'
        '零', '〇' -> 0
        '一' -> 1
        '二', '两', '兩' -> 2
        '三' -> 3
        '四' -> 4
        '五' -> 5
        '六' -> 6
        '七' -> 7
        '八' -> 8
        '九' -> 9
        else -> null
    }

    private fun parseRelativeTime(
        working: String,
        originalText: String,
        now: ZonedDateTime,
        nowMillis: Long,
        zoneId: ZoneId
    ): ParsedTodoSuggestion? {
        relativeHourAndHalfRegex.find(working)?.let { m ->
            val hrs = parseChineseOrArabicInt(m.groupValues[1]) ?: return@let
            if (hrs in 1..47) {
                val target = now.plusMinutes(hrs * 60L + 30L).withSecond(0).withNano(0).toInstant().toEpochMilli()
                return buildRelativeSuggestion(working, originalText, m.range, target, nowMillis, zoneId)
            }
        }
        relativeDecimalHourRegex.find(working)?.let { m ->
            val hrs = m.groupValues[1].toIntOrNull() ?: return@let
            if (hrs in 0..47) {
                val target = now.plusMinutes(hrs * 60L + 30L).withSecond(0).withNano(0).toInstant().toEpochMilli()
                return buildRelativeSuggestion(working, originalText, m.range, target, nowMillis, zoneId)
            }
        }
        relativeHalfHourRegex.find(working)?.let { m ->
            val target = now.plusMinutes(30L).withSecond(0).withNano(0).toInstant().toEpochMilli()
            return buildRelativeSuggestion(working, originalText, m.range, target, nowMillis, zoneId)
        }
        relativeQuarterHourRegex.find(working)?.let { m ->
            val target = now.plusMinutes(15L).withSecond(0).withNano(0).toInstant().toEpochMilli()
            return buildRelativeSuggestion(working, originalText, m.range, target, nowMillis, zoneId)
        }
        relativeMinutesRegex.find(working)?.let { m ->
            val mins = parseChineseOrArabicInt(m.groupValues[1]) ?: return@let
            if (mins in 1..720) {
                val target = now.plusMinutes(mins.toLong()).withSecond(0).withNano(0).toInstant().toEpochMilli()
                return buildRelativeSuggestion(working, originalText, m.range, target, nowMillis, zoneId)
            }
        }
        relativeHoursRegex.find(working)?.let { m ->
            val hrs = parseChineseOrArabicInt(m.groupValues[1]) ?: return@let
            if (hrs in 1..48) {
                val target = now.plusHours(hrs.toLong()).withSecond(0).withNano(0).toInstant().toEpochMilli()
                return buildRelativeSuggestion(working, originalText, m.range, target, nowMillis, zoneId)
            }
        }
        return null
    }

    private fun buildRelativeSuggestion(
        working: String,
        originalText: String,
        matchRange: IntRange,
        targetMillis: Long,
        nowMillis: Long,
        zoneId: ZoneId
    ): ParsedTodoSuggestion {
        val cleaned = cleanRemainingTitle(removeMatch(working, matchRange), originalText)
        return ParsedTodoSuggestion(
            cleanedTitle = cleaned,
            dueAtMillis = targetMillis,
            repeatRule = RepeatRule.NONE,
            summaryText = DateTimeUtil.formatDueLabel(targetMillis, nowMillis, zoneId)
        )
    }

    private fun resolveMonthlyDate(today: LocalDate, day: Int): LocalDate {
        val thisMonth = YearMonth.from(today)
        val candidate = thisMonth.atDay(day.coerceAtMost(thisMonth.lengthOfMonth()))
        return if (candidate.isBefore(today)) {
            val nextMonth = thisMonth.plusMonths(1)
            nextMonth.atDay(day.coerceAtMost(nextMonth.lengthOfMonth()))
        } else {
            candidate
        }
    }

    private fun adjustHourForPeriod(rawHour: Int, period: String): Pair<Int, Boolean> {
        return when (period) {
            "凌晨", "半夜" -> {
                val h = if (rawHour == 12) 0 else rawHour
                h.coerceIn(0, 23) to false
            }
            "深夜", "夜里" -> {
                val h = when {
                    rawHour == 12 -> 0
                    rawHour in 7..11 -> rawHour + 12
                    else -> rawHour
                }
                h.coerceIn(0, 23) to false
            }
            "晚上", "晚间", "晚" -> {
                when {
                    rawHour == 12 -> 0 to true
                    rawHour in 1..11 -> (rawHour + 12) to false
                    else -> rawHour.coerceIn(0, 23) to false
                }
            }
            "下午", "午后", "傍晚", "黄昏" -> {
                val h = if (rawHour in 1..11) rawHour + 12 else rawHour
                h.coerceIn(0, 23) to false
            }
            "中午", "正午", "午间" -> {
                val h = if (rawHour in 1..4) rawHour + 12 else rawHour
                h.coerceIn(0, 23) to false
            }
            else -> rawHour.coerceIn(0, 23) to false
        }
    }

    private fun defaultHourForPeriod(period: String): Int = when (period) {
        "凌晨", "半夜", "深夜", "夜里" -> 1
        "早上", "早晨", "清晨", "清早", "一大早", "大早", "早间", "早" -> 8
        "上午" -> 9
        "中午", "正午", "午间" -> 12
        "下午", "午后" -> 14
        "傍晚", "黄昏" -> 18
        "晚上", "晚间", "晚" -> 20
        else -> 9
    }

    /** 过滤“买一点水果 / 喝一点点奶茶 / 差一点”等口语量词误判为 1 点 */
    private fun isLikelyNonTimeYiDian(
        working: String,
        match: MatchResult,
        periodHintFromDay: String,
        targetDate: LocalDate?,
        repeat: RepeatRule
    ): Boolean {
        if (match.groupValues[2] != "一") return false
        val hasExplicitPeriod = match.groupValues[1].isNotBlank() || periodHintFromDay.isNotBlank()
        val hasExplicitMin = match.groupValues[3].isNotBlank() ||
            match.groupValues[4].isNotBlank() ||
            match.groupValues[5].isNotBlank() ||
            match.groupValues[6].isNotBlank() ||
            match.value.contains("点钟")
        if (hasExplicitPeriod || hasExplicitMin || targetDate != null || repeat != RepeatRule.NONE) {
            return false
        }
        val prevChar = if (match.range.first > 0) working[match.range.first - 1] else null
        val nextText = working.substring(match.range.last + 1)
        val prevQuantifierCue = prevChar != null && prevChar in "买喝吃有差好快慢早晚多少大小轻重远近高低一再"
        val nextQuantifierCue = nextText.startsWith("点") ||
            nextText.startsWith("儿") ||
            nextText.startsWith("东西") ||
            nextText.startsWith("水") ||
            nextText.startsWith("菜") ||
            nextText.startsWith("钱")
        return prevQuantifierCue || nextQuantifierCue
    }

    private fun removeMatch(source: String, range: IntRange): String {
        val before = source.substring(0, range.first)
        val after = source.substring(range.last + 1)
        return "$before $after"
    }

    private fun cleanRemainingTitle(working: String, fallbackOriginal: String): String {
        var cleaned = working
            .replace(Regex("\\s+"), " ")
            .trim(' ', '\t', '，', ',', '：', ':', '、', '；', ';', '-', '—', '·', '。', '.')
        cleaned = leadingConnectorRegex.replace(cleaned, "").trim()
        // 清理类似“明天下午3点的会议”移除时间后残留的开头“的”
        if (cleaned.startsWith("的") && cleaned.length > 1) {
            cleaned = cleaned.removePrefix("的").trim()
        }
        // 清理“在明天下午3点开会”移除时间后紧邻开头的孤立“在”/“于”
        if ((cleaned.startsWith("在 ") || cleaned.startsWith("于 ")) && cleaned.length > 2) {
            cleaned = cleaned.substring(2).trim()
        }
        return cleaned.trim(' ', '，', ',', '：', ':', '、', '；', ';', '-', '—', '·').ifBlank { fallbackOriginal }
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
