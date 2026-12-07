package com.qingji.todo.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmOn
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qingji.todo.data.ImagePathCodec
import com.qingji.todo.data.RepeatRule
import com.qingji.todo.data.SubTask
import com.qingji.todo.data.SubTaskCodec
import com.qingji.todo.data.TodoCategory
import com.qingji.todo.data.TodoItem
import com.qingji.todo.ota.OtaReleaseInfo
import com.qingji.todo.ota.OtaUiState
import com.qingji.todo.reminder.CalendarAccountInfo
import com.qingji.todo.ui.components.CalendarAgendaSheet
import com.qingji.todo.ui.components.LocalTodoImageThumbnail
import com.qingji.todo.ui.components.OriginOsGuideSheet
import com.qingji.todo.ui.components.StartupPermissionCheckDialog
import com.qingji.todo.ui.components.TodoEditorSheet
import com.qingji.todo.ui.components.TodoImagePreviewDialog
import com.qingji.todo.ui.components.VivoManualConfirmDialog
import com.qingji.todo.ui.theme.AppleBlue
import com.qingji.todo.ui.theme.AppleBlueDark
import com.qingji.todo.ui.theme.AppleGreen
import com.qingji.todo.ui.theme.AppleGreenDark
import com.qingji.todo.ui.theme.AppleOrange
import com.qingji.todo.ui.theme.AppleOrangeDark
import com.qingji.todo.ui.theme.AppleRed
import com.qingji.todo.ui.theme.AppleRedDark
import com.qingji.todo.util.DateGroupKind
import com.qingji.todo.util.DateTaskMarker
import com.qingji.todo.util.DateTimeUtil
import com.qingji.todo.util.DayPeriod
import com.qingji.todo.util.TodoDateGroup
import com.qingji.todo.util.TodoPeriodGroup
import com.qingji.todo.vivo.CheckableSetting
import com.qingji.todo.vivo.OriginOsHealthStatus
import com.qingji.todo.vivo.PermissionVerificationFeedback
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun MainScreen(
    uiState: MainUiState,
    healthStatus: OriginOsHealthStatus,
    externalEditTodoId: Long?,
    onConsumedExternalEdit: () -> Unit,
    showStartupPermissionDialog: Boolean,
    showSettingsSheet: Boolean,
    showVivoManualConfirmDialog: Boolean,
    lastVerificationFeedback: PermissionVerificationFeedback?,
    otaUiState: OtaUiState,
    otaFeedUrl: String,
    otaAutoPushEnabled: Boolean,
    calendarSyncInProgress: Boolean = false,
    writableCalendars: List<CalendarAccountInfo> = emptyList(),
    selectedCalendarId: Long = -1L,
    onDismissStartupDialog: () -> Unit,
    onSetShowSettingsSheet: (Boolean) -> Unit,
    onConfirmVivoBackground: (Boolean) -> Unit,
    onDismissVivoConfirmDialog: () -> Unit,
    onLaunchSettingCheck: (CheckableSetting) -> Unit,
    onSelectFilter: (TodoFilter) -> Unit,
    onSelectCategory: (TodoCategory?) -> Unit,
    onSelectDate: (LocalDate?) -> Unit = {},
    onAddTodo: (String, String, Long?, Boolean, RepeatRule, TodoCategory, List<SubTask>, Boolean, Boolean, List<String>) -> Unit,
    onUpdateTodo: (TodoItem) -> Unit,
    onToggleComplete: (Long) -> Unit,
    onPostponeOneDay: (Long, (Long?) -> Unit) -> Unit,
    onDeleteTodo: (TodoItem) -> Unit,
    onRestoreTodo: (TodoItem) -> Unit,
    onClearCompleted: () -> Unit,
    onToggleDynamicIsland: (Boolean) -> Unit,
    onToggleDynamicIslandPreAlert: (Boolean) -> Unit,
    onAdjustIslandTopOffset: (Int) -> Unit,
    onToggleLockScreenTodo: (Boolean) -> Unit,
    onToggleExcludeFromRecents: (Boolean) -> Unit = {},
    onToggleCalendarDefaultSync: (Boolean) -> Unit = {},
    onSyncAllTodosToCalendar: () -> Unit = {},
    onSelectCalendarAccount: (Long) -> Unit = {},
    onOpenSystemCalendar: () -> Unit = {},
    onRequestCalendarPermission: ((Boolean) -> Unit) -> Unit = { it(false) },
    onAddSystemAlarm: (String, Long, RepeatRule) -> Boolean = { _, _, _ -> false },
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
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var showEditor by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<TodoItem?>(null) }
    var editorInitialDueAtMillis by remember { mutableStateOf<Long?>(null) }
    var showCalendarSheet by remember { mutableStateOf(false) }
    var previewImagePath by remember { mutableStateOf<String?>(null) }

    // 支持从桌面小组件点击标题直达指定待办编辑页
    LaunchedEffect(externalEditTodoId, uiState.allItems) {
        val targetId = externalEditTodoId ?: return@LaunchedEffect
        val matched = uiState.allItems.firstOrNull { it.id == targetId }
        if (matched != null) {
            editingItem = matched
            showEditor = true
            onConsumedExternalEdit()
        }
    }

    val handleDeleteWithUndo: (TodoItem) -> Unit = { target ->
        onDeleteTodo(target)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = "已删除「${target.title}」",
                actionLabel = "撤销",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                onRestoreTodo(target)
            }
        }
    }

    val handlePostpone: (TodoItem) -> Unit = { target ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onPostponeOneDay(target.id) { newDue ->
            val label = newDue?.let { DateTimeUtil.formatDueLabel(it) } ?: "明天"
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    message = "已顺延「${target.title}」至 $label",
                    duration = SnackbarDuration.Short
                )
            }
        }
    }

    val blueAccent = if (dark) AppleBlueDark else AppleBlue
    val redAccent = if (dark) AppleRedDark else AppleRed
    val greenAccent = if (dark) AppleGreenDark else AppleGreen
    val orangeAccent = if (dark) AppleOrangeDark else AppleOrange
    val allAccent = if (dark) Color(0xFF636366) else Color(0xFF3A3A3C)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editingItem = null
                    editorInitialDueAtMillis = null
                    showEditor = true
                },
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                modifier = Modifier.navigationBarsPadding()
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "新提醒", modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text(text = "新提醒", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Apple 大标题栏
            item(key = "apple_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = DateTimeUtil.formatHeaderDate(),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "提醒事项",
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = { showCalendarSheet = true },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Box(modifier = Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.CalendarMonth,
                                    contentDescription = "打开全月日程日历",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Box {
                            Surface(
                                onClick = { onSetShowSettingsSheet(true) },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Box(modifier = Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = "灵动岛、小组件与备份设置",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            if (!healthStatus.coreReady || otaUiState is OtaUiState.Available) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(1.dp)
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(if (otaUiState is OtaUiState.Available) redAccent else orangeAccent)
                                )
                            }
                        }
                    }
                }
            }

            // 1.5 OTA 升级横幅
            if (otaUiState is OtaUiState.Available) {
                item(key = "ota_banner") {
                    Surface(
                        onClick = { onSetShowSettingsSheet(true) },
                        shape = RoundedCornerShape(16.dp),
                        color = blueAccent.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.SystemUpdate, null, tint = blueAccent, modifier = Modifier.size(19.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "发现新版本 v${otaUiState.info.versionName}，点击查看更新",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = blueAccent
                                )
                            }
                            Text("升级", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = blueAccent)
                        }
                    }
                }
            }

            // 1.6 权限回检即时状态条
            if (lastVerificationFeedback != null && !showStartupPermissionDialog && !showSettingsSheet) {
                item(key = "verification_feedback") {
                    val fbColor = if (lastVerificationFeedback.succeeded) greenAccent else orangeAccent
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = fbColor.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (lastVerificationFeedback.succeeded) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = fbColor,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = lastVerificationFeedback.message,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = fbColor,
                                modifier = Modifier.weight(1f)
                            )
                            if (!lastVerificationFeedback.succeeded) {
                                TextButton(onClick = { onLaunchSettingCheck(lastVerificationFeedback.setting) }) {
                                    Text("重试", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = fbColor)
                                }
                            }
                        }
                    }
                }
            }

            // 2. Apple 2×2 智能汇总网格
            item(key = "apple_bento_grid") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AppleSummaryTile(
                            title = TodoFilter.TODAY.label,
                            count = uiState.todayPendingCount,
                            icon = Icons.Rounded.Today,
                            accentColor = blueAccent,
                            selected = uiState.filter == TodoFilter.TODAY,
                            onClick = { onSelectFilter(TodoFilter.TODAY) },
                            modifier = Modifier.weight(1f)
                        )
                        AppleSummaryTile(
                            title = TodoFilter.SCHEDULED.label,
                            count = uiState.scheduledCount,
                            icon = Icons.Rounded.CalendarMonth,
                            accentColor = redAccent,
                            selected = uiState.filter == TodoFilter.SCHEDULED,
                            onClick = { onSelectFilter(TodoFilter.SCHEDULED) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AppleSummaryTile(
                            title = TodoFilter.ALL.label,
                            count = uiState.pendingCount,
                            icon = Icons.Rounded.Inbox,
                            accentColor = allAccent,
                            selected = uiState.filter == TodoFilter.ALL,
                            onClick = { onSelectFilter(TodoFilter.ALL) },
                            modifier = Modifier.weight(1f)
                        )
                        AppleSummaryTile(
                            title = TodoFilter.COMPLETED.label,
                            count = uiState.completedCount,
                            icon = Icons.Rounded.CheckCircle,
                            accentColor = greenAccent,
                            selected = uiState.filter == TodoFilter.COMPLETED,
                            onClick = { onSelectFilter(TodoFilter.COMPLETED) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 2.5 日期索引条（全部 / 今日 / 明日 / 后天 + 7天快捷轨道 + 一键拉出全月日历）
            item(key = "apple_date_index") {
                AppleDateIndexCard(
                    selectedDate = uiState.selectedDate,
                    dateMarkers = uiState.dateMarkers,
                    blueAccent = blueAccent,
                    redAccent = redAccent,
                    greenAccent = greenAccent,
                    onSelectDate = onSelectDate,
                    onOpenFullCalendar = { showCalendarSheet = true }
                )
            }

            // 3. 分区标题 + 分组极简胶囊筛选条
            item(key = "section_header") {
                val today = remember { LocalDate.now() }
                val activeHeaderTitle = uiState.selectedDate?.let { d ->
                    val (t, sub) = DateTimeUtil.formatDateSectionHeader(d, today)
                    "$t · $sub"
                } ?: uiState.filter.sectionTitle

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = activeHeaderTitle,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            if (uiState.overdueCount > 0 && uiState.filter != TodoFilter.COMPLETED && uiState.selectedDate == null) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${uiState.overdueCount} 项逾期",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = redAccent
                                )
                            }
                        }

                        when {
                            uiState.selectedDate != null -> {
                                TextButton(
                                    onClick = { onSelectDate(null) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "查看全部日期",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = blueAccent
                                    )
                                }
                            }

                            uiState.filter == TodoFilter.COMPLETED && uiState.completedCount > 0 -> {
                                TextButton(
                                    onClick = onClearCompleted,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(text = "清除全部", fontSize = 13.sp, color = redAccent)
                                }
                            }

                            healthStatus.widgetPinnedCount == 0 -> {
                                TextButton(
                                    onClick = { onLaunchSettingCheck(CheckableSetting.PIN_WIDGET) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "+ 桌面小组件",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = blueAccent
                                    )
                                }
                            }
                        }
                    }

                    // 极简分组胶囊（全部分组 / 工作 / 生活 / 购物）
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        CategoryPill(
                            label = "全部分组",
                            dotColor = null,
                            selected = uiState.selectedCategory == null,
                            onClick = { onSelectCategory(null) }
                        )
                        listOf(TodoCategory.WORK, TodoCategory.LIFE, TodoCategory.SHOPPING).forEach { cat ->
                            CategoryPill(
                                label = cat.label,
                                dotColor = cat.dotColor(),
                                selected = uiState.selectedCategory == cat,
                                onClick = { onSelectCategory(if (uiState.selectedCategory == cat) null else cat) }
                            )
                        }
                    }
                }
            }

            // 4. 智能分组列表：
            //    - 选中具体某一天（如今日/明日/日历某日）：仅展示当天待办，并按 上午 / 下午 / 晚上 分组（今日顶部附带往日逾期未完成）
            //    - 查看全部 / 计划 / 已完成：先按日期分组（已逾期 / 今天 / 明天 / 12月8日… / 全天未设时间），绝不把不同日期的下午混在一起
            val hasAnyToShow = uiState.visibleItems.isNotEmpty() || uiState.priorOverdueItems.isNotEmpty()
            if (!hasAnyToShow) {
                item(key = "apple_empty_card") {
                    AppleEmptyCard(
                        filter = uiState.filter,
                        selectedDate = uiState.selectedDate,
                        onCreateClick = {
                            editingItem = null
                            editorInitialDueAtMillis = uiState.selectedDate?.let { DateTimeUtil.dateAt(it, 9, 0) }
                            showEditor = true
                        }
                    )
                }
            } else if (uiState.selectedDate != null) {
                // 单日模式：先展示往日未完成逾期项（仅查看今日时出现）
                if (uiState.priorOverdueItems.isNotEmpty()) {
                    item(key = "prior_overdue_group") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            DateSectionHeader(
                                title = "已逾期",
                                subtitle = "往日未完成事项",
                                count = uiState.priorOverdueItems.size,
                                doneCount = 0,
                                accentColor = redAccent,
                                onHeaderClick = null
                            )
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    uiState.priorOverdueItems.forEachIndexed { index, item ->
                                        key("overdue_${item.id}") {
                                            SwipeableAppleTodoRow(
                                                item = item,
                                                periodAccent = redAccent,
                                                greenAccent = greenAccent,
                                                redAccent = redAccent,
                                                orangeAccent = orangeAccent,
                                                onToggle = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onToggleComplete(item.id)
                                                },
                                                onClick = {
                                                    editingItem = item
                                                    editorInitialDueAtMillis = null
                                                    showEditor = true
                                                },
                                                onSwipeDelete = { handleDeleteWithUndo(item) },
                                                onSwipePostpone = { handlePostpone(item) },
                                                onPreviewImage = { previewImagePath = it }
                                            )
                                            if (index < uiState.priorOverdueItems.lastIndex) {
                                                HorizontalDivider(
                                                    modifier = Modifier.padding(start = 82.dp, end = 16.dp),
                                                    thickness = 0.5.dp,
                                                    color = MaterialTheme.colorScheme.outlineVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 单日模式：按 上午 / 下午 / 晚上 清晰分组
                val periodGroups = DateTimeUtil.groupByDayPeriod(uiState.visibleItems)
                periodGroups.forEach { group ->
                    item(key = "period_${uiState.selectedDate}_${group.period.name}") {
                        val periodAccent = group.period.accentColor(
                            dark = dark,
                            orangeAccent = orangeAccent,
                            mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PeriodSectionHeader(
                                group = group,
                                accentColor = periodAccent
                            )
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    group.items.forEachIndexed { index, item ->
                                        key(item.id) {
                                            SwipeableAppleTodoRow(
                                                item = item,
                                                periodAccent = periodAccent,
                                                greenAccent = greenAccent,
                                                redAccent = redAccent,
                                                orangeAccent = orangeAccent,
                                                onToggle = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onToggleComplete(item.id)
                                                },
                                                onClick = {
                                                    editingItem = item
                                                    editorInitialDueAtMillis = null
                                                    showEditor = true
                                                },
                                                onSwipeDelete = { handleDeleteWithUndo(item) },
                                                onSwipePostpone = { handlePostpone(item) },
                                                onPreviewImage = { previewImagePath = it }
                                            )
                                            if (index < group.items.lastIndex) {
                                                HorizontalDivider(
                                                    modifier = Modifier.padding(start = 82.dp, end = 16.dp),
                                                    thickness = 0.5.dp,
                                                    color = MaterialTheme.colorScheme.outlineVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                item(key = "swipe_hint_day") {
                    Text(
                        text = "提示：点击右侧状态可快速切换完成 · 右滑顺延 1 天 · 左滑删除（支持撤销）",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            } else {
                // 跨日期模式（全部 / 计划 / 已完成）：严格按日期分组，绝不混淆不同天的上午/下午/晚上
                val dateGroups = DateTimeUtil.groupByDate(
                    items = uiState.visibleItems,
                    descendingDates = uiState.filter == TodoFilter.COMPLETED
                )
                dateGroups.forEach { dateGroup ->
                    item(key = "date_${dateGroup.kind.name}_${dateGroup.date ?: "none"}") {
                        val groupAccent = when (dateGroup.kind) {
                            DateGroupKind.OVERDUE -> redAccent
                            DateGroupKind.SCHEDULED_DATE -> if (dateGroup.date == LocalDate.now()) blueAccent else orangeAccent
                            DateGroupKind.UNSCHEDULED -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        val doneCount = dateGroup.items.count { it.isCompleted }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            DateSectionHeader(
                                title = dateGroup.title,
                                subtitle = dateGroup.subtitle,
                                count = dateGroup.items.size,
                                doneCount = doneCount,
                                accentColor = groupAccent,
                                onHeaderClick = dateGroup.date?.let { d -> { onSelectDate(d) } }
                            )
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    dateGroup.items.forEachIndexed { index, item ->
                                        val rowPeriodAccent = DateTimeUtil.getDayPeriod(item.dueAtMillis).accentColor(
                                            dark = dark,
                                            orangeAccent = orangeAccent,
                                            mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        key(item.id) {
                                            SwipeableAppleTodoRow(
                                                item = item,
                                                periodAccent = rowPeriodAccent,
                                                greenAccent = greenAccent,
                                                redAccent = redAccent,
                                                orangeAccent = orangeAccent,
                                                onToggle = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onToggleComplete(item.id)
                                                },
                                                onClick = {
                                                    editingItem = item
                                                    editorInitialDueAtMillis = null
                                                    showEditor = true
                                                },
                                                onSwipeDelete = { handleDeleteWithUndo(item) },
                                                onSwipePostpone = { handlePostpone(item) },
                                                onPreviewImage = { previewImagePath = it }
                                            )
                                            if (index < dateGroup.items.lastIndex) {
                                                HorizontalDivider(
                                                    modifier = Modifier.padding(start = 82.dp, end = 16.dp),
                                                    thickness = 0.5.dp,
                                                    color = MaterialTheme.colorScheme.outlineVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                item(key = "swipe_hint_all") {
                    Text(
                        text = "提示：点击日期标题或上方索引可进入单日时段视图 · 点击右上角「月历」查看全部日程",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }
        }
    }

    if (showCalendarSheet) {
        CalendarAgendaSheet(
            allItems = uiState.allItems,
            initialSelectedDate = uiState.selectedDate ?: LocalDate.now(),
            onSelectDateAndClose = { pickedDate ->
                onSelectDate(pickedDate)
                showCalendarSheet = false
            },
            onToggleComplete = { id ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onToggleComplete(id)
            },
            onEditTodo = { item ->
                showCalendarSheet = false
                editingItem = item
                editorInitialDueAtMillis = null
                showEditor = true
            },
            onCreateTodoForDate = { targetDate ->
                showCalendarSheet = false
                editingItem = null
                editorInitialDueAtMillis = DateTimeUtil.dateAt(targetDate, 9, 0)
                showEditor = true
            },
            onDismiss = { showCalendarSheet = false }
        )
    }

    if (showEditor) {
        TodoEditorSheet(
            editingItem = editingItem,
            initialDueAtMillis = editorInitialDueAtMillis,
            defaultSyncToCalendar = healthStatus.calendarDefaultSyncEnabled,
            calendarPermissionGranted = healthStatus.calendarPermissionGranted,
            onRequestCalendarPermission = onRequestCalendarPermission,
            onAddSystemAlarm = onAddSystemAlarm,
            onDismiss = {
                showEditor = false
                editorInitialDueAtMillis = null
            },
            onSave = { title, note, dueAt, reminder, repeat, category, subtasks, syncToCalendar, systemAlarmAdded, imagePaths ->
                val current = editingItem
                if (current == null) {
                    onAddTodo(
                        title,
                        note,
                        dueAt,
                        reminder,
                        repeat,
                        category,
                        subtasks,
                        syncToCalendar,
                        systemAlarmAdded,
                        imagePaths
                    )
                } else {
                    onUpdateTodo(
                        current.copy(
                            title = title,
                            note = note,
                            dueAtMillis = dueAt,
                            reminderEnabled = reminder,
                            repeatRule = repeat.name,
                            category = category.name,
                            subtasksJson = SubTaskCodec.encode(subtasks),
                            syncToCalendar = syncToCalendar,
                            systemAlarmAdded = systemAlarmAdded,
                            imagePathsJson = ImagePathCodec.encode(imagePaths)
                        )
                    )
                }
                showEditor = false
                editorInitialDueAtMillis = null
            },
            onDelete = if (editingItem != null) {
                { target ->
                    showEditor = false
                    editorInitialDueAtMillis = null
                    handleDeleteWithUndo(target)
                }
            } else null
        )
    }

    if (showStartupPermissionDialog) {
        StartupPermissionCheckDialog(
            status = healthStatus,
            lastFeedback = lastVerificationFeedback,
            onLaunchSetting = onLaunchSettingCheck,
            onDismiss = onDismissStartupDialog
        )
    }

    if (showSettingsSheet) {
        OriginOsGuideSheet(
            status = healthStatus,
            lastFeedback = lastVerificationFeedback,
            otaUiState = otaUiState,
            otaFeedUrl = otaFeedUrl,
            otaAutoPushEnabled = otaAutoPushEnabled,
            calendarSyncInProgress = calendarSyncInProgress,
            writableCalendars = writableCalendars,
            selectedCalendarId = selectedCalendarId,
            onDismiss = { onSetShowSettingsSheet(false) },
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

    if (showVivoManualConfirmDialog) {
        VivoManualConfirmDialog(
            onConfirmed = { onConfirmVivoBackground(true) },
            onRetry = {
                onDismissVivoConfirmDialog()
                onLaunchSettingCheck(CheckableSetting.VIVO_AUTOSTART)
            },
            onDismiss = onDismissVivoConfirmDialog
        )
    }

    previewImagePath?.let { path ->
        TodoImagePreviewDialog(
            imagePath = path,
            onDismiss = { previewImagePath = null }
        )
    }
}

@Composable
private fun CategoryPill(
    label: String,
    dotColor: Color?,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (selected) Color.White else dotColor)
                )
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun DayPeriod.accentColor(
    dark: Boolean,
    orangeAccent: Color,
    mutedColor: Color
): Color = when (this) {
    DayPeriod.MORNING -> if (dark) Color(0xFFFFC107) else Color(0xFFE09100)
    DayPeriod.AFTERNOON -> orangeAccent
    DayPeriod.EVENING -> if (dark) Color(0xFF8E8DFF) else Color(0xFF5856D6)
    DayPeriod.UNSCHEDULED -> mutedColor
}

private fun DayPeriod.icon(): ImageVector = when (this) {
    DayPeriod.MORNING -> Icons.Rounded.WbSunny
    DayPeriod.AFTERNOON -> Icons.Rounded.LightMode
    DayPeriod.EVENING -> Icons.Rounded.NightsStay
    DayPeriod.UNSCHEDULED -> Icons.Rounded.Schedule
}

@Composable
private fun PeriodSectionHeader(
    group: TodoPeriodGroup,
    accentColor: Color
) {
    val doneCount = group.items.count { it.isCompleted }
    val totalCount = group.items.size
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = group.period.icon(),
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(13.dp)
                )
            }
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = group.period.sectionLabel,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        Text(
            text = if (doneCount > 0) "已完成 $doneCount/$totalCount" else "$totalCount 项",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableAppleTodoRow(
    item: TodoItem,
    periodAccent: Color,
    greenAccent: Color,
    redAccent: Color,
    orangeAccent: Color,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    onSwipeDelete: () -> Unit,
    onSwipePostpone: () -> Unit,
    onPreviewImage: (String) -> Unit = {}
) {
    val latestDelete by rememberUpdatedState(onSwipeDelete)
    val latestPostpone by rememberUpdatedState(onSwipePostpone)
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.EndToStart -> {
                    latestDelete()
                    true
                }
                SwipeToDismissBoxValue.StartToEnd -> {
                    latestPostpone()
                    false // 顺延后自动弹回原位
                }
                SwipeToDismissBoxValue.Settled -> true // 必须返回 true，允许随时弹回静止态
            }
        }
    )

    // 防止撤销恢复或列表复用时残留红色删除背景
    LaunchedEffect(item.id) {
        if (dismissState.currentValue != SwipeToDismissBoxValue.Settled) {
            dismissState.snapTo(SwipeToDismissBoxValue.Settled)
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            val dir = dismissState.dismissDirection
            val bg = when (dir) {
                SwipeToDismissBoxValue.EndToStart -> redAccent
                SwipeToDismissBoxValue.StartToEnd -> orangeAccent
                else -> Color.Transparent
            }
            val align = if (dir == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bg)
                    .padding(horizontal = 20.dp),
                contentAlignment = align
            ) {
                if (dir == SwipeToDismissBoxValue.EndToStart) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.DeleteOutline, null, tint = Color.White, modifier = Modifier.size(19.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("删除", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                } else if (dir == SwipeToDismissBoxValue.StartToEnd) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Schedule, null, tint = Color.White, modifier = Modifier.size(19.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("顺延1天", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    ) {
        AppleTodoRowContent(
            item = item,
            periodAccent = periodAccent,
            greenAccent = greenAccent,
            redAccent = redAccent,
            onToggle = onToggle,
            onClick = onClick,
            onPreviewImage = onPreviewImage
        )
    }
}

@Composable
private fun AppleTodoRowContent(
    item: TodoItem,
    periodAccent: Color,
    greenAccent: Color,
    redAccent: Color,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    onPreviewImage: (String) -> Unit = {}
) {
    val now = System.currentTimeMillis()
    val overdue = DateTimeUtil.isOverdue(item.dueAtMillis, item.isCompleted, now)
    val period = DateTimeUtil.getDayPeriod(item.dueAtMillis)
    val timeOnly = item.dueAtMillis?.let { DateTimeUtil.formatTimeOnly(it) }
    val shortDateTag = item.dueAtMillis?.let { DateTimeUtil.formatShortDateTag(it, now) }
    val repeat = item.repeatEnum()
    val category = item.categoryEnum()
    val subtasks = remember(item.subtasksJson) { item.subtasks() }
    val imagePaths = remember(item.imagePathsJson) { item.imagePaths() }

    val statusColor by animateColorAsState(
        targetValue = when {
            item.isCompleted -> greenAccent
            overdue -> redAccent
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "apple_status_color"
    )
    val statusBgColor by animateColorAsState(
        targetValue = when {
            item.isCompleted -> greenAccent.copy(alpha = 0.13f)
            overdue -> redAccent.copy(alpha = 0.11f)
            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.08f)
        },
        label = "apple_status_bg"
    )
    val indicatorBarColor = when {
        item.isCompleted -> greenAccent.copy(alpha = 0.45f)
        overdue -> redAccent
        else -> periodAccent
    }
    val timePrimaryColor = when {
        item.isCompleted -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
        overdue -> redAccent
        else -> MaterialTheme.colorScheme.onSurface
    }
    val periodTagColor = when {
        item.isCompleted -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        overdue -> redAccent
        else -> periodAccent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 1. 左侧：时间 + 上午/下午/晚上（非今天时补充日期短标）
        Column(
            modifier = Modifier.width(56.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (timeOnly != null) {
                Text(
                    text = timeOnly,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                    color = timePrimaryColor,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = period.shortLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = periodTagColor,
                    maxLines = 1
                )
                if (shortDateTag != null) {
                    Text(
                        text = shortDateTag,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (overdue) redAccent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        maxLines = 1
                    )
                }
            } else {
                Text(
                    text = "全天",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (item.isCompleted) 0.55f else 0.85f),
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = "未定时",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        // 时段竖向色条
        Box(
            modifier = Modifier
                .width(2.5.dp)
                .height(34.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(indicatorBarColor)
        )

        Spacer(modifier = Modifier.width(10.dp))

        // 2. 中间：待办标题、备注与辅助标签
        Column(
            modifier = Modifier.weight(1f)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.title,
                    fontSize = 15.5.sp,
                    fontWeight = if (item.isCompleted) FontWeight.Normal else FontWeight.Medium,
                    color = if (item.isCompleted) {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    textDecoration = if (item.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (category != TodoCategory.GENERAL) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(category.dotColor())
                    )
                }
            }

            if (item.note.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = item.note,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (item.isCompleted) 0.55f else 0.88f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (imagePaths.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val visibleThumbs = imagePaths.take(3)
                    visibleThumbs.forEach { path ->
                        LocalTodoImageThumbnail(
                            path = path,
                            size = 42.dp,
                            cornerRadius = 8.dp,
                            onClick = { onPreviewImage(path) }
                        )
                    }
                    if (imagePaths.size > 3) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable(onClick = onClick),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "+${imagePaths.size - 3}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            val showMeta = item.reminderEnabled || repeat != RepeatRule.NONE || subtasks.isNotEmpty() || item.syncToCalendar || item.systemAlarmAdded
            if (showMeta) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (item.reminderEnabled) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Alarm,
                                contentDescription = null,
                                tint = if (overdue) redAccent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = "提醒",
                                fontSize = 11.sp,
                                color = if (overdue) redAccent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                            )
                        }
                    }

                    if (item.syncToCalendar && item.dueAtMillis != null) {
                        val synced = item.calendarEventId != null
                        val calTint = if (synced) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                        } else {
                            AppleOrange.copy(alpha = 0.9f)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.EventAvailable,
                                contentDescription = null,
                                tint = calTint,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = if (synced) "已同步日历" else "待同步日历",
                                fontSize = 11.sp,
                                color = calTint
                            )
                        }
                    }

                    if (item.systemAlarmAdded && item.dueAtMillis != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.AlarmOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = "闹钟",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                            )
                        }
                    }

                    if (repeat != RepeatRule.NONE) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Repeat, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = repeat.label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    if (subtasks.isNotEmpty()) {
                        val doneCount = subtasks.count { it.isDone }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Checklist, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = "$doneCount/${subtasks.size}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        // 3. 右侧：完成状态胶囊（点击直接切换完成/未完成）
        Surface(
            onClick = onToggle,
            shape = RoundedCornerShape(12.dp),
            color = statusBgColor
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, statusColor, CircleShape)
                        .padding(2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.isCompleted) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(greenAccent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "已完成",
                                tint = Color.White,
                                modifier = Modifier.size(9.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = when {
                        item.isCompleted -> "已完成"
                        overdue -> "已逾期"
                        else -> "未完成"
                    },
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = statusColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun AppleSummaryTile(
    title: String,
    count: Int,
    icon: ImageVector,
    accentColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = if (selected) BorderStroke(1.5.dp, accentColor) else null,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, null, tint = Color.White, modifier = Modifier.size(17.dp))
                }
                Text(
                    text = count.toString(),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AppleDateIndexCard(
    selectedDate: LocalDate?,
    dateMarkers: Map<LocalDate, DateTaskMarker>,
    blueAccent: Color,
    redAccent: Color,
    greenAccent: Color,
    onSelectDate: (LocalDate?) -> Unit,
    onOpenFullCalendar: () -> Unit
) {
    val today = remember { LocalDate.now() }
    val tomorrow = today.plusDays(1)
    val dayAfterTomorrow = today.plusDays(2)

    // 7 天快选轨道：默认从今天往后 7 天；若用户从全月日历选了更远日期，则以该周为轨道中心
    val railStartDate = remember(selectedDate, today) {
        when {
            selectedDate == null -> today
            !selectedDate.isBefore(today) && !selectedDate.isAfter(today.plusDays(6)) -> today
            else -> selectedDate.minusDays(2)
        }
    }
    val railDates = remember(railStartDate) {
        List(7) { offset -> railStartDate.plusDays(offset.toLong()) }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 第一行：全部 / 今日 / 明日 / 后天 + 一键拉出全月日历
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DateQuickChip(
                        label = "全部",
                        selected = selectedDate == null,
                        accentColor = blueAccent,
                        onClick = { onSelectDate(null) }
                    )
                    DateQuickChip(
                        label = "今日",
                        selected = selectedDate == today,
                        accentColor = blueAccent,
                        onClick = { onSelectDate(if (selectedDate == today) null else today) }
                    )
                    DateQuickChip(
                        label = "明日",
                        selected = selectedDate == tomorrow,
                        accentColor = blueAccent,
                        onClick = { onSelectDate(if (selectedDate == tomorrow) null else tomorrow) }
                    )
                    DateQuickChip(
                        label = "后天",
                        selected = selectedDate == dayAfterTomorrow,
                        accentColor = blueAccent,
                        onClick = { onSelectDate(if (selectedDate == dayAfterTomorrow) null else dayAfterTomorrow) }
                    )
                    if (selectedDate != null &&
                        selectedDate != today &&
                        selectedDate != tomorrow &&
                        selectedDate != dayAfterTomorrow
                    ) {
                        DateQuickChip(
                            label = DateTimeUtil.formatDateChipLabel(selectedDate, today),
                            selected = true,
                            accentColor = blueAccent,
                            onClick = { onSelectDate(null) }
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    onClick = onOpenFullCalendar,
                    shape = RoundedCornerShape(11.dp),
                    color = blueAccent.copy(alpha = 0.12f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CalendarMonth,
                            contentDescription = "打开全月日历",
                            tint = blueAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "月历",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = blueAccent
                        )
                    }
                }
            }

            // 第二行：7 天可视化日期轨道（带日程红/蓝/绿圆点）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                railDates.forEach { d ->
                    val isSelected = selectedDate == d
                    val isToday = d == today
                    val marker = dateMarkers[d]
                    val topLabel = when (d) {
                        today -> "今"
                        tomorrow -> "明"
                        dayAfterTomorrow -> "后"
                        else -> DateTimeUtil.weekdayChar(d.dayOfWeek)
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) blueAccent.copy(alpha = 0.10f) else Color.Transparent)
                            .clickable { onSelectDate(if (isSelected) null else d) }
                            .padding(vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = topLabel,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                            color = when {
                                isSelected -> blueAccent
                                isToday -> blueAccent
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isSelected -> blueAccent
                                        isToday -> blueAccent.copy(alpha = 0.14f)
                                        else -> Color.Transparent
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = d.dayOfMonth.toString(),
                                fontSize = 13.5.sp,
                                fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.SemiBold,
                                color = when {
                                    isSelected -> Color.White
                                    isToday -> blueAccent
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Box(modifier = Modifier.height(5.dp), contentAlignment = Alignment.Center) {
                            if (marker != null && marker.totalCount > 0) {
                                val dotColor = when {
                                    marker.overdueCount > 0 -> redAccent
                                    marker.pendingCount > 0 -> blueAccent
                                    else -> greenAccent
                                }
                                Box(
                                    modifier = Modifier
                                        .size(4.5.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DateQuickChip(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) accentColor else MaterialTheme.colorScheme.background
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun DateSectionHeader(
    title: String,
    subtitle: String?,
    count: Int,
    doneCount: Int,
    accentColor: Color,
    onHeaderClick: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .then(if (onHeaderClick != null) Modifier.clickable(onClick = onHeaderClick) else Modifier)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(13.dp)
                )
            }
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Text(
            text = if (doneCount > 0) "已完成 $doneCount/$count" else "$count 项",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AppleEmptyCard(
    filter: TodoFilter,
    selectedDate: LocalDate? = null,
    onCreateClick: () -> Unit
) {
    val today = remember { LocalDate.now() }
    val (title, subtitle) = if (selectedDate != null) {
        val label = DateTimeUtil.formatDateChipLabel(selectedDate, today)
        "${label}暂无日程提醒" to "点击下方直接为${label}添加提醒，或切换上方日期索引查看其他日期"
    } else {
        when (filter) {
            TodoFilter.TODAY -> "今天没有到期提醒" to "享受专注的一天，或点击右下角新建"
            TodoFilter.SCHEDULED -> "暂无定时计划" to "输入“明天下午3点开会”可智能解析提醒时间"
            TodoFilter.ALL -> "暂无提醒事项" to "点击右下角「新提醒」或桌面小组件「+」快速记录"
            TodoFilter.COMPLETED -> "暂无已完成事项" to "勾选完成后的待办将收纳在这里"
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 34.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Spacer(modifier = Modifier.height(6.dp))
            Text(subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (filter != TodoFilter.COMPLETED) {
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(onClick = onCreateClick) {
                    val btnText = if (selectedDate != null) {
                        "+ 为${DateTimeUtil.formatDateChipLabel(selectedDate, today)}新建"
                    } else {
                        "+ 立即新建"
                    }
                    Text(btnText, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
