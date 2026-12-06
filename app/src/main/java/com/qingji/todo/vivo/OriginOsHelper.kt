package com.qingji.todo.vivo

import android.Manifest
import android.app.ActivityManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.qingji.todo.data.AppPreferences
import com.qingji.todo.island.IslandAccessibilityService
import com.qingji.todo.lockscreen.LockScreenTodoManager
import com.qingji.todo.reminder.CalendarSyncManager
import com.qingji.todo.reminder.ReminderScheduler
import com.qingji.todo.widget.TodoWidgetLargeReceiver
import com.qingji.todo.widget.TodoWidgetReceiver

enum class CheckableSetting(val displayName: String, val retryHint: String) {
    NOTIFICATIONS("通知显示权限", "请在系统通知页打开「允许通知」与「锁屏显示」开关"),
    EXACT_ALARM("精准闹钟提醒", "请打开「允许设置闹钟和提醒」开关"),
    BATTERY_OPTIMIZATION("忽略电池优化", "请在电池设置中选择「无限制 / 允许后台高耗电」"),
    OVERLAY("悬浮窗权限（灵动岛）", "请在「显示在其他应用上层」中找到轻记待办并打开"),
    ISLAND_ACCESSIBILITY("灵动岛顶层置顶（覆盖挖孔）", "请在系统无障碍 → 已下载的应用中开启「轻记待办 · 灵动岛顶层置顶」（若灰显请先在应用详情右上角点「允许受限设置」）"),
    INSTALL_PACKAGES("应用内安装权限（OTA）", "请打开「允许来自此来源的应用」以便自动安装更新"),
    CALENDAR("系统日历读写权限", "请在应用权限中开启「日历」读写权限以同步待办日程"),
    VIVO_AUTOSTART("vivo 后台高耗电 / 自启动", "请在耗电管理中允许后台高耗电并开启自启动"),
    PIN_WIDGET("桌面待办小组件", "如未弹窗，请在桌面双指捏合 → 原子组件/微件 添加「轻记待办卡片」")
}

data class PermissionVerificationFeedback(
    val setting: CheckableSetting,
    val succeeded: Boolean,
    val requiresManualConfirm: Boolean = false,
    val message: String
)

data class OriginOsHealthStatus(
    val isVivoDevice: Boolean,
    val notificationsGranted: Boolean,
    val exactAlarmsGranted: Boolean,
    val ignoringBatteryOptimizations: Boolean,
    val overlayPermissionGranted: Boolean = false,
    val islandAccessibilityGranted: Boolean = false,
    val installPackagesGranted: Boolean = false,
    val vivoBackgroundConfirmed: Boolean = false,
    val dynamicIslandEnabled: Boolean = true,
    val dynamicIslandPreAlertEnabled: Boolean = true,
    val islandTopOffsetDp: Int = 0,
    val lockScreenTodoEnabled: Boolean = true,
    val lockScreenChannelReady: Boolean = true,
    val excludeFromRecents: Boolean = true,
    val widgetOpacityPercent: Int = 100,
    val widgetPinnedCount: Int = 0,
    val calendarPermissionGranted: Boolean = false,
    val calendarDefaultSyncEnabled: Boolean = false
) {
    val missingCorePermissions: List<CheckableSetting>
        get() = buildList {
            if (!notificationsGranted) add(CheckableSetting.NOTIFICATIONS)
            if (!exactAlarmsGranted) add(CheckableSetting.EXACT_ALARM)
            if (!ignoringBatteryOptimizations) add(CheckableSetting.BATTERY_OPTIMIZATION)
            if (dynamicIslandEnabled && !overlayPermissionGranted) add(CheckableSetting.OVERLAY)
        }

    val coreReady: Boolean
        get() = missingCorePermissions.isEmpty()

    val allReady: Boolean
        get() = coreReady && vivoBackgroundConfirmed

    fun isSettingGranted(setting: CheckableSetting): Boolean = when (setting) {
        CheckableSetting.NOTIFICATIONS -> notificationsGranted
        CheckableSetting.EXACT_ALARM -> exactAlarmsGranted
        CheckableSetting.BATTERY_OPTIMIZATION -> ignoringBatteryOptimizations
        CheckableSetting.OVERLAY -> overlayPermissionGranted
        CheckableSetting.ISLAND_ACCESSIBILITY -> islandAccessibilityGranted
        CheckableSetting.INSTALL_PACKAGES -> installPackagesGranted
        CheckableSetting.CALENDAR -> calendarPermissionGranted
        CheckableSetting.VIVO_AUTOSTART -> vivoBackgroundConfirmed
        CheckableSetting.PIN_WIDGET -> widgetPinnedCount > 0
    }
}

