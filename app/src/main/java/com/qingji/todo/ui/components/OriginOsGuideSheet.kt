package com.qingji.todo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AlarmOn
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qingji.todo.BuildConfig
import com.qingji.todo.ota.OtaReleaseInfo
import com.qingji.todo.ota.OtaUiState
import com.qingji.todo.reminder.CalendarAccountInfo
import com.qingji.todo.ui.theme.AppleBlue
import com.qingji.todo.ui.theme.AppleBlueDark
import com.qingji.todo.ui.theme.AppleGreen
import com.qingji.todo.ui.theme.AppleGreenDark
import com.qingji.todo.ui.theme.AppleOrange
import com.qingji.todo.ui.theme.AppleOrangeDark
import com.qingji.todo.ui.theme.AppleRed
import com.qingji.todo.ui.theme.AppleRedDark
import com.qingji.todo.vivo.CheckableSetting
import com.qingji.todo.vivo.OriginOsHealthStatus
import com.qingji.todo.vivo.PermissionVerificationFeedback

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OriginOsGuideSheet(
    status: OriginOsHealthStatus,
    lastFeedback: PermissionVerificationFeedback?,
    otaUiState: OtaUiState,
    otaFeedUrl: String,
    otaAutoPushEnabled: Boolean,
    calendarSyncInProgress: Boolean = false,
    writableCalendars: List<CalendarAccountInfo> = emptyList(),
    selectedCalendarId: Long = -1L,
    onDismiss: () -> Unit,
    onLaunchSettingCheck: (CheckableSetting) -> Unit,
    onToggleDynamicIsland: (Boolean) -> Unit,
    onToggleDynamicIslandPreAlert: (Boolean) -> Unit,
    onAdjustIslandTopOffset: (Int) -> Unit,
    onToggleLockScreenTodo: (Boolean) -> Unit,
    onToggleExcludeFromRecents: (Boolean) -> Unit = {},
    onToggleCalendarDefaultSync: (Boolean) -> Unit = {},
    onSyncAllTodosToCalendar: () -> Unit = {},
    onSelectCalendarAccount: (Long) -> Unit = {},
    onOpenSystemCalendar: () -> Unit = {},
    onTestLockScreenTodo: () -> Unit,
    onOpenLockScreenChannelSettings: () -> Unit,
    onChangeWidgetOpacity: (Int) -> Unit,
    onPreviewDynamicIsland: (Boolean) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onSaveOtaFeedUrl: (String) -> Unit,
    onToggleOtaAutoPush: (Boolean) -> Unit,
    onCheckOtaNow: (String) -> Unit,
    onDownloadAndInstallOta: (OtaReleaseInfo) -> Unit,
    onTestOtaPush: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        OriginOsGuideContent(
            status = status,
            lastFeedback = lastFeedback,
            otaUiState = otaUiState,
            otaFeedUrl = otaFeedUrl,
            otaAutoPushEnabled = otaAutoPushEnabled,
            calendarSyncInProgress = calendarSyncInProgress,
            writableCalendars = writableCalendars,
            selectedCalendarId = selectedCalendarId,
            onLaunchSettingCheck = onLaunchSettingCheck,
            onToggleDynamicIsland = onToggleDynamicIsland,
            onToggleDynamicIslandPreAlert = onToggleDynamicIslandPreAlert,
            onAdjustIslandTopOffset = onAdjustIslandTopOffset,
            onToggleLockScreenTodo = onToggleLockScreenTodo,
            onToggleExcludeFromRecents = onToggleExcludeFromRecents,
            onToggleCalendarDefaultSync = onToggleCalendarDefaultSync,
            onSyncAllTodosToCalendar = onSyncAllTodosToCalendar,
            onSelectCalendarAccount = onSelectCalendarAccount,
            onOpenSystemCalendar = onOpenSystemCalendar,
            onTestLockScreenTodo = onTestLockScreenTodo,
            onOpenLockScreenChannelSettings = onOpenLockScreenChannelSettings,
            onChangeWidgetOpacity = onChangeWidgetOpacity,
            onPreviewDynamicIsland = onPreviewDynamicIsland,
            onExportBackup = onExportBackup,
            onImportBackup = onImportBackup,
            onSaveOtaFeedUrl = onSaveOtaFeedUrl,
            onToggleOtaAutoPush = onToggleOtaAutoPush,
            onCheckOtaNow = onCheckOtaNow,
            onDownloadAndInstallOta = onDownloadAndInstallOta,
            onTestOtaPush = onTestOtaPush
        )
    }
}

