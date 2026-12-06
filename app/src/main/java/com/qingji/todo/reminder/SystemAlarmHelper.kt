package com.qingji.todo.reminder

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import com.qingji.todo.data.RepeatRule
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.util.Calendar
import java.util.Locale

data class SystemAlarmResult(
    val launched: Boolean,
    val silent: Boolean,
    val timeText: String,
    val message: String
)

/**
 * 系统闹钟快捷写入助手（基于标准 AlarmClock.ACTION_SET_ALARM，兼容 vivo OriginOS 系统时钟）
 *
 * - 自动带入小时、分钟、待办标题（闹钟标签）与重复星期（每天 / 工作日 / 每周）
 * - 优先静默写入（EXTRA_SKIP_UI = true），若 ROM 限制或调用失败则自动降级打开系统时钟确认页
 */
object SystemAlarmHelper {

    /** 将 RepeatRule 映射为 AlarmClock.EXTRA_DAYS 所需的 Calendar 星期列表 */
    fun mapRepeatRuleToAlarmDays(
        repeatRule: RepeatRule,
        dueAtMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ArrayList<Int>? = when (repeatRule) {
        RepeatRule.DAILY -> arrayListOf(
            Calendar.SUNDAY,
            Calendar.MONDAY,
            Calendar.TUESDAY,
            Calendar.WEDNESDAY,
            Calendar.THURSDAY,
            Calendar.FRIDAY,
            Calendar.SATURDAY
        )
        RepeatRule.WEEKDAYS -> arrayListOf(
            Calendar.MONDAY,
            Calendar.TUESDAY,
            Calendar.WEDNESDAY,
            Calendar.THURSDAY,
            Calendar.FRIDAY
        )
        RepeatRule.WEEKLY -> {
            val dow = Instant.ofEpochMilli(dueAtMillis).atZone(zoneId).dayOfWeek
            arrayListOf(dayOfWeekToCalendarDay(dow))
        }
        RepeatRule.NONE, RepeatRule.MONTHLY -> null
    }

    fun setSystemAlarm(
        context: Context,
        title: String,
        dueAtMillis: Long,
        repeatRule: RepeatRule = RepeatRule.NONE,
        preferSilent: Boolean = true
    ): SystemAlarmResult {
        val zone = ZoneId.systemDefault()
        val zdt = Instant.ofEpochMilli(dueAtMillis).atZone(zone)
        val hour = zdt.hour
        val minute = zdt.minute
        val timeText = String.format(Locale.CHINA, "%02d:%02d", hour, minute)
        val label = title.trim().ifBlank { "轻记待办提醒" }
        val repeatDays = mapRepeatRuleToAlarmDays(repeatRule, dueAtMillis, zone)

        fun buildIntent(skipUi: Boolean): Intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, skipUi)
            putExtra(AlarmClock.EXTRA_VIBRATE, true)
            if (repeatDays != null) {
                putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, repeatDays)
            }
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        if (preferSilent) {
            val silentLaunched = tryStartActivity(context, buildIntent(skipUi = true))
            if (silentLaunched) {
                return SystemAlarmResult(
                    launched = true,
                    silent = true,
                    timeText = timeText,
                    message = "已添加到系统闹钟 $timeText"
                )
            }
        }

        val uiLaunched = tryStartActivity(context, buildIntent(skipUi = false))
        return if (uiLaunched) {
            SystemAlarmResult(
                launched = true,
                silent = false,
                timeText = timeText,
                message = "已打开系统时钟，请确认 $timeText 闹钟"
            )
        } else {
            SystemAlarmResult(
                launched = false,
                silent = false,
                timeText = timeText,
                message = "未找到系统时钟应用，无法添加闹钟"
            )
        }
    }

    private fun tryStartActivity(context: Context, intent: Intent): Boolean {
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun dayOfWeekToCalendarDay(dow: DayOfWeek): Int = when (dow) {
        DayOfWeek.SUNDAY -> Calendar.SUNDAY
        DayOfWeek.MONDAY -> Calendar.MONDAY
        DayOfWeek.TUESDAY -> Calendar.TUESDAY
        DayOfWeek.WEDNESDAY -> Calendar.WEDNESDAY
        DayOfWeek.THURSDAY -> Calendar.THURSDAY
        DayOfWeek.FRIDAY -> Calendar.FRIDAY
        DayOfWeek.SATURDAY -> Calendar.SATURDAY
    }
}
