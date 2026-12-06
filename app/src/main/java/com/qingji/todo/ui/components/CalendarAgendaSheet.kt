package com.qingji.todo.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qingji.todo.data.RepeatRule
import com.qingji.todo.data.TodoItem
import com.qingji.todo.ui.theme.AppleBlue
import com.qingji.todo.ui.theme.AppleBlueDark
import com.qingji.todo.ui.theme.AppleGreen
import com.qingji.todo.ui.theme.AppleGreenDark
import com.qingji.todo.ui.theme.AppleRed
import com.qingji.todo.ui.theme.AppleRedDark
import com.qingji.todo.util.DateTimeUtil
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/**
 * 苹果极简风全月日程日历抽屉：
 * - 支持任意月份切换、回到今日、日期圆点状态标记（逾期红 / 待办蓝 / 全完成绿）
 * - 下方支持切换「当天日程」与「本月全部日程」，并可直接勾选完成、点击编辑、为指定日期新建提醒或应用到首页筛选
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarAgendaSheet(
    allItems: List<TodoItem>,
    initialSelectedDate: LocalDate,
    onSelectDateAndClose: (LocalDate?) -> Unit,
    onToggleComplete: (Long) -> Unit,
    onEditTodo: (TodoItem) -> Unit,
    onCreateTodoForDate: (LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val dark = isSystemInDarkTheme()
    val blue = if (dark) AppleBlueDark else AppleBlue
    val green = if (dark) AppleGreenDark else AppleGreen
    val red = if (dark) AppleRedDark else AppleRed

    val today = remember { LocalDate.now() }
    var focusedDate by remember(initialSelectedDate) { mutableStateOf(initialSelectedDate) }
    var currentMonth by remember(initialSelectedDate) { mutableStateOf(YearMonth.from(initialSelectedDate)) }
    var showWholeMonth by remember { mutableStateOf(false) }

    val now = System.currentTimeMillis()
    val markers = remember(allItems, now) { DateTimeUtil.buildDateTaskMarkers(allItems, now) }

    val monthScheduledItems = remember(allItems, currentMonth) {
        allItems.filter { item ->
            val d = DateTimeUtil.toLocalDate(item.dueAtMillis)
            d != null && YearMonth.from(d) == currentMonth
        }
    }
    val focusedDayItems = remember(allItems, focusedDate, now) {
        DateTimeUtil.filterItemsForDate(
            items = allItems,
            targetDate = focusedDate,
            includePriorOverdueOnToday = false,
            nowMillis = now
        ).second
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 26.dp)
        ) {
            // 顶部标题栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarMonth,
                        contentDescription = null,
                        tint = blue,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "日程日历",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onSelectDateAndClose(null) }) {
                        Text("看全部日期", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = blue)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭", modifier = Modifier.size(20.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 月历卡片
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
                    // 月份导航条
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { currentMonth = currentMonth.minusMonths(1) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "上个月")
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${currentMonth.year}年${currentMonth.monthValue}月",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = blue.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = "本月 ${monthScheduledItems.size} 项",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = blue,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                            if (currentMonth != YearMonth.from(today) || focusedDate != today) {
                                Surface(
                                    onClick = {
                                        currentMonth = YearMonth.from(today)
                                        focusedDate = today
                                        showWholeMonth = false
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.background
                                ) {
                                    Text(
                                        text = "回今天",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = blue,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = { currentMonth = currentMonth.plusMonths(1) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "下个月")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // 星期表头（周一到周日）
                    Row(modifier = Modifier.fillMaxWidth()) {
                        listOf("一", "二", "三", "四", "五", "六", "日").forEachIndexed { idx, label ->
                            Text(
                                text = label,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (idx >= 5) {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // 月历网格
                    val firstDayOfMonth = currentMonth.atDay(1)
                    val leadingEmpty = (firstDayOfMonth.dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7
                    val totalDays = currentMonth.lengthOfMonth()
                    val totalCells = ((leadingEmpty + totalDays + 6) / 7) * 7
                    val gridStart = firstDayOfMonth.minusDays(leadingEmpty.toLong())

                    for (week in 0 until (totalCells / 7)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            for (col in 0 until 7) {
                                val cellDate = gridStart.plusDays((week * 7 + col).toLong())
                                val inCurrentMonth = YearMonth.from(cellDate) == currentMonth
                                val isToday = cellDate == today
                                val isSelected = !showWholeMonth && cellDate == focusedDate
                                val marker = markers[cellDate]

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            focusedDate = cellDate
                                            currentMonth = YearMonth.from(cellDate)
                                            showWholeMonth = false
                                        }
                                        .padding(vertical = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    when {
                                                        isSelected -> blue
                                                        isToday -> blue.copy(alpha = 0.14f)
                                                        else -> Color.Transparent
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = cellDate.dayOfMonth.toString(),
                                                fontSize = 14.sp,
                                                fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                                                color = when {
                                                    isSelected -> Color.White
                                                    isToday -> blue
                                                    inCurrentMonth -> MaterialTheme.colorScheme.onSurface
                                                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                                }
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(3.dp))

                                        // 日程圆点标记
                                        Box(
                                            modifier = Modifier.height(6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (marker != null && marker.totalCount > 0) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    val dotColor = when {
                                                        marker.overdueCount > 0 -> red
                                                        marker.pendingCount > 0 -> blue
                                                        else -> green
                                                    }
                                                    val dotCount = marker.totalCount.coerceAtMost(3)
                                                    repeat(dotCount) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(4.5.dp)
                                                                .clip(CircleShape)
                                                                .background(
                                                                    if (inCurrentMonth) dotColor else dotColor.copy(alpha = 0.35f)
                                                                )
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 视图切换：当天日程 vs 本月全部日程
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val (dayTitle, daySub) = DateTimeUtil.formatDateSectionHeader(focusedDate, today)
                Surface(
                    onClick = { showWholeMonth = false },
                    shape = RoundedCornerShape(12.dp),
                    color = if (!showWholeMonth) blue else MaterialTheme.colorScheme.surface,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "$dayTitle · ${focusedDayItems.size} 项",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (!showWholeMonth) Color.White else MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 9.dp, horizontal = 8.dp)
                    )
                }
                Surface(
                    onClick = { showWholeMonth = true },
                    shape = RoundedCornerShape(12.dp),
                    color = if (showWholeMonth) blue else MaterialTheme.colorScheme.surface,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "本月全部 · ${monthScheduledItems.size} 项",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (showWholeMonth) Color.White else MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 9.dp, horizontal = 8.dp)
                    )
                }
                // 快速应用该日期到首页
                if (!showWholeMonth) {
                    Surface(
                        onClick = { onSelectDateAndClose(focusedDate) },
                        shape = RoundedCornerShape(12.dp),
                        color = blue.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = "首页看这天",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = blue,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (!showWholeMonth) {
                // 选中日期的日程列表
                val (dayTitle, daySub) = DateTimeUtil.formatDateSectionHeader(focusedDate, today)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "$dayTitle（$daySub）",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Surface(
                        onClick = { onCreateTodoForDate(focusedDate) },
                        shape = RoundedCornerShape(10.dp),
                        color = blue.copy(alpha = 0.12f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Add, null, tint = blue, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("在这天新建", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = blue)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))

                if (focusedDayItems.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "这一天还没有安排提醒",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            TextButton(onClick = { onCreateTodoForDate(focusedDate) }) {
                                Text("+ 为 $dayTitle 添加待办", fontWeight = FontWeight.SemiBold, color = blue)
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            focusedDayItems.forEachIndexed { idx, item ->
                                CalendarAgendaTodoRow(
                                    item = item,
                                    nowMillis = now,
                                    blue = blue,
                                    green = green,
                                    red = red,
                                    onToggle = { onToggleComplete(item.id) },
                                    onClick = { onEditTodo(item) }
                                )
                                if (idx < focusedDayItems.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 52.dp, end = 14.dp),
                                        thickness = 0.5.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // 本月全部日程（按日期分组）
                val monthGroups = DateTimeUtil.groupByDate(monthScheduledItems, now)
                if (monthGroups.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${currentMonth.year}年${currentMonth.monthValue}月暂无定时日程",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        monthGroups.forEach { group ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = group.title,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                        if (!group.subtitle.isNullOrBlank()) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = group.subtitle,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${group.items.size} 项",
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        group.items.forEachIndexed { idx, item ->
                                            CalendarAgendaTodoRow(
                                                item = item,
                                                nowMillis = now,
                                                blue = blue,
                                                green = green,
                                                red = red,
                                                onToggle = { onToggleComplete(item.id) },
                                                onClick = { onEditTodo(item) }
                                            )
                                            if (idx < group.items.lastIndex) {
                                                HorizontalDivider(
                                                    modifier = Modifier.padding(start = 52.dp, end = 14.dp),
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
            }
        }
    }
}

@Composable
private fun CalendarAgendaTodoRow(
    item: TodoItem,
    nowMillis: Long,
    blue: Color,
    green: Color,
    red: Color,
    onToggle: () -> Unit,
    onClick: () -> Unit
) {
    val overdue = DateTimeUtil.isOverdue(item.dueAtMillis, item.isCompleted, nowMillis)
    val timeText = item.dueAtMillis?.let { DateTimeUtil.formatTimeOnly(it) } ?: "全天"
    val period = DateTimeUtil.getDayPeriod(item.dueAtMillis)
    val repeat = item.repeatEnum()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 完成勾选圆圈
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .clickable(onClick = onToggle),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(19.dp)
                    .clip(CircleShape)
                    .border(
                        width = 1.6.dp,
                        color = when {
                            item.isCompleted -> green
                            overdue -> red
                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                        },
                        shape = CircleShape
                    )
                    .background(if (item.isCompleted) green else Color.Transparent),
                contentAlignment = Alignment.Center
            ) {
                if (item.isCompleted) {
                    Icon(Icons.Rounded.Check, contentDescription = "已完成", tint = Color.White, modifier = Modifier.size(12.dp))
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                fontSize = 14.5.sp,
                fontWeight = if (item.isCompleted) FontWeight.Normal else FontWeight.Medium,
                color = if (item.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                textDecoration = if (item.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.note.isNotBlank() || repeat != RepeatRule.NONE) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (repeat != RepeatRule.NONE) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Repeat, null, tint = blue, modifier = Modifier.size(11.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(repeat.label, fontSize = 11.sp, color = blue, fontWeight = FontWeight.Medium)
                        }
                    }
                    if (item.note.isNotBlank()) {
                        Text(
                            text = item.note,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Surface(
            shape = RoundedCornerShape(9.dp),
            color = when {
                item.isCompleted -> green.copy(alpha = 0.12f)
                overdue -> red.copy(alpha = 0.12f)
                else -> blue.copy(alpha = 0.10f)
            },
            border = if (overdue && !item.isCompleted) BorderStroke(0.5.dp, red.copy(alpha = 0.35f)) else null
        ) {
            Text(
                text = "${period.shortLabel} $timeText",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = when {
                    item.isCompleted -> green
                    overdue -> red
                    else -> blue
                },
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}
