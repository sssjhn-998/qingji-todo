package com.qingji.todo

import com.qingji.todo.data.RepeatRule
import com.qingji.todo.reminder.CalendarSyncManager
import com.qingji.todo.reminder.SystemAlarmHelper
import com.qingji.todo.util.NaturalLanguageTodoParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Calendar

class NaturalLanguageTodoParserTest {

    // 固定基准时间：2026-12-05（周六）10:00:00 Asia/Shanghai
    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val baseDateTime: LocalDateTime = LocalDateTime.of(2026, 12, 5, 10, 0)
    private val baseNowMillis: Long = baseDateTime.atZone(zone).toInstant().toEpochMilli()

    private fun parse(input: String, now: LocalDateTime = baseDateTime) =
        NaturalLanguageTodoParser.parse(
            input = input,
            nowMillis = now.atZone(zone).toInstant().toEpochMilli(),
            zoneId = zone
        )

    private fun toLocalDateTime(millis: Long): LocalDateTime =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime()

    // ==================== 截图核心回归用例 ====================

    @Test
    fun test01_screenshotBug_tomorrowMorningChineseThreeOClock() {
        val res = parse("明天上午三点开会")
        assertNotNull(res)
        assertEquals("开会", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 6, 3, 0), toLocalDateTime(res.dueAtMillis))
        assertEquals(RepeatRule.NONE, res.repeatRule)
        assertEquals("明天 03:00", res.summaryText)
        assertEquals("明天 03:00 · 开会", res.previewLabel("明天上午三点开会"))
    }

    @Test
    fun test02_tonight8HalfPickUpPackage_fixesBranchOrderBug() {
        val res = parse("今晚8点半取快递")
        assertNotNull(res)
        assertEquals("取快递", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 5, 20, 30), toLocalDateTime(res.dueAtMillis))
        assertEquals(RepeatRule.NONE, res.repeatRule)
    }

    @Test
    fun test03_afternoonChineseThreeHalfMeeting() {
        val res = parse("下午三点半开会")
        assertNotNull(res)
        assertEquals("开会", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 5, 15, 30), toLocalDateTime(res.dueAtMillis))
    }

    // ==================== 相对时间用例 ====================

    @Test
    fun test04_halfHourLaterTurnOffStove() {
        val res = parse("半小时后关火")
        assertNotNull(res)
        assertEquals("关火", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 5, 10, 30), toLocalDateTime(res.dueAtMillis))
    }

    @Test
    fun test05_twoChineseHoursLaterTakeMedicine() {
        val res = parse("两小时后吃药")
        assertNotNull(res)
        assertEquals("吃药", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 5, 12, 0), toLocalDateTime(res.dueAtMillis))
    }

    @Test
    fun test06_twoArabicGeHoursLaterReview() {
        val res = parse("2个小时后复查")
        assertNotNull(res)
        assertEquals("复查", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 5, 12, 0), toLocalDateTime(res.dueAtMillis))
    }

    @Test
    fun test07_thirtyChineseMinutesLaterCollectClothes() {
        val res = parse("三十分钟后收衣服")
        assertNotNull(res)
        assertEquals("收衣服", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 5, 10, 30), toLocalDateTime(res.dueAtMillis))
    }

    @Test
    fun test08_fifteenArabicMinutesLaterCallBack() {
        val res = parse("15分钟后回电话")
        assertNotNull(res)
        assertEquals("回电话", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 5, 10, 15), toLocalDateTime(res.dueAtMillis))
    }

    @Test
    fun test09_oneAndHalfHourLaterDeparture() {
        val res = parse("一个半小时后出发")
        assertNotNull(res)
        assertEquals("出发", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 5, 11, 30), toLocalDateTime(res.dueAtMillis))
    }

    // ==================== 重复规则与中文日期用例 ====================

    @Test
    fun test10_everyWednesdayAfternoonTwoHalfWeeklySync() {
        val res = parse("每周三下午两点半周会")
        assertNotNull(res)
        assertEquals("周会", res!!.cleanedTitle)
        assertEquals(RepeatRule.WEEKLY, res.repeatRule)
        // 2026-12-05 是周六，下一个周三是 2026-12-09
        assertEquals(LocalDateTime.of(2026, 12, 9, 14, 30), toLocalDateTime(res.dueAtMillis))
    }

    @Test
    fun test11_december8MorningTenQuarterCheckup() {
        val res = parse("12月8日上午十点一刻体检")
        assertNotNull(res)
        assertEquals("体检", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 8, 10, 15), toLocalDateTime(res.dueAtMillis))
    }

    @Test
    fun test12_monthlyChinese15thPayRent() {
        val res = parse("每月十五号交房租")
        assertNotNull(res)
        assertEquals("交房租", res!!.cleanedTitle)
        assertEquals(RepeatRule.MONTHLY, res.repeatRule)
        assertEquals(LocalDateTime.of(2026, 12, 15, 9, 0), toLocalDateTime(res.dueAtMillis))
    }

    @Test
    fun test13_chineseMonthAndDayWithEveningEightFifteen() {
        val res = parse("十二月八号晚上八点十五看电影")
        assertNotNull(res)
        assertEquals("看电影", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 8, 20, 15), toLocalDateTime(res.dueAtMillis))
    }

    @Test
    fun test14_nextMonthChineseTenPayCreditCard() {
        val res = parse("下个月十号还信用卡")
        assertNotNull(res)
        assertEquals("还信用卡", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2027, 1, 10, 9, 0), toLocalDateTime(res.dueAtMillis))
    }

    // ==================== 钟点格式与 12 小时边界用例 ====================

    @Test
    fun test15_nineZeroFiveMixedArabicChineseMinute() {
        val res = parse("明天9点零5分起床")
        assertNotNull(res)
        assertEquals("起床", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 6, 9, 5), toLocalDateTime(res.dueAtMillis))
    }

    @Test
    fun test16_eightThreeQuartersDeparture() {
        val res = parse("明天8点三刻出门")
        assertNotNull(res)
        assertEquals("出门", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 6, 8, 45), toLocalDateTime(res.dueAtMillis))
    }

    @Test
    fun test17_colonFormatsHalfAndFullWidth() {
        val res1 = parse("明天14:30代码评审")
        assertNotNull(res1)
        assertEquals("代码评审", res1!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 6, 14, 30), toLocalDateTime(res1.dueAtMillis))

        val res2 = parse("明天14：30上线发布")
        assertNotNull(res2)
        assertEquals("上线发布", res2!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 6, 14, 30), toLocalDateTime(res2.dueAtMillis))
    }

    @Test
    fun test18_earlyMorningTwelveIsMidnightZeroZero() {
        val res = parse("明天凌晨12点抢票")
        assertNotNull(res)
        assertEquals("抢票", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 6, 0, 0), toLocalDateTime(res.dueAtMillis))
    }

    @Test
    fun test19_noonTwelveSharpLunch() {
        val res = parse("明天中午12点整吃午饭")
        assertNotNull(res)
        assertEquals("吃午饭", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 6, 12, 0), toLocalDateTime(res.dueAtMillis))
    }

    // ==================== 独立时段默认值与复杂日期词 ====================

    @Test
    fun test20_tomorrowAfternoonNoClockUses1400() {
        val res = parse("明天下午看牙")
        assertNotNull(res)
        assertEquals("看牙", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 6, 14, 0), toLocalDateTime(res.dueAtMillis))
    }

    @Test
    fun test21_tomorrowEveningNoClockUses2000() {
        val res = parse("明晚吃饭")
        assertNotNull(res)
        assertEquals("吃饭", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 6, 20, 0), toLocalDateTime(res.dueAtMillis))
    }

    @Test
    fun test22_dayAfterDayAfterTomorrowMorningRun() {
        val res = parse("大后天早上七点整跑步")
        assertNotNull(res)
        assertEquals("跑步", res!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 8, 7, 0), toLocalDateTime(res.dueAtMillis))
    }

    @Test
    fun test23_nextFridayAfternoonInterview() {
        val res = parse("下星期五下午四点面试")
        assertNotNull(res)
        assertEquals("面试", res!!.cleanedTitle)
        // 2026-12-05 是周六，下周一是 2026-12-07，下周五是 2026-12-11
        assertEquals(LocalDateTime.of(2026, 12, 11, 16, 0), toLocalDateTime(res.dueAtMillis))
    }

    @Test
    fun test24_pastClockRollsToNextReasonableTime() {
        // 基准 10:00，输入“三点开会”无时段无日期 -> 自动推算为今天 15:00
        val res1 = parse("三点开会")
        assertNotNull(res1)
        assertEquals("开会", res1!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 5, 15, 0), toLocalDateTime(res1.dueAtMillis))

        // 基准 10:00，输入“8点半打卡”已过 -> 自动顺延至明天 08:30
        val res2 = parse("8点半打卡")
        assertNotNull(res2)
        assertEquals("打卡", res2!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 6, 8, 30), toLocalDateTime(res2.dueAtMillis))
    }

    @Test
    fun test25_timeOnlyRetainsOriginalTitleAndPlainTextReturnsNull() {
        val onlyTime = parse("明天上午三点")
        assertNotNull(onlyTime)
        assertEquals("明天上午三点", onlyTime!!.cleanedTitle)
        assertEquals(LocalDateTime.of(2026, 12, 6, 3, 0), toLocalDateTime(onlyTime.dueAtMillis))

        assertNull(parse("买牛奶与全麦吐司"))
        assertNull(parse("买一点水果"))
        assertNull(parse("喝下午茶"))
    }

    @Test
    fun test26_dailyAndWeekdaysRepeatMappingAndCalendarRRuleAndAlarmDays() {
        val daily = parse("每天早上七点半背单词")
        assertNotNull(daily)
        assertEquals("背单词", daily!!.cleanedTitle)
        assertEquals(RepeatRule.DAILY, daily.repeatRule)
        assertEquals(LocalDateTime.of(2026, 12, 6, 7, 30), toLocalDateTime(daily.dueAtMillis))

        // Calendar RRULE 映射校验
        assertNull(CalendarSyncManager.toRRule(RepeatRule.NONE))
        assertEquals("FREQ=DAILY", CalendarSyncManager.toRRule(RepeatRule.DAILY))
        assertEquals("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR", CalendarSyncManager.toRRule(RepeatRule.WEEKDAYS))
        assertEquals("FREQ=WEEKLY", CalendarSyncManager.toRRule(RepeatRule.WEEKLY))
        assertEquals("FREQ=MONTHLY", CalendarSyncManager.toRRule(RepeatRule.MONTHLY))

        // SystemAlarmHelper 重复星期映射校验
        val wedMillis = LocalDate.of(2026, 12, 9).atTime(14, 30).atZone(zone).toInstant().toEpochMilli()
        assertNull(SystemAlarmHelper.mapRepeatRuleToAlarmDays(RepeatRule.NONE, wedMillis, zone))
        assertEquals(7, SystemAlarmHelper.mapRepeatRuleToAlarmDays(RepeatRule.DAILY, wedMillis, zone)?.size)
        assertEquals(
            listOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY),
            SystemAlarmHelper.mapRepeatRuleToAlarmDays(RepeatRule.WEEKDAYS, wedMillis, zone)
        )
        assertEquals(
            listOf(Calendar.WEDNESDAY),
            SystemAlarmHelper.mapRepeatRuleToAlarmDays(RepeatRule.WEEKLY, wedMillis, zone)
        )
        assertTrue(SystemAlarmHelper.mapRepeatRuleToAlarmDays(RepeatRule.MONTHLY, wedMillis, zone) == null)
    }
}