@Composable
fun OriginOsGuideContent(
    status: OriginOsHealthStatus,
    lastFeedback: PermissionVerificationFeedback?,
    otaUiState: OtaUiState,
    otaFeedUrl: String,
    otaAutoPushEnabled: Boolean,
    calendarSyncInProgress: Boolean = false,
    writableCalendars: List<CalendarAccountInfo> = emptyList(),
    selectedCalendarId: Long = -1L,
    onLaunchSettingCheck: (CheckableSetting) -> Unit,
    onToggleDynamicIsland: (Boolean) -> Unit,
    onToggleDynamicIslandPreAlert: (Boolean) -> Unit,
    onAdjustIslandTopOffset: (Int) -> Unit,
    onToggleLockScreenTodo: (Boolean) -> Unit,
    onToggleExcludeFromRecents: (Boolean) -> Unit = {},
    onToggleCalendarDefaultSync: (Boolean) -> Unit = {},
    onSyncAllTodosToCalendar: () -> Unit = {},
    onSelectCalendarAccount: (Long) -> Unit = {},
    onOpenSystemCalendar: () -> Unit = {},
    onTestLockScreenTodo: () -> Unit,
    onOpenLockScreenChannelSettings: () -> Unit,
    onChangeWidgetOpacity: (Int) -> Unit,
    onPreviewDynamicIsland: (Boolean) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onSaveOtaFeedUrl: (String) -> Unit,
    onToggleOtaAutoPush: (Boolean) -> Unit,
    onCheckOtaNow: (String) -> Unit,
    onDownloadAndInstallOta: (OtaReleaseInfo) -> Unit,
    onTestOtaPush: () -> Unit
) {
    val dark = isSystemInDarkTheme()
    val blue = if (dark) AppleBlueDark else AppleBlue
    val green = if (dark) AppleGreenDark else AppleGreen
    val orange = if (dark) AppleOrangeDark else AppleOrange
    val red = if (dark) AppleRedDark else AppleRed

    var urlDraft by remember(otaFeedUrl) { mutableStateOf(otaFeedUrl) }
    var showCalendarAccountPicker by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 26.dp)
    ) {
        Text(
            text = "灵动岛 · 小组件与备份设置",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "每点击一项权限并返回后将自动回检状态；桌面支持添加 4×2 紧凑卡片与 4×4 分组清单两种规格小组件。",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        if (lastFeedback != null) {
            Spacer(modifier = Modifier.height(12.dp))
            val fbColor = if (lastFeedback.succeeded) green else orange
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = fbColor.copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (lastFeedback.succeeded) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = fbColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = lastFeedback.message,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = fbColor,
                        modifier = Modifier.weight(1f)
                    )
                    if (!lastFeedback.succeeded) {
                        TextButton(onClick = { onLaunchSettingCheck(lastFeedback.setting) }) {
                            Text("重试", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = fbColor)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 分组 1：灵动岛、锁屏与小组件外观
        SectionCaption("灵动岛 · 锁屏与桌面小组件")
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsIconBadge(Icons.Rounded.PictureInPictureAlt, Color(0xFF1C1C1E))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("桌面灵动岛到时提示", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "到点顶部弹出灵动胶囊，支持上滑收起/关闭",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(checked = status.dynamicIslandEnabled, onCheckedChange = onToggleDynamicIsland)
                }

                InsetDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsIconBadge(Icons.Rounded.Timer, blue)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("到期前 10 分钟灵动倒计时", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "解锁状态悄然弹出紧凑倒计时胶囊，不打扰当前操作",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = status.dynamicIslandPreAlertEnabled,
                        onCheckedChange = onToggleDynamicIslandPreAlert
                    )
                }

                InsetDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 42.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.clickable { onPreviewDynamicIsland(false) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = blue, modifier = Modifier.size(16.dp))
                            Text("演示到期岛", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = blue)
                        }
                        Row(
                            modifier = Modifier.clickable { onPreviewDynamicIsland(true) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Timer, null, tint = blue, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("演示倒计时岛", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = blue)
                        }
                    }

                    // 悬浮 / 挖孔垂直微调
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 42.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (status.islandAccessibilityGranted) {
                                "挖孔高度微调：${if (status.islandTopOffsetDp == 0) "贴合挖孔" else "${status.islandTopOffsetDp}dp"}"
                            } else {
                                "悬浮高度微调：${if (status.islandTopOffsetDp == 0) "状态栏下方" else "${status.islandTopOffsetDp}dp"}"
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                onClick = { onAdjustIslandTopOffset(status.islandTopOffsetDp - 2) },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.background
                            ) {
                                Text("上移", modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), fontSize = 11.sp, color = blue)
                            }
                            Surface(
                                onClick = { onAdjustIslandTopOffset(0) },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.background
                            ) {
                                Text("自动", modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Surface(
                                onClick = { onAdjustIslandTopOffset(status.islandTopOffsetDp + 2) },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.background
                            ) {
                                Text("下移", modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), fontSize = 11.sp, color = blue)
                            }
                        }
                    }
                }

                InsetDivider()
                PermissionRow(
                    icon = Icons.Rounded.PictureInPictureAlt,
                    iconBg = if (status.islandAccessibilityGranted) green else Color(0xFF5856D6),
                    title = "灵动岛最高层级置顶（覆盖挖孔）",
                    subtitle = if (status.islandAccessibilityGranted) {
                        "已启用无障碍顶层图层：绘制在状态栏之上并贴合前置镜头"
                    } else {
                        "开启无障碍顶层图层可越过状态栏包裹挖孔（零隐私读取；若灰显请先点应用详情右上角允许受限设置）"
                    },
                    statusText = if (status.islandAccessibilityGranted) "已置顶" else "去开启",
                    statusColor = if (status.islandAccessibilityGranted) green else blue,
                    onClick = { onLaunchSettingCheck(CheckableSetting.ISLAND_ACCESSIBILITY) }
                )

                InsetDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsIconBadge(Icons.Rounded.LockClock, Color(0xFF007AFF))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("锁屏待办小组件（双引擎）", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "按电源键亮屏直接在壁纸上展示苹果风小组件，并同步锁屏通知卡片",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(checked = status.lockScreenTodoEnabled, onCheckedChange = onToggleLockScreenTodo)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 56.dp, end = 14.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "预览锁屏小组件",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = blue,
                        modifier = Modifier.clickable(onClick = onTestLockScreenTodo)
                    )
                    Text(
                        text = "开启 vivo 锁屏显示权限",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = orange,
                        modifier = Modifier.clickable(onClick = onOpenLockScreenChannelSettings)
                    )
                }

                InsetDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsIconBadge(Icons.Rounded.VisibilityOff, Color(0xFF34C759))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("不在最近任务中显示（防误划）", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "退回桌面后隐藏多任务卡片，避免日常清理后台误划导致锁屏小组件掉线",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = status.excludeFromRecents,
                        onCheckedChange = onToggleExcludeFromRecents
                    )
                }

                InsetDivider()
                // 小组件透明度（毛玻璃壁纸适配）
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SettingsIconBadge(Icons.Rounded.Opacity, Color(0xFF5856D6))
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("桌面小组件背景透明度", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(
                                "切换后桌面卡片立即实时刷新，适配深浅壁纸",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.padding(start = 42.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(100 to "100% 纯净", 85 to "85% 轻透", 70 to "70% 通透").forEach { (pct, label) ->
                            FilterChip(
                                selected = status.widgetOpacityPercent == pct,
                                onClick = { onChangeWidgetOpacity(pct) },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                }

                InsetDivider()
                PermissionRow(
                    icon = Icons.Rounded.Widgets,
                    iconBg = Color(0xFF5856D6),
                    title = if (status.widgetPinnedCount > 0) {
                        "桌面已添加 ${status.widgetPinnedCount} 个待办卡片"
                    } else {
                        "添加桌面 / 锁屏小组件"
                    },
                    subtitle = "桌面组件库已提供 4×2 紧凑卡片与 4×4 分组清单两种规格",
                    statusText = if (status.widgetPinnedCount > 0) "已添加" else "去添加",
                    statusColor = if (status.widgetPinnedCount > 0) green else blue,
                    onClick = { onLaunchSettingCheck(CheckableSetting.PIN_WIDGET) }
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 分组 1.5：系统日历同步（适配 vivo OriginOS 系统日历）
        SectionCaption("同步到系统日历")
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsIconBadge(Icons.Rounded.EventAvailable, red)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("新建定时待办默认同步到日历", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (status.calendarPermissionGranted) {
                                "新建带时间提醒时自动写入系统日历，支持修改/完成/删除全链路联动"
                            } else {
                                "开启时将申请系统日历读写权限（适配 vivo 系统日历，拒绝不影响保存待办）"
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = status.calendarDefaultSyncEnabled && status.calendarPermissionGranted,
                        onCheckedChange = onToggleCalendarDefaultSync
                    )
                }

                InsetDivider()
                val activeCalendarLabel = remember(writableCalendars, selectedCalendarId, status.calendarPermissionGranted) {
                    if (!status.calendarPermissionGranted) {
                        "请先授予日历读写权限"
                    } else {
                        val explicit = writableCalendars.firstOrNull { it.id == selectedCalendarId }
                        when {
                            explicit != null -> explicit.labelWithAccount
                            writableCalendars.isNotEmpty() -> "自动：${writableCalendars.first().labelWithAccount}"
                            else -> "自动创建本地「轻记待办」日历"
                        }
                    }
                }
                PermissionRow(
                    icon = Icons.Rounded.CalendarMonth,
                    iconBg = orange,
                    title = "同步目标日历账户",
                    subtitle = activeCalendarLabel,
                    statusText = if (writableCalendars.size > 1) "切换" else "查看",
                    statusColor = blue,
                    onClick = { showCalendarAccountPicker = true }
                )

                InsetDivider()
                PermissionRow(
                    icon = Icons.Rounded.Sync,
                    iconBg = blue,
                    title = "立即同步已有待办到日历",
                    subtitle = "仅同步未完成且已设截止时间的待办，自动去重避免重复写入",
                    statusText = if (calendarSyncInProgress) "同步中…" else "立即同步",
                    statusColor = if (calendarSyncInProgress) MaterialTheme.colorScheme.onSurfaceVariant else blue,
                    onClick = { if (!calendarSyncInProgress) onSyncAllTodosToCalendar() }
                )

                InsetDivider()
                PermissionRow(
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    iconBg = green,
                    title = "打开系统日历查看日程",
                    subtitle = "一键跳转 vivo 系统日历核对已同步的提醒事项",
                    statusText = "打开",
                    statusColor = blue,
                    onClick = onOpenSystemCalendar
                )
            }
        }

        if (showCalendarAccountPicker) {
            AlertDialog(
                onDismissRequest = { showCalendarAccountPicker = false },
                shape = RoundedCornerShape(22.dp),
                title = { Text("选择目标系统日历", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!status.calendarPermissionGranted) {
                            Text(
                                text = "尚未授予系统日历读写权限，请先开启权限后再检测设备上的可写日历账户。",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (writableCalendars.isEmpty()) {
                            Text(
                                text = "未在系统日历中检测到已有可写账户；首次同步时将自动创建本地「轻记待办」日历，或在 vivo 系统日历中确认已启用本地账户显示。",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                text = "若系统日历里看不到日程，请确认选择与 vivo 日历当前勾选显示的同一账户：",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onSelectCalendarAccount(-1L)
                                        showCalendarAccountPicker = false
                                    }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (selectedCalendarId <= 0L) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (selectedCalendarId <= 0L) blue else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text("自动选择最佳可见主日历（推荐）", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                    Text("当前匹配：${writableCalendars.first().labelWithAccount}", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            writableCalendars.forEach { cal ->
                                val selected = selectedCalendarId == cal.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            onSelectCalendarAccount(cal.id)
                                            showCalendarAccountPicker = false
                                        }
                                        .padding(vertical = 6.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (selected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = if (selected) blue else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(19.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(cal.labelWithAccount, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                        val visTag = if (cal.visible) "可见" else "未勾选显示"
                                        Text("${cal.accountType} · $visTag", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showCalendarAccountPicker = false }) {
                        Text("完成")
                    }
                }
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 分组 2：本地数据一键备份与恢复
        SectionCaption("本地数据安全备份（换机无忧）")
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                PermissionRow(
                    icon = Icons.Rounded.Backup,
                    iconBg = green,
                    title = "导出 JSON 本地备份",
                    subtitle = "完整保存全部待办、分组、重复周期与子任务步骤",
                    statusText = "导出",
                    statusColor = blue,
                    onClick = onExportBackup
                )
                InsetDivider()
                PermissionRow(
                    icon = Icons.Rounded.Restore,
                    iconBg = orange,
                    title = "从 JSON 备份恢复",
                    subtitle = "智能去重合并导入，并自动重建未到期提醒闹钟",
                    statusText = "恢复",
                    statusColor = blue,
                    onClick = onImportBackup
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 分组 3：vivo 权限体检（返回自动验证）
        SectionCaption("vivo 准时提醒权限体检（返回自动验证）")
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                PermissionRow(
                    icon = Icons.Rounded.PictureInPictureAlt,
                    iconBg = Color(0xFF1C1C1E),
                    title = "悬浮窗权限（灵动岛必需）",
                    subtitle = "允许到时在屏幕顶部展示苹果风灵动胶囊",
                    statusText = if (status.overlayPermissionGranted) "已验证" else "去开启",
                    statusColor = if (status.overlayPermissionGranted) green else orange,
                    onClick = { onLaunchSettingCheck(CheckableSetting.OVERLAY) }
                )
                InsetDivider()
                PermissionRow(
                    icon = Icons.Rounded.NotificationsActive,
                    iconBg = red,
                    title = "通知显示权限",
                    subtitle = "锁屏待办清单、到期提醒与 OTA 推送必需",
                    statusText = if (status.notificationsGranted) "已验证" else "去开启",
                    statusColor = if (status.notificationsGranted) green else orange,
                    onClick = { onLaunchSettingCheck(CheckableSetting.NOTIFICATIONS) }
                )
                InsetDivider()
                PermissionRow(
                    icon = Icons.Rounded.AlarmOn,
                    iconBg = orange,
                    title = "精准闹钟提醒",
                    subtitle = "到点准时唤醒，不因系统省电延迟",
                    statusText = if (status.exactAlarmsGranted) "已验证" else "去授权",
                    statusColor = if (status.exactAlarmsGranted) green else orange,
                    onClick = { onLaunchSettingCheck(CheckableSetting.EXACT_ALARM) }
                )
                InsetDivider()
                PermissionRow(
                    icon = Icons.Rounded.BatteryChargingFull,
                    iconBg = green,
                    title = "忽略电池优化",
                    subtitle = "防止熄屏后灵动岛与闹钟被 OriginOS 休眠",
                    statusText = if (status.ignoringBatteryOptimizations) "已验证" else "去放行",
                    statusColor = if (status.ignoringBatteryOptimizations) green else orange,
                    onClick = { onLaunchSettingCheck(CheckableSetting.BATTERY_OPTIMIZATION) }
                )
                InsetDivider()
                PermissionRow(
                    icon = Icons.Rounded.InstallMobile,
                    iconBg = Color(0xFF32ADE6),
                    title = "应用内安装权限（OTA 必需）",
                    subtitle = "下载新版 APK 后自动拉起系统安装界面",
                    statusText = if (status.installPackagesGranted) "已验证" else "去授权",
                    statusColor = if (status.installPackagesGranted) green else orange,
                    onClick = { onLaunchSettingCheck(CheckableSetting.INSTALL_PACKAGES) }
                )
                InsetDivider()
                PermissionRow(
                    icon = Icons.Rounded.CalendarMonth,
                    iconBg = red,
                    title = "系统日历读写权限（日历同步）",
                    subtitle = "用于将定时待办与重复日程同步至 vivo 系统日历",
                    statusText = if (status.calendarPermissionGranted) "已验证" else "去开启",
                    statusColor = if (status.calendarPermissionGranted) green else orange,
                    onClick = { onLaunchSettingCheck(CheckableSetting.CALENDAR) }
                )
                InsetDivider()
                PermissionRow(
                    icon = Icons.Rounded.Security,
                    iconBg = blue,
                    title = "vivo 后台高耗电 / 自启动",
                    subtitle = "设置完毕返回后将弹窗向您确认结果",
                    statusText = if (status.vivoBackgroundConfirmed) "已确认" else "去设置",
                    statusColor = if (status.vivoBackgroundConfirmed) green else blue,
                    onClick = { onLaunchSettingCheck(CheckableSetting.VIVO_AUTOSTART) }
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 分组 4：OTA 在线升级与推送
        SectionCaption("OTA 在线升级与推送 · 当前 v${BuildConfig.VERSION_NAME}")
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsIconBadge(Icons.Rounded.SystemUpdate, blue)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("新版本 OTA 自动推送", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "每 12 小时静默检查，发现新版立即推送通知",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = otaAutoPushEnabled, onCheckedChange = onToggleOtaAutoPush)
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = urlDraft,
                    onValueChange = { urlDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("GitHub 仓库 / Releases 地址") },
                    placeholder = { Text("https://github.com/你的用户名/仓库名") },
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.height(10.dp))

                when (otaUiState) {
                    is OtaUiState.Checking -> {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("正在连接更新源检查新版本…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    is OtaUiState.UpToDate -> {
                        Text("✓ 当前已是最新版本（v${otaUiState.currentVersion}）", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = green)
                    }

                    is OtaUiState.Available -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = blue.copy(alpha = 0.10f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("发现新版本 v${otaUiState.info.versionName}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = blue)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(otaUiState.info.releaseNotes, fontSize = 12.sp)
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = { onDownloadAndInstallOta(otaUiState.info) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.CloudDownload, null, modifier = Modifier.size(17.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("立即下载并升级")
                                }
                            }
                        }
                    }

                    is OtaUiState.Downloading -> {
                        LinearProgressIndicator(
                            progress = { otaUiState.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            strokeCap = StrokeCap.Round
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "正在下载 v${otaUiState.info.versionName}… ${(otaUiState.progress * 100).toInt()}%",
                            fontSize = 12.sp,
                            color = blue,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    is OtaUiState.ReadyToInstall -> {
                        Button(
                            onClick = { onDownloadAndInstallOta(otaUiState.info) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("安装包校验通过，立即安装 v${otaUiState.info.versionName}")
                        }
                    }

                    is OtaUiState.Error -> {
                        Text(otaUiState.message, fontSize = 12.sp, color = red)
                    }

                    OtaUiState.Idle -> Unit
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onSaveOtaFeedUrl(urlDraft)
                            onCheckOtaNow(urlDraft)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("保存并检查更新", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = onTestOtaPush) {
                        Text("测试推送", fontSize = 13.sp, color = blue)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCaption(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 10.dp, bottom = 6.dp)
    )
}

@Composable
private fun SettingsIconBadge(icon: ImageVector, bgColor: Color) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun InsetDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 56.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    iconBg: Color,
    title: String,
    subtitle: String,
    statusText: String,
    statusColor: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIconBadge(icon, iconBg)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(statusText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = statusColor)
    }
}
