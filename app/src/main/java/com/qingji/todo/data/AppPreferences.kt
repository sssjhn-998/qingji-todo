package com.qingji.todo.data

import android.content.Context

/**
 * 本地偏好设置（灵动岛、临期倒计时、锁屏待办、小组件透明度/分组、vivo 后台确认、OTA 升级源）
 */
object AppPreferences {
    private const val PREFS_NAME = "qingji_prefs"
    private const val KEY_DYNAMIC_ISLAND_ENABLED = "dynamic_island_enabled"
    private const val KEY_DYNAMIC_ISLAND_PRE_ALERT = "dynamic_island_pre_alert"
    private const val KEY_ISLAND_TOP_OFFSET_DP = "island_top_offset_dp"
    private const val KEY_LOCK_SCREEN_TODO_ENABLED = "lock_screen_todo_enabled"
    private const val KEY_EXCLUDE_FROM_RECENTS = "exclude_from_recents"
    private const val KEY_WIDGET_OPACITY_PERCENT = "widget_opacity_percent"
    private const val KEY_WIDGET_CATEGORY_FILTER = "widget_category_filter"
    private const val KEY_VIVO_BG_CONFIRMED = "vivo_bg_confirmed"
    private const val KEY_OTA_FEED_URL = "ota_feed_url"
    private const val KEY_OTA_AUTO_PUSH = "ota_auto_push"
    private const val KEY_OTA_LAST_NOTIFIED_VERSION = "ota_last_notified_version"
    private const val KEY_CALENDAR_DEFAULT_SYNC = "calendar_default_sync"
    private const val KEY_CALENDAR_SELECTED_ID = "calendar_selected_id"
    const val DEFAULT_OTA_FEED_URL = "https://sssjhn-998.github.io/qingji-todo/version.json"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isDynamicIslandEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_DYNAMIC_ISLAND_ENABLED, true)

    fun setDynamicIslandEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_DYNAMIC_ISLAND_ENABLED, enabled).apply()
    }

    fun isDynamicIslandPreAlertEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_DYNAMIC_ISLAND_PRE_ALERT, true)

    fun setDynamicIslandPreAlertEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_DYNAMIC_ISLAND_PRE_ALERT, enabled).apply()
    }

    /** 灵动岛垂直微调偏移（dp，默认 0 表示严格对齐系统 DisplayCutout 挖孔中心） */
    fun getIslandTopOffsetDp(context: Context): Int =
        prefs(context).getInt(KEY_ISLAND_TOP_OFFSET_DP, 0).coerceIn(-8, 16)

    fun setIslandTopOffsetDp(context: Context, offsetDp: Int) {
        prefs(context).edit().putInt(KEY_ISLAND_TOP_OFFSET_DP, offsetDp.coerceIn(-8, 16)).apply()
    }

    fun isLockScreenTodoEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_LOCK_SCREEN_TODO_ENABLED, true)

    fun setLockScreenTodoEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_LOCK_SCREEN_TODO_ENABLED, enabled).apply()
    }

    /** 隐藏最近任务卡片，防止日常清理后台时误划掉轻记待办导致锁屏小组件掉线 */
    fun isExcludeFromRecents(context: Context): Boolean =
        prefs(context).getBoolean(KEY_EXCLUDE_FROM_RECENTS, true)

    fun setExcludeFromRecents(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_EXCLUDE_FROM_RECENTS, enabled).apply()
    }

    /** 100 = 纯净不透明, 85 = 轻透, 70 = 通透毛玻璃感 */
    fun getWidgetOpacityPercent(context: Context): Int =
        prefs(context).getInt(KEY_WIDGET_OPACITY_PERCENT, 100).coerceIn(65, 100)

    fun setWidgetOpacityPercent(context: Context, percent: Int) {
        prefs(context).edit().putInt(KEY_WIDGET_OPACITY_PERCENT, percent.coerceIn(65, 100)).apply()
    }

    /** "ALL" 或 TodoCategory.name */
    fun getWidgetCategoryFilter(context: Context): String =
        prefs(context).getString(KEY_WIDGET_CATEGORY_FILTER, "ALL") ?: "ALL"

    fun setWidgetCategoryFilter(context: Context, filter: String) {
        prefs(context).edit().putString(KEY_WIDGET_CATEGORY_FILTER, filter).apply()
    }

    fun isVivoBackgroundConfirmed(context: Context): Boolean =
        prefs(context).getBoolean(KEY_VIVO_BG_CONFIRMED, false)

    fun setVivoBackgroundConfirmed(context: Context, confirmed: Boolean) {
        prefs(context).edit().putBoolean(KEY_VIVO_BG_CONFIRMED, confirmed).apply()
    }

    fun getOtaFeedUrl(context: Context): String {
        val saved = prefs(context).getString(KEY_OTA_FEED_URL, null)?.trim()
        if (saved.isNullOrEmpty()) return DEFAULT_OTA_FEED_URL
        // 自动自愈旧版 jsDelivr / 临时固定版本链接，统一升级至 GitHub Pages 零延迟永久地址
        if (saved.contains("sssjhn-998/qingji-todo", ignoreCase = true) && !saved.startsWith("https://sssjhn-998.github.io/", ignoreCase = true)) {
            setOtaFeedUrl(context, DEFAULT_OTA_FEED_URL)
            return DEFAULT_OTA_FEED_URL
        }
        return saved
    }

    fun setOtaFeedUrl(context: Context, url: String) {
        prefs(context).edit().putString(KEY_OTA_FEED_URL, url.trim()).apply()
    }

    fun isOtaAutoPushEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_OTA_AUTO_PUSH, true)

    fun setOtaAutoPushEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_OTA_AUTO_PUSH, enabled).apply()
    }

    fun getLastNotifiedOtaVersion(context: Context): Int =
        prefs(context).getInt(KEY_OTA_LAST_NOTIFIED_VERSION, 0)

    fun setLastNotifiedOtaVersion(context: Context, versionCode: Int) {
        prefs(context).edit().putInt(KEY_OTA_LAST_NOTIFIED_VERSION, versionCode).apply()
    }

    /** 新建定时待办是否默认勾选同步到系统日历 */
    fun isCalendarDefaultSyncEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_CALENDAR_DEFAULT_SYNC, false)

    fun setCalendarDefaultSyncEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_CALENDAR_DEFAULT_SYNC, enabled).apply()
    }

    /** 用户指定的目标系统日历 ID（-1L 表示自动挑选可见主日历） */
    fun getSelectedCalendarId(context: Context): Long =
        prefs(context).getLong(KEY_CALENDAR_SELECTED_ID, -1L)

    fun setSelectedCalendarId(context: Context, calendarId: Long) {
        prefs(context).edit().putLong(KEY_CALENDAR_SELECTED_ID, calendarId).apply()
    }
}
