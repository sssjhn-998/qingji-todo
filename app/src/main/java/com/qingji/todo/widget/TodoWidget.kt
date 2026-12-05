package com.qingji.todo.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.itemsIndexed
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider as GlanceColorProvider
import com.qingji.todo.R
import com.qingji.todo.data.AppPreferences
import com.qingji.todo.data.TodoCategory
import com.qingji.todo.data.TodoDatabase
import com.qingji.todo.data.TodoItem
import com.qingji.todo.ui.MainActivity
import com.qingji.todo.ui.QuickAddActivity
import com.qingji.todo.util.DateTimeUtil
import com.qingji.todo.util.DayPeriod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

open class TodoWidget(
    private val forceExpanded: Boolean? = null
) : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val dao = TodoDatabase.getInstance(context).todoDao()
        val initialItems = withContext(Dispatchers.IO) { dao.getAllSync() }
        val opacityPercent = AppPreferences.getWidgetOpacityPercent(context)
        val categoryFilter = AppPreferences.getWidgetCategoryFilter(context)

        provideContent {
            val allItems by dao.observeAll().collectAsState(initial = initialItems)
            TodoWidgetContent(
                context = context,
                items = allItems,
                opacityPercent = opacityPercent,
                categoryFilter = categoryFilter,
                forceExpanded = forceExpanded
            )
        }
    }
}

/** 专属 4×4 分组切换大卡片小组件 */
class TodoWidgetLarge : TodoWidget(forceExpanded = true)

private val AppleWidgetTitle = ColorProvider(day = Color(0xFF1C1C1E), night = Color(0xFFFFFFFF))
private val AppleWidgetSubtle = ColorProvider(day = Color(0xFF8E8E93), night = Color(0xFF8E8E93))
private val AppleWidgetDone = ColorProvider(day = Color(0xFFAEAEB2), night = Color(0xFF636366))
private val AppleWidgetBlue = ColorProvider(day = Color(0xFF007AFF), night = Color(0xFF0A84FF))
private val AppleWidgetBlueSoft = ColorProvider(day = Color(0xFFE8F2FF), night = Color(0xFF142942))
private val AppleWidgetPillInactive = ColorProvider(day = Color(0xFFF2F2F7), night = Color(0xFF2C2C2E))
private val AppleWidgetRed = ColorProvider(day = Color(0xFFFF3B30), night = Color(0xFFFF453A))
private val AppleWidgetRedSoft = ColorProvider(day = Color(0xFFFFECEB), night = Color(0xFF3A1C1A))
private val AppleWidgetGreen = ColorProvider(day = Color(0xFF34C759), night = Color(0xFF30D158))
private val AppleWidgetGreenSoft = ColorProvider(day = Color(0xFFE8F8ED), night = Color(0xFF173320))
private val AppleWidgetMorning = ColorProvider(day = Color(0xFFE09100), night = Color(0xFFFFC107))
private val AppleWidgetAfternoon = ColorProvider(day = Color(0xFFFF9500), night = Color(0xFFFF9F0A))
private val AppleWidgetEvening = ColorProvider(day = Color(0xFF5856D6), night = Color(0xFF8E8DFF))
private val AppleWidgetHairline = ColorProvider(day = Color(0xFFE5E5EA), night = Color(0xFF38383A))

private fun DayPeriod.widgetAccent(): GlanceColorProvider = when (this) {
    DayPeriod.MORNING -> AppleWidgetMorning
    DayPeriod.AFTERNOON -> AppleWidgetAfternoon
    DayPeriod.EVENING -> AppleWidgetEvening
    DayPeriod.UNSCHEDULED -> AppleWidgetSubtle
}