object OriginOsHelper {

    fun isVivoOrIqoo(): Boolean {
        val brand = Build.BRAND.orEmpty().lowercase()
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        return brand.contains("vivo") || brand.contains("iqoo") ||
            manufacturer.contains("vivo") || manufacturer.contains("iqoo")
    }

    fun inspectStatus(context: Context): OriginOsHealthStatus {
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED &&
                NotificationManagerCompat.from(context).areNotificationsEnabled()
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

        val exactOk = ReminderScheduler.canScheduleExactAlarms(context)

        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val batteryOk = pm.isIgnoringBatteryOptimizations(context.packageName)

        val overlayOk = Settings.canDrawOverlays(context)

        val installOk = try {
            context.packageManager.canRequestPackageInstalls()
        } catch (_: Exception) {
            false
        }

        val widgetCount = try {
            val awm = AppWidgetManager.getInstance(context)
            awm.getAppWidgetIds(ComponentName(context, TodoWidgetReceiver::class.java)).size +
                awm.getAppWidgetIds(ComponentName(context, TodoWidgetLargeReceiver::class.java)).size
        } catch (_: Exception) {
            0
        }

        return OriginOsHealthStatus(
            isVivoDevice = isVivoOrIqoo(),
            notificationsGranted = notifOk,
            exactAlarmsGranted = exactOk,
            ignoringBatteryOptimizations = batteryOk,
            overlayPermissionGranted = overlayOk,
            islandAccessibilityGranted = IslandAccessibilityService.isEnabled(context),
            installPackagesGranted = installOk,
            vivoBackgroundConfirmed = AppPreferences.isVivoBackgroundConfirmed(context),
            dynamicIslandEnabled = AppPreferences.isDynamicIslandEnabled(context),
            dynamicIslandPreAlertEnabled = AppPreferences.isDynamicIslandPreAlertEnabled(context),
            islandTopOffsetDp = AppPreferences.getIslandTopOffsetDp(context),
            lockScreenTodoEnabled = AppPreferences.isLockScreenTodoEnabled(context),
            lockScreenChannelReady = LockScreenTodoManager.isChannelReady(context),
            excludeFromRecents = AppPreferences.isExcludeFromRecents(context),
            widgetOpacityPercent = AppPreferences.getWidgetOpacityPercent(context),
            widgetPinnedCount = widgetCount,
            calendarPermissionGranted = CalendarSyncManager.hasCalendarPermissions(context),
            calendarDefaultSyncEnabled = AppPreferences.isCalendarDefaultSyncEnabled(context)
        )
    }

