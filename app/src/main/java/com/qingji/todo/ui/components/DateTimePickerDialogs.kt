package com.qingji.todo.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qingji.todo.ui.theme.AppleBlue
import com.qingji.todo.ui.theme.AppleBlueDark
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/**
 * 苹果 iOS 提醒事项风格「一体化日期日历 + 滚轮时间选择器」：
 * - 单页底部弹窗一步选完日期与精确时间，彻底告别丑陋的两步跳转与难拨动的圆形表盘
 * - 顶部快捷日期胶囊（今天 / 明天 / 后天 / 本周末 / 下周一）+ 紧凑月历网格
 * - 底部快捷时刻胶囊 + 丝滑吸附式 24 小时/分钟双滚轮
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomDateTimePickerFlow(
    initialMillis: Long?,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = null
    ) {
        AppleDateTimePickerContent(
            initialMillis = initialMillis,
            onDismiss = onDismiss,
            onConfirm = onConfirm
        )
    }
}

@Composable
fun AppleDateTimePickerContent(
    initialMillis: Long?,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit
) {
    val dark = isSystemInDarkTheme()
    val accentBlue = if (dark) AppleBlueDark else AppleBlue
    val cardBg = if (dark) Color(0xFF242426) else Color(0xFFF2F2F7)
    val chipBg = if (dark) Color(0xFF2C2C2E) else Color(0xFFFFFFFF)

    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    val initialZdt = remember(initialMillis) {
        val base = initialMillis ?: (System.currentTimeMillis() + 60 * 60_000L)
        Instant.ofEpochMilli(base).atZone(zone)
    }

    var selectedDate by remember { mutableStateOf(initialZdt.toLocalDate()) }
    var visibleMonth by remember { mutableStateOf(YearMonth.from(initialZdt.toLocalDate())) }
    var selectedHour by remember { mutableIntStateOf(initialZdt.hour) }
    var selectedMinute by remember { mutableIntStateOf(initialZdt.minute) }
    // 外部快捷时间按钮点击时递增版本号，驱动滚轮平滑滚动到位
    var wheelSyncToken by remember { mutableIntStateOf(0) }

    val summaryText = remember(selectedDate, selectedHour, selectedMinute, today) {
        val dayPrefix = when (selectedDate) {
            today -> "今天"
            today.plusDays(1) -> "明天"
            today.plusDays(2) -> "后天"
            else -> {
                val weekName = when (selectedDate.dayOfWeek) {
                    DayOfWeek.MONDAY -> "周一"
                    DayOfWeek.TUESDAY -> "周二"
                    DayOfWeek.WEDNESDAY -> "周三"
                    DayOfWeek.THURSDAY -> "周四"
                    DayOfWeek.FRIDAY -> "周五"
                    DayOfWeek.SATURDAY -> "周六"
                    DayOfWeek.SUNDAY -> "周日"
                }
                "${selectedDate.monthValue}月${selectedDate.dayOfMonth}日 $weekName"
            }
        }
        String.format("%s %02d:%02d", dayPrefix, selectedHour, selectedMinute)
    }

    val quickDays = remember(today) {
        val saturday = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
        val nextMonday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
        listOf(
            "今天" to today,
            "明天" to today.plusDays(1),
            "后天" to today.plusDays(2),
            "本周末" to saturday,
            "下周一" to nextMonday
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        // 1. 顶部操作栏：取消 | 实时选中预览 | 完成
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "取消",
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = accentBlue.copy(alpha = 0.12f)
            ) {
                Text(
                    text = summaryText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentBlue,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            Surface(
                onClick = {
                    val millis = ZonedDateTime.of(
                        selectedDate.year,
                        selectedDate.monthValue,
                        selectedDate.dayOfMonth,
                        selectedHour,
                        selectedMinute,
                        0,
                        0,
                        zone
                    ).toInstant().toEpochMilli()
                    onConfirm(millis)
                },
                shape = RoundedCornerShape(16.dp),
                color = accentBlue
            ) {
                Text(
                    text = "完成",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 2. 快捷日期胶囊行
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickDays.forEach { (label, date) ->
                val isSelected = selectedDate == date
                Surface(
                    onClick = {
                        selectedDate = date
                        visibleMonth = YearMonth.from(date)
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) accentBlue else cardBg
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 3. 苹果风紧凑内联月历卡片
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cardBg,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${visibleMonth.year}年 ${visibleMonth.monthValue}月",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { visibleMonth = visibleMonth.minusMonths(1) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronLeft,
                                contentDescription = "上个月",
                                tint = accentBlue
                            )
                        }
                        IconButton(
                            onClick = { visibleMonth = visibleMonth.plusMonths(1) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "下个月",
                                tint = accentBlue
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // 星期表头（周一至周日）
                Row(modifier = Modifier.fillMaxWidth()) {
                    listOf("一", "二", "三", "四", "五", "六", "日").forEach { wd ->
                        Text(
                            text = wd,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                val firstDayOfMonth = visibleMonth.atDay(1)
                val leadingBlanks = (firstDayOfMonth.dayOfWeek.value - 1) // Monday=0 .. Sunday=6
                val daysInMonth = visibleMonth.lengthOfMonth()
                val totalCells = leadingBlanks + daysInMonth
                val rows = (totalCells + 6) / 7

                for (row in 0 until rows) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(33.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (col in 0 until 7) {
                            val cellIndex = row * 7 + col
                            val dayNum = cellIndex - leadingBlanks + 1
                            if (dayNum in 1..daysInMonth) {
                                val cellDate = visibleMonth.atDay(dayNum)
                                val isSelected = cellDate == selectedDate
                                val isToday = cellDate == today
                                val isPast = cellDate.isBefore(today)

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(32.dp)
                                        .clip(CircleShape)
                                        .clickable { selectedDate = cellDate },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(if (isSelected) accentBlue else Color.Transparent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = dayNum.toString(),
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                                            color = when {
                                                isSelected -> Color.White
                                                isToday -> accentBlue
                                                isPast -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                                                else -> MaterialTheme.colorScheme.onSurface
                                            }
                                        )
                                    }
                                }
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 4. 苹果风快捷时刻 + 丝滑双滚轮时间选择卡片
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cardBg,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                // 常用快捷时刻一键点选
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val presets: List<Pair<String, () -> Unit>> = listOf(
                        "30分钟后" to {
                            val t = LocalDateTime.now(zone).plusMinutes(30)
                            selectedDate = t.toLocalDate()
                            visibleMonth = YearMonth.from(selectedDate)
                            selectedHour = t.hour
                            selectedMinute = t.minute
                            wheelSyncToken += 1
                        },
                        "1小时后" to {
                            val t = LocalDateTime.now(zone).plusHours(1)
                            selectedDate = t.toLocalDate()
                            visibleMonth = YearMonth.from(selectedDate)
                            selectedHour = t.hour
                            selectedMinute = t.minute
                            wheelSyncToken += 1
                        },
                        "09:00" to {
                            selectedHour = 9; selectedMinute = 0; wheelSyncToken += 1
                        },
                        "12:00" to {
                            selectedHour = 12; selectedMinute = 0; wheelSyncToken += 1
                        },
                        "15:00" to {
                            selectedHour = 15; selectedMinute = 0; wheelSyncToken += 1
                        },
                        "18:00" to {
                            selectedHour = 18; selectedMinute = 0; wheelSyncToken += 1
                        },
                        "20:00" to {
                            selectedHour = 20; selectedMinute = 0; wheelSyncToken += 1
                        },
                        "22:00" to {
                            selectedHour = 22; selectedMinute = 0; wheelSyncToken += 1
                        }
                    )

                    presets.forEach { (label, action) ->
                        val active = label == String.format("%02d:%02d", selectedHour, selectedMinute)
                        Surface(
                            onClick = action,
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) accentBlue.copy(alpha = 0.16f) else chipBg,
                            border = if (active) BorderStroke(0.8.dp, accentBlue) else null
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) accentBlue else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 居中的 iOS 滚轮选区
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(126.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // 中央高亮选中条
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .height(40.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = accentBlue.copy(alpha = if (dark) 0.18f else 0.10f),
                        border = BorderStroke(0.6.dp, accentBlue.copy(alpha = 0.28f))
                    ) {}

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        TimeWheelColumn(
                            count = 24,
                            selectedValue = selectedHour,
                            syncToken = wheelSyncToken,
                            suffix = "时",
                            accentColor = accentBlue,
                            onValueChanged = { selectedHour = it },
                            modifier = Modifier.width(98.dp)
                        )

                        Text(
                            text = ":",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        )

                        TimeWheelColumn(
                            count = 60,
                            selectedValue = selectedMinute,
                            syncToken = wheelSyncToken,
                            suffix = "分",
                            accentColor = accentBlue,
                            onValueChanged = { selectedMinute = it },
                            modifier = Modifier.width(98.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimeWheelColumn(
    count: Int,
    selectedValue: Int,
    syncToken: Int,
    suffix: String,
    accentColor: Color,
    onValueChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val itemHeight = 42.dp
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedValue.coerceIn(0, count - 1))
    val snapFling = rememberSnapFlingBehavior(lazyListState = listState)
    val coroutineScope = rememberCoroutineScope()

    val centerIndex by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            val closest = layoutInfo.visibleItemsInfo.minByOrNull { item ->
                kotlin.math.abs((item.offset + item.size / 2) - viewportCenter)
            }
            (closest?.index ?: listState.firstVisibleItemIndex).coerceIn(0, count - 1)
        }
    }

    LaunchedEffect(centerIndex) {
        if (centerIndex != selectedValue) {
            onValueChanged(centerIndex)
        }
    }

    LaunchedEffect(syncToken) {
        val target = selectedValue.coerceIn(0, count - 1)
        if (listState.firstVisibleItemIndex != target) {
            listState.animateScrollToItem(target)
        }
    }

    LazyColumn(
        state = listState,
        flingBehavior = snapFling,
        contentPadding = PaddingValues(vertical = itemHeight),
        modifier = modifier.height(itemHeight * 3),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        items(count) { index ->
            val isCenter = index == centerIndex
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .clickable {
                        coroutineScope.launch { listState.animateScrollToItem(index) }
                        onValueChanged(index)
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = String.format("%02d", index),
                        fontSize = if (isCenter) 22.sp else 16.sp,
                        fontWeight = if (isCenter) FontWeight.Bold else FontWeight.Medium,
                        color = if (isCenter) accentColor else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.36f)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = suffix,
                        fontSize = if (isCenter) 12.sp else 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isCenter) accentColor.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
                    )
                }
            }
        }
    }
}