@Composable
private fun TodoWidgetContent(
    context: Context,
    items: List<TodoItem>,
    opacityPercent: Int,
    categoryFilter: String,
    forceExpanded: Boolean? = null
) {
    val size = LocalSize.current
    val isExpanded = forceExpanded ?: (size.height >= 210.dp)
    val isCompactWidth = size.width < 220.dp

    val alpha = (opacityPercent / 100f).coerceIn(0.65f, 1.0f)
    val dynamicBg = ColorProvider(
        day = Color.White.copy(alpha = alpha),
        night = Color(0xFF1C1C1E).copy(alpha = alpha)
    )

    val filteredItems = if (isExpanded && categoryFilter != "ALL") {
        items.filter { it.category == categoryFilter }
    } else {
        items
    }

    val pendingItems = filteredItems.filter { !it.isCompleted }
    val completedItems = filteredItems.filter { it.isCompleted }
    val recentCompleted = if (isExpanded) completedItems.take(2) else emptyList()
    val displayItems = pendingItems + recentCompleted
    val periodGroups = DateTimeUtil.groupByDayPeriod(displayItems)

    val openAppIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val quickAddIntent = Intent(context, QuickAddActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(dynamicBg)
            .cornerRadius(24.dp)
            .padding(horizontal = 16.dp, vertical = if (isExpanded) 13.dp else 11.dp)
    ) {
        // 顶部栏
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity(openAppIntent))
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (isExpanded) "提醒事项" else "今天",
                        style = TextStyle(
                            color = AppleWidgetBlue,
                            fontSize = if (isExpanded) 17.sp else 16.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    Spacer(modifier = GlanceModifier.width(7.dp))
                    Text(
                        text = "${pendingItems.size}",
                        style = TextStyle(
                            color = AppleWidgetTitle,
                            fontSize = if (isExpanded) 17.sp else 16.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }
                if (isExpanded) {
                    Text(
                        text = DateTimeUtil.formatCompactHeaderDate(),
                        style = TextStyle(color = AppleWidgetSubtle, fontSize = 11.sp),
                        maxLines = 1
                    )
                }
            }

            Box(
                modifier = GlanceModifier
                    .size(28.dp)
                    .background(AppleWidgetBlue)
                    .cornerRadius(14.dp)
                    .clickable(actionStartActivity(quickAddIntent)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_add),
                    contentDescription = "快速新建",
                    contentScale = ContentScale.Fit,
                    modifier = GlanceModifier.size(16.dp)
                )
            }
        }

        // 4×4 专属极简分组切换条（全部 / 工作 / 生活 / 购物）
        if (isExpanded && !isCompactWidth) {
            Spacer(modifier = GlanceModifier.height(8.dp))
            val tabs = listOf(
                "ALL" to "全部",
                TodoCategory.WORK.name to "工作",
                TodoCategory.LIFE.name to "生活",
                TodoCategory.SHOPPING.name to "购物"
            )
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { idx, (key, label) ->
                    val active = categoryFilter == key
                    Box(
                        modifier = GlanceModifier
                            .background(if (active) AppleWidgetBlueSoft else AppleWidgetPillInactive)
                            .cornerRadius(10.dp)
                            .clickable(
                                actionRunCallback<SwitchWidgetCategoryAction>(
                                    actionParametersOf(TodoWidgetActionKeys.CategoryFilter to key)
                                )
                            )
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = TextStyle(
                                color = if (active) AppleWidgetBlue else AppleWidgetSubtle,
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            ),
                            maxLines = 1
                        )
                    }
                    if (idx < tabs.lastIndex) {
                        Spacer(modifier = GlanceModifier.width(6.dp))
                    }
                }
            }
        }

        Spacer(modifier = GlanceModifier.height(8.dp))

        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(1.dp)
                .background(AppleWidgetHairline)
        ) {}

        if (periodGroups.isEmpty()) {
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .clickable(actionStartActivity(quickAddIntent)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "无提醒事项",
                        style = TextStyle(
                            color = AppleWidgetSubtle,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    Text(
                        text = "点击右上角 + 添加",
                        style = TextStyle(color = AppleWidgetSubtle, fontSize = 11.sp)
                    )
                }
            }
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                periodGroups.forEachIndexed { groupIdx, group ->
                    val periodAccent = group.period.widgetAccent()
                    val doneInGroup = group.items.count { it.isCompleted }
                    item(itemId = -2000L - group.period.sortOrder) {
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .padding(top = if (groupIdx == 0) 6.dp else 9.dp, bottom = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = GlanceModifier
                                    .size(6.dp)
                                    .background(periodAccent)
                                    .cornerRadius(3.dp)
                            ) {}
                            Spacer(modifier = GlanceModifier.width(5.dp))
                            Text(
                                text = group.period.sectionLabel,
                                style = TextStyle(
                                    color = periodAccent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                            Spacer(modifier = GlanceModifier.defaultWeight())
                            Text(
                                text = if (doneInGroup > 0) "已完成 $doneInGroup/${group.items.size}" else "${group.items.size} 项",
                                style = TextStyle(
                                    color = AppleWidgetSubtle,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                        }
                    }

                    itemsIndexed(
                        items = group.items,
                        itemId = { _, item -> item.id }
                    ) { index, item ->
                        AppleWidgetTodoRow(
                            context = context,
                            item = item,
                            periodAccent = periodAccent,
                            isExpanded = isExpanded,
                            isCompactWidth = isCompactWidth,
                            showDivider = index < group.items.lastIndex
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppleWidgetTodoRow(
    context: Context,
    item: TodoItem,
    periodAccent: GlanceColorProvider,
    isExpanded: Boolean,
    isCompactWidth: Boolean,
    showDivider: Boolean
) {
    val now = System.currentTimeMillis()
    val overdue = DateTimeUtil.isOverdue(item.dueAtMillis, item.isCompleted, now)
    val period = DateTimeUtil.getDayPeriod(item.dueAtMillis)
    val timeOnly = item.dueAtMillis?.let { DateTimeUtil.formatTimeOnly(it) }
    val shortDateTag = item.dueAtMillis?.let { DateTimeUtil.formatShortDateTag(it, now) }
    val periodLine = when {
        timeOnly == null -> "未定时"
        shortDateTag != null -> "$shortDateTag·${period.shortLabel}"
        else -> period.shortLabel
    }
    val subs = item.subtasks()
    val subSummary = if (subs.isNotEmpty()) {
        val doneCount = subs.count { it.isDone }
        "子步骤 $doneCount/${subs.size}"
    } else null

    // 防误触拆分：点击中间内容直达编辑页，点击右侧完成状态胶囊原地勾选
    val editIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(MainActivity.EXTRA_EDIT_TODO_ID, item.id)
    }

    val barColor = when {
        item.isCompleted -> AppleWidgetGreen
        overdue -> AppleWidgetRed
        else -> periodAccent
    }
    val statusBg = when {
        item.isCompleted -> AppleWidgetGreenSoft
        overdue -> AppleWidgetRedSoft
        else -> AppleWidgetPillInactive
    }
    val statusTextColor = when {
        item.isCompleted -> AppleWidgetGreen
        overdue -> AppleWidgetRed
        else -> AppleWidgetSubtle
    }
    val statusLabel = when {
        item.isCompleted -> "已完成"
        overdue -> "已逾期"
        else -> "未完成"
    }

    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .padding(vertical = if (isExpanded) 5.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1. 左侧：时间 + 上午/下午/晚上
            Column(
                modifier = GlanceModifier
                    .width(if (isCompactWidth) 44.dp else 52.dp)
                    .clickable(actionStartActivity(editIntent)),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = timeOnly ?: "全天",
                    style = TextStyle(
                        color = when {
                            item.isCompleted -> AppleWidgetDone
                            overdue -> AppleWidgetRed
                            else -> AppleWidgetTitle
                        },
                        fontSize = if (timeOnly != null) 12.5.sp else 11.5.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Text(
                    text = periodLine,
                    style = TextStyle(
                        color = when {
                            item.isCompleted -> AppleWidgetDone
                            overdue -> AppleWidgetRed
                            else -> periodAccent
                        },
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.width(6.dp))

            // 时段竖向指示条
            Box(
                modifier = GlanceModifier
                    .width(2.dp)
                    .height(24.dp)
                    .background(barColor)
                    .cornerRadius(1.dp)
            ) {}

            Spacer(modifier = GlanceModifier.width(7.dp))

            // 2. 中间：标题与备注（点击直达编辑）
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity(editIntent))
            ) {
                Text(
                    text = item.title,
                    style = TextStyle(
                        color = if (item.isCompleted) AppleWidgetDone else AppleWidgetTitle,
                        fontSize = if (isExpanded) 13.5.sp else 12.5.sp,
                        fontWeight = if (item.isCompleted) FontWeight.Normal else FontWeight.Medium,
                        textDecoration = if (item.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                    ),
                    maxLines = 1
                )

                if (isExpanded && !item.isCompleted) {
                    val subLine = subSummary ?: item.note.takeIf { it.isNotBlank() }
                    if (subLine != null) {
                        Text(
                            text = subLine,
                            style = TextStyle(color = AppleWidgetSubtle, fontSize = 10.5.sp),
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = GlanceModifier.width(6.dp))

            // 3. 右侧：独立完成状态区（点击原地切换完成状态）
            Row(
                modifier = GlanceModifier
                    .background(statusBg)
                    .cornerRadius(10.dp)
                    .clickable(
                        actionRunCallback<ToggleTodoAction>(
                            actionParametersOf(TodoWidgetActionKeys.TodoId to item.id)
                        )
                    )
                    .padding(horizontal = if (isCompactWidth) 6.dp else 7.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(
                        when {
                            item.isCompleted -> R.drawable.ic_widget_check_on
                            overdue -> R.drawable.ic_widget_check_overdue
                            else -> R.drawable.ic_widget_check_off
                        }
                    ),
                    contentDescription = statusLabel,
                    modifier = GlanceModifier.size(14.dp)
                )
                if (!isCompactWidth) {
                    Spacer(modifier = GlanceModifier.width(4.dp))
                    Text(
                        text = statusLabel,
                        style = TextStyle(
                            color = statusTextColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }
            }
        }

        if (showDivider) {
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .padding(start = if (isCompactWidth) 58.dp else 66.dp)
                    .height(1.dp)
                    .background(AppleWidgetHairline)
            ) {}
        }
    }
}