    fun verifySettingReturn(
        setting: CheckableSetting,
        newStatus: OriginOsHealthStatus,
        previousWidgetCount: Int
    ): PermissionVerificationFeedback {
        if (setting == CheckableSetting.VIVO_AUTOSTART) {
            return PermissionVerificationFeedback(
                setting = setting,
                succeeded = newStatus.vivoBackgroundConfirmed,
                requiresManualConfirm = true,
                message = "vivo 后台高耗电与自启动无法由系统接口直接读取，请确认刚才是否已打开？"
            )
        }
        if (setting == CheckableSetting.PIN_WIDGET) {
            val added = newStatus.widgetPinnedCount > previousWidgetCount || newStatus.widgetPinnedCount > 0
            return PermissionVerificationFeedback(
                setting = setting,
                succeeded = added,
                message = if (added) {
                    "已确认桌面小组件添加成功（当前共 ${newStatus.widgetPinnedCount} 个）"
                } else {
                    "尚未检测到新添加的桌面小组件，可在桌面空白处双指捏合添加「轻记待办卡片」"
                }
            )
        }

        val ok = newStatus.isSettingGranted(setting)
        return PermissionVerificationFeedback(
            setting = setting,
            succeeded = ok,
            message = if (ok) {
                "「${setting.displayName}」已验证开启成功"
            } else {
                "尚未检测到「${setting.displayName}」开启，${setting.retryHint}"
            }
        )
    }

    fun openSetting(context: Context, setting: CheckableSetting) {
        when (setting) {
            CheckableSetting.NOTIFICATIONS -> openNotificationSettings(context)
            CheckableSetting.EXACT_ALARM -> openExactAlarmSettings(context)
            CheckableSetting.BATTERY_OPTIMIZATION -> openBatteryOptimizationSettings(context)
            CheckableSetting.OVERLAY -> openOverlayPermissionSettings(context)
            CheckableSetting.ISLAND_ACCESSIBILITY -> openAccessibilitySettings(context)
            CheckableSetting.INSTALL_PACKAGES -> openUnknownAppSourcesSettings(context)
            CheckableSetting.CALENDAR -> openAppDetailsSettings(context)
            CheckableSetting.VIVO_AUTOSTART -> openVivoAutoStartOrAppSettings(context)
            CheckableSetting.PIN_WIDGET -> requestPinTodoWidget(context)
        }
    }

    fun openOverlayPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        if (startSafely(context, intent)) return
        openAppDetailsSettings(context)
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (startSafely(context, intent)) return
        openAppDetailsSettings(context)
    }

    fun openUnknownAppSourcesSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        if (startSafely(context, intent)) return
        openAppDetailsSettings(context)
    }

    fun openNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startSafely(context, intent)
    }

    /** 直达 vivo 应用权限页（开启「锁屏显示」与「后台弹出界面」），回退到锁屏通知通道设置 */
    fun openLockScreenChannelSettings(context: Context) {
        LockScreenTodoManager.ensureChannel(context)
        if (isVivoOrIqoo()) {
            val vivoPermIntents = listOf(
                Intent().apply {
                    component = ComponentName(
                        "com.vivo.permissionmanager",
                        "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity"
                    )
                    putExtra("packagename", context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            for (intent in vivoPermIntents) {
                if (startSafely(context, intent)) return
            }
        }
        val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, LockScreenTodoManager.CHANNEL_ID)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (startSafely(context, intent)) return
        openNotificationSettings(context)
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (startSafely(context, intent)) return
        }
        openAppDetailsSettings(context)
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (startSafely(context, direct)) return

        val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (startSafely(context, listIntent)) return
        openAppDetailsSettings(context)
    }

    fun openVivoAutoStartOrAppSettings(context: Context) {
        val candidates = listOf(
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity")
        )
        for (cn in candidates) {
            val intent = Intent().apply {
                component = cn
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (startSafely(context, intent)) return
        }
        openAppDetailsSettings(context)
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startSafely(context, intent)
    }

    fun applyExcludeFromRecents(context: Context, exclude: Boolean) {
        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.appTasks?.forEach { task ->
                task.setExcludeFromRecents(exclude)
            }
        } catch (_: Exception) {
        }
    }

    fun requestPinTodoWidget(context: Context): Boolean {
        val awm = AppWidgetManager.getInstance(context)
        if (!awm.isRequestPinAppWidgetSupported) return false
        val provider = ComponentName(context, TodoWidgetReceiver::class.java)
        return try {
            awm.requestPinAppWidget(provider, null, null)
        } catch (_: Exception) {
            false
        }
    }

    private fun startSafely(context: Context, intent: Intent): Boolean {
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
