package com.qingji.todo.ui

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qingji.todo.data.RepeatRule
import com.qingji.todo.data.SubTask
import com.qingji.todo.data.SubTaskCodec
import com.qingji.todo.data.TodoCategory
import com.qingji.todo.data.TodoItem
import com.qingji.todo.island.DynamicIslandCapsule
import com.qingji.todo.island.IslandTaskCard
import com.qingji.todo.lockscreen.LockScreenLiquidGlassWidgetCard
import com.qingji.todo.ota.OtaReleaseInfo
import com.qingji.todo.ota.OtaUiState
import com.qingji.todo.ui.components.AppleDateTimePickerContent
import com.qingji.todo.ui.components.OriginOsGuideContent
import com.qingji.todo.ui.theme.AppleBlueDark
import com.qingji.todo.ui.theme.AppleRed
import com.qingji.todo.ui.theme.QingJiTheme
import com.qingji.todo.util.DateTimeUtil
import com.qingji.todo.vivo.CheckableSetting
import com.qingji.todo.vivo.OriginOsHealthStatus
import com.qingji.todo.vivo.PermissionVerificationFeedback

private fun sampleUiState(): MainUiState {
    val now = System.currentTimeMillis()
    val items = listOf(
        TodoItem(
            id = 1L,
            title = "提交本周项目进度汇报 PPT",
            note = "补充第三季度数据图并同步给团队",
            dueAtMillis = now - 35 * 60_000L,
            reminderEnabled = true,
            isCompleted = false,
            category = TodoCategory.WORK.name,
            subtasksJson = SubTaskCodec.encode(
                listOf(
                    SubTask(title = "导出核心指标图", isDone = true),
                    SubTask(title = "发给团队评审", isDone = false)
                )
            )
        ),
        TodoItem(
            id = 2L,
            title = "晚上 8 点服维生素",
            note = "饭后半小时温水送服",
            dueAtMillis = DateTimeUtil.nextQuickTimeToday(20, 0),
            reminderEnabled = true,
            isCompleted = false,
            repeatRule = RepeatRule.DAILY.name,
            category = TodoCategory.LIFE.name
        ),
        TodoItem(
            id = 3L,
            title = "买牛奶与全麦吐司",
            note = "下班顺路去山姆或盒马",
            dueAtMillis = DateTimeUtil.tomorrowAt(9, 0),
            reminderEnabled = true,
            isCompleted = false,
            repeatRule = RepeatRule.WEEKDAYS.name,
            category = TodoCategory.SHOPPING.name
        ),
        TodoItem(
            id = 4L,
            title = "把「轻记待办卡片」添加到桌面",
            note = "支持 70% 通透毛玻璃与 4×4 分组切换",
            dueAtMillis = null,
            reminderEnabled = false,
            isCompleted = true,
            completedAtMillis = now - 2 * 3600_000L,
            category = TodoCategory.LIFE.name
        )
    )
    return MainUiState(
        allItems = items,
        visibleItems = items,
        filter = TodoFilter.ALL,
        pendingCount = 3,
        todayPendingCount = 2,
        scheduledCount = 3,
        completedCount = 1,
        overdueCount = 1
    )
}

@Preview(
    name = "苹果极简主界面 · 浅色（无垃圾桶 + 分组 + 子步骤）",
    showSystemUi = true,
    device = "spec:width=412dp,height=915dp,dpi=420"
)
@Preview(
    name = "苹果极简主界面 · 深色",
    showSystemUi = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    device = "spec:width=412dp,height=915dp,dpi=420"
)
@Composable
fun MainScreenPreview() {
    QingJiTheme {
        MainScreen(
            uiState = sampleUiState(),
            healthStatus = OriginOsHealthStatus(
                isVivoDevice = true,
                notificationsGranted = true,
                exactAlarmsGranted = true,
                ignoringBatteryOptimizations = true,
                overlayPermissionGranted = true,
                installPackagesGranted = true,
                vivoBackgroundConfirmed = true,
                dynamicIslandEnabled = true,
                dynamicIslandPreAlertEnabled = true,
                lockScreenTodoEnabled = true,
                widgetOpacityPercent = 85,
                widgetPinnedCount = 1
            ),
            externalEditTodoId = null,
            onConsumedExternalEdit = {},
            showStartupPermissionDialog = false,
            showSettingsSheet = false,
            showVivoManualConfirmDialog = false,
            lastVerificationFeedback = null,
            otaUiState = OtaUiState.Idle,
            otaFeedUrl = "",
            otaAutoPushEnabled = true,
            onDismissStartupDialog = {},
            onSetShowSettingsSheet = {},
            onConfirmVivoBackground = {},
            onDismissVivoConfirmDialog = {},
            onLaunchSettingCheck = {},
            onSelectFilter = {},
            onSelectCategory = {},
            onAddTodo = { _, _, _, _, _, _, _, _, _, _ -> },
            onUpdateTodo = {},
            onToggleComplete = {},
            onPostponeOneDay = { _, _ -> },
            onDeleteTodo = {},
            onRestoreTodo = {},
            onClearCompleted = {},
            onToggleDynamicIsland = {},
            onToggleDynamicIslandPreAlert = {},
            onAdjustIslandTopOffset = {},
            onToggleLockScreenTodo = {},
            onTestLockScreenTodo = {},
            onOpenLockScreenChannelSettings = {},
            onChangeWidgetOpacity = {},
            onPreviewDynamicIsland = {},
            onExportBackup = {},
            onImportBackup = {},
            onSaveOtaFeedUrl = {},
            onToggleOtaAutoPush = {},
            onCheckOtaNow = {},
            onDownloadAndInstallOta = {},
            onTestOtaPush = {}
        )
    }
}

@Preview(
    name = "灵动岛临期倒计时 + 到期展开 + 锁屏待办",
    widthDp = 412,
    heightDp = 880
)
@Composable
fun DynamicIslandAndLockScreenPreview() {
    QingJiTheme(darkTheme = true) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF0E1B36), Color(0xFF1A2D55), Color(0xFF131B2E))
                    )
                )
                .padding(horizontal = 16.dp, vertical = 18.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val previewTasks = listOf(
                    IslandTaskCard(
                        id = 1L,
                        title = "提交本周项目进度汇报 PPT",
                        note = "补充第三季度数据图并同步给团队",
                        dueLabel = "今天 19:28",
                        isOverdue = true
                    ),
                    IslandTaskCard(
                        id = 2L,
                        title = "10分钟后产品需求评审",
                        note = "会议室 B302",
                        dueLabel = "今天 20:30",
                        isOverdue = false,
                        isPreAlert = true,
                        countdownText = "剩 08:42"
                    ),
                    IslandTaskCard(
                        id = 3L,
                        title = "晚上 8 点服维生素",
                        note = "饭后半小时温水送服",
                        dueLabel = "明天 20:00",
                        isOverdue = false
                    )
                )

                Text(
                    text = "状态栏安全区下方检查（绝不遮挡、100%可点放大）",
                    color = Color(0xFFB7C6E6),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(6.dp))
                // 模拟 vivo X300 顶部状态栏（时间 + 中置挖孔 + 5G/电量）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("14:16", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color.Black)
                            .border(1.dp, Color(0x6600E5FF), CircleShape)
                    )
                    Text("5G  88%", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(modifier = Modifier.height(6.dp))
                DynamicIslandCapsule(
                    tasks = previewTasks,
                    currentIndex = 1,
                    expanded = false,
                    slideDirection = 1,
                    wrapCameraHole = false,
                    onComplete = {},
                    onSnooze = {},
                    onDismiss = {}
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "无障碍顶层包裹挖孔展开态（顶部纯黑避让摄像头）",
                    color = Color(0xFFB7C6E6),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(6.dp))
                Box(contentAlignment = Alignment.TopCenter) {
                    DynamicIslandCapsule(
                        tasks = previewTasks,
                        currentIndex = 0,
                        expanded = true,
                        slideDirection = 1,
                        wrapCameraHole = true,
                        cutoutHoleWidthDp = 24.dp,
                        cutoutHoleHeightDp = 22.dp,
                        cutoutClearanceTopDp = 32.dp,
                        onComplete = {},
                        onSnooze = {},
                        onDismiss = {}
                    )
                    Box(
                        modifier = Modifier
                            .padding(top = 5.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .border(1.dp, Color(0x6600E5FF), CircleShape)
                            .background(Color(0x2200E5FF))
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                Icon(Icons.Rounded.Lock, null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.height(4.dp))
                Text("12月2日 周三", color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text("20:58", color = Color.White, fontSize = 58.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.5).sp)

                Spacer(modifier = Modifier.height(14.dp))

                // 苹果风锁屏小组件卡片（对应 RemoteViews lockscreen_widget_expanded.xml）
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color(0xEE1C1C1E),
                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("提醒事项", color = AppleBlueDark, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("3", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0x28FF453A)
                            ) {
                                Text(
                                    text = "1 项逾期",
                                    color = Color(0xFFFF453A),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(AppleBlueDark),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(thickness = 0.6.dp, color = Color(0xFF2C2C2E))

                        listOf(
                            Triple("提交本周项目进度汇报 PPT", "逾期 19:28", true),
                            Triple("晚上 8 点服维生素", "今天 20:00", false),
                            Triple("买牛奶与全麦吐司", "明天 09:00", false)
                        ).forEachIndexed { idx, (title, time, overdue) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .border(
                                            1.8.dp,
                                            if (overdue) Color(0xFFFF453A) else Color(0xFF8E8E93),
                                            CircleShape
                                        )
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = title,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = time,
                                    color = if (overdue) Color(0xFFFF453A) else Color(0xFF8E8E93),
                                    fontSize = 11.sp
                                )
                            }
                            if (idx < 2) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 28.dp),
                                    thickness = 0.5.dp,
                                    color = Color(0xFF2C2C2E)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(
    name = "轻透毛玻璃小组件 · 4x4 分组切换",
    widthDp = 390,
    heightDp = 500
)
@Composable
fun TransparentWidgetPreview() {
    QingJiTheme {
        val sample = sampleUiState()
        val now = System.currentTimeMillis()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF4F8BFF), Color(0xFF8DB4FF), Color(0xFFCDE0FF))
                    )
                )
                .padding(18.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.White.copy(alpha = 0.80f),
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("提醒事项", color = MaterialTheme.colorScheme.primary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.width(7.dp))
                                Text("3", color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            }
                            Text("12月2日 周三 · 85% 轻透", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("全部" to true, "工作" to false, "生活" to false, "购物" to false).forEach { (label, active) ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (active) MaterialTheme.colorScheme.primaryContainer else Color(0xFFF2F2F7)
                            ) {
                                Text(
                                    text = label,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

                    sample.allItems.take(3).forEachIndexed { idx, item ->
                        val overdue = DateTimeUtil.isOverdue(item.dueAtMillis, item.isCompleted, now)
                        val due = item.dueAtMillis?.let { DateTimeUtil.formatDueLabel(it, now) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(19.dp)
                                    .clip(CircleShape)
                                    .border(1.6.dp, if (overdue) AppleRed else Color(0xFFC7C7CC), CircleShape)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val sub = item.subtasks().takeIf { it.isNotEmpty() }?.let { "子步骤 ${it.count { s -> s.isDone }}/${it.size}" } ?: item.note
                                if (sub.isNotBlank()) {
                                    Text(sub, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                            }
                            if (due != null) {
                                Text(
                                    text = if (overdue) "逾期 $due" else due,
                                    fontSize = 11.sp,
                                    color = if (overdue) AppleRed else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (idx < 2) HorizontalDivider(modifier = Modifier.padding(start = 29.dp), thickness = 0.5.dp)
                    }
                }
            }
        }
    }
}

@Preview(
    name = "设置页 · 灵动岛/透明度/备份/OTA",
    widthDp = 412,
    heightDp = 1280
)
@Composable
fun OriginOsGuidePreview() {
    QingJiTheme {
        Surface(color = MaterialTheme.colorScheme.background, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
            Box(modifier = Modifier.padding(top = 18.dp)) {
                OriginOsGuideContent(
                    status = OriginOsHealthStatus(
                        isVivoDevice = true,
                        notificationsGranted = true,
                        exactAlarmsGranted = true,
                        ignoringBatteryOptimizations = true,
                        overlayPermissionGranted = true,
                        installPackagesGranted = true,
                        vivoBackgroundConfirmed = true,
                        dynamicIslandEnabled = true,
                        dynamicIslandPreAlertEnabled = true,
                        lockScreenTodoEnabled = true,
                        widgetOpacityPercent = 85,
                        widgetPinnedCount = 1
                    ),
                    lastFeedback = PermissionVerificationFeedback(
                        setting = CheckableSetting.OVERLAY,
                        succeeded = true,
                        message = "「悬浮窗权限（灵动岛）」已验证开启成功"
                    ),
                    otaUiState = OtaUiState.UpToDate("1.4.0"),
                    otaFeedUrl = "http://192.168.1.8:8088/version.json",
                    otaAutoPushEnabled = true,
                    onLaunchSettingCheck = {},
                    onToggleDynamicIsland = {},
                    onToggleDynamicIslandPreAlert = {},
                    onAdjustIslandTopOffset = {},
                    onToggleLockScreenTodo = {},
                    onTestLockScreenTodo = {},
                    onOpenLockScreenChannelSettings = {},
                    onChangeWidgetOpacity = {},
                    onPreviewDynamicIsland = {},
                    onExportBackup = {},
                    onImportBackup = {},
                    onSaveOtaFeedUrl = {},
                    onToggleOtaAutoPush = {},
                    onCheckOtaNow = {},
                    onDownloadAndInstallOta = {},
                    onTestOtaPush = {}
                )
            }
        }
    }
}

@Preview(
    name = "苹果风一体化日期与滚轮时间选择器 · 浅色",
    widthDp = 412,
    heightDp = 620
)
@Preview(
    name = "苹果风一体化日期与滚轮时间选择器 · 深色",
    widthDp = 412,
    heightDp = 620,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
fun AppleDateTimePickerPreview() {
    QingJiTheme {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            AppleDateTimePickerContent(
                initialMillis = DateTimeUtil.tomorrowAt(9, 30),
                onDismiss = {},
                onConfirm = {}
            )
        }
    }
}

@Preview(
    name = "OriginOS 液态毛玻璃锁屏小组件（雪山亮壁纸实景模拟）",
    widthDp = 412,
    heightDp = 890
)
@Composable
fun OriginOsLockScreenLiquidGlassPreview() {
    QingJiTheme(darkTheme = true) {
        val sample = sampleUiState().allItems.filter { !it.isCompleted }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(890.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF4F7AC7),
                            Color(0xFF7CA0DE),
                            Color(0xFFD6C8C4),
                            Color(0xFFA28A88),
                            Color(0xFF6B7792)
                        )
                    )
                )
        ) {
            // 模拟原生 vivo 锁屏时间与天气挂件（0% ~ 35%）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 56.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Rounded.Lock, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.height(10.dp))
                Text("12/03周四", color = Color.White.copy(alpha = 0.92f), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text("20:02", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Normal, letterSpacing = (-1).sp)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(Color(0x2EFFFFFF))
                            .border(0.8.dp, Color(0x66FFFFFF), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("07:45", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                    Box(
                        modifier = Modifier
                            .width(156.dp)
                            .height(58.dp)
                            .clip(RoundedCornerShape(29.dp))
                            .background(Color(0x2EFFFFFF))
                            .border(0.8.dp, Color(0x66FFFFFF), RoundedCornerShape(29.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("13°C 雾  10~18°C", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // 位于 39% 高度处的新版液态毛玻璃锁屏待办小组件（与天气挂件保持呼吸感留白）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 347.dp, start = 38.dp, end = 38.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                LockScreenLiquidGlassWidgetCard(
                    items = sample,
                    onComplete = {},
                    onClose = {}
                )
            }

            // 模拟底部超声波指纹圆环（~70%）
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 626.dp)
                    .size(56.dp)
                    .clip(CircleShape)
                    .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape)
            )
        }
    }
}
