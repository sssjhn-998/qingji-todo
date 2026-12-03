package com.qingji.todo.island

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qingji.todo.ui.theme.AppleBlueDark
import com.qingji.todo.ui.theme.AppleGreenDark
import com.qingji.todo.ui.theme.AppleOrangeDark
import com.qingji.todo.ui.theme.AppleRedDark
import kotlin.math.abs
import kotlin.math.hypot

data class IslandTaskCard(
    val id: Long,
    val title: String,
    val note: String,
    val dueLabel: String,
    val isOverdue: Boolean,
    val isPreAlert: Boolean = false,
    val countdownText: String? = null
)

/**
 * 120Hz 原生挖孔贴合版灵动岛组件（v1.4.4 修复与深度优化）：
 * 1. 摄像头避让：
 *    - 紧凑态：中间预留 cutoutHoleWidthDp + 16dp 纯黑避让区，左右元素严格分布于镜头两侧，绝不压镜头
 *    - 展开态：顶部预留 cutoutClearanceTopDp 纯黑镜头区，标题、按钮、关闭键全部位于摄像头下方
 * 2. 统一手势引擎（彻底修复“只能缩小一次不能再点开”）：
 *    - 用单套 awaitEachGesture + rememberUpdatedState 统一识别点击与滑动，绝不因状态变化重启丢事件
 *    - 紧凑态包裹 44dp 隐形纵向触控热区，手指在顶部边缘也能一次点开
 * 3. 位置锁死不漂移（彻底修复“左右滑动位置变化”）：
 *    - 外壳锚定在挖孔中心，左右滑仅产生极轻微 ±6dp 阻尼反馈且在 finally 块中 100% 复位归零
 *    - 仅内部任务内容在圆角裁切框内流畅左右翻页
 */
@Composable
fun DynamicIslandCapsule(
    tasks: List<IslandTaskCard>,
    currentIndex: Int,
    expanded: Boolean,
    cutoutHoleWidthDp: Dp = 28.dp,
    cutoutHoleHeightDp: Dp = 24.dp,
    cutoutClearanceTopDp: Dp = 30.dp,
    onToggleExpand: () -> Unit,
    onSelectIndex: (Int) -> Unit,
    onComplete: (IslandTaskCard) -> Unit,
    onSnooze: (IslandTaskCard) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (tasks.isEmpty()) return
    val safeIndex = currentIndex.coerceIn(0, tasks.lastIndex)
    val task = tasks[safeIndex]

    val accent = when {
        task.isPreAlert && !task.isOverdue -> AppleBlueDark
        task.isOverdue -> AppleRedDark
        else -> AppleOrangeDark
    }
    val compactRightText = when {
        task.isPreAlert && !task.isOverdue && !task.countdownText.isNullOrBlank() ->
            task.countdownText.removePrefix("剩 ")
        task.isOverdue -> "已到期"
        else -> task.dueLabel.takeLast(5)
    }

    // 紧凑态尺寸严格依据实际挖孔宽高自适应，确保左右两侧都有充裕空间绕开镜头
    val compactPillHeight = maxOf(cutoutHoleHeightDp + 6.dp, 32.dp)
    val compactPillWidth = maxOf(cutoutHoleWidthDp + 162.dp, 204.dp)
    val expandedCardHeight = cutoutClearanceTopDp + 160.dp
    val expandedCardWidth = 348.dp

    val animatedWidth by animateDpAsState(
        targetValue = if (expanded) expandedCardWidth else compactPillWidth,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 430f),
        label = "island_w"
    )
    val animatedHeight by animateDpAsState(
        targetValue = if (expanded) expandedCardHeight else compactPillHeight,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 430f),
        label = "island_h"
    )
    val animatedRadius by animateDpAsState(
        targetValue = if (expanded) 30.dp else (compactPillHeight / 2),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 430f),
        label = "island_r"
    )

    // 始终保持最新回调与状态引用，确保 pointerInput(Unit) 永不中途重建导致手势/点击丢失
    val latestExpanded by rememberUpdatedState(expanded)
    val latestIndex by rememberUpdatedState(safeIndex)
    val latestTaskCount by rememberUpdatedState(tasks.size)
    val latestToggleExpand by rememberUpdatedState(onToggleExpand)
    val latestSelectIndex by rememberUpdatedState(onSelectIndex)
    val latestDismiss by rememberUpdatedState(onDismiss)

    var nudgeX by remember { mutableFloatStateOf(0f) }
    var nudgeY by remember { mutableFloatStateOf(0f) }
    var slideDirection by remember { mutableIntStateOf(1) }

    // 双重保险：状态切换时强制归零偏移，彻底杜绝位置漂移
    LaunchedEffect(safeIndex, expanded) {
        nudgeX = 0f
        nudgeY = 0f
    }

    val smoothNudgeX by animateFloatAsState(
        targetValue = nudgeX,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "island_nudge_x"
    )
    val smoothNudgeY by animateFloatAsState(
        targetValue = nudgeY,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "island_nudge_y"
    )

    val density = LocalDensity.current
    val tapSlopPx = with(density) { 12.dp.toPx() }
    val swipeHorizontalPx = with(density) { 28.dp.toPx() }
    val swipeVerticalPx = with(density) { 24.dp.toPx() }
    val dismissHorizontalPx = with(density) { 78.dp.toPx() }
    val maxNudgeXPx = with(density) { 7.dp.toPx() }
    val maxNudgeYPx = with(density) { 10.dp.toPx() }

    // 紧凑态增加隐形底部触控缓冲（总触控高度 >= 46dp），不改变视觉厚度但极大提升手指点击展开成功率
    val touchContainerHeight = if (expanded) animatedHeight else maxOf(animatedHeight + 12.dp, 46.dp)

    Box(
        modifier = modifier
            .width(animatedWidth)
            .height(touchContainerHeight)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var totalDx = 0f
                    var totalDy = 0f
                    var cancelledByChild = false

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break

                            if (!change.pressed) {
                                // 手指抬起：判定为点击还是方向滑动
                                if (change.isConsumed) {
                                    cancelledByChild = true
                                }
                                break
                            }

                            if (change.isConsumed) {
                                cancelledByChild = true
                                continue
                            }

                            val delta = change.positionChange()
                            if (delta.x != 0f || delta.y != 0f) {
                                totalDx += delta.x
                                totalDy += delta.y
                                // 一旦明确进入拖动，消费位移并给予极克制的原地阻尼微动（不离开挖孔）
                                if (hypot(totalDx, totalDy) > tapSlopPx) {
                                    change.consume()
                                    nudgeX = (totalDx * 0.12f).coerceIn(-maxNudgeXPx, maxNudgeXPx)
                                    nudgeY = (totalDy * 0.16f).coerceIn(-maxNudgeYPx, maxNudgeYPx)
                                }
                            }
                        }

                        if (!cancelledByChild) {
                            val dist = hypot(totalDx, totalDy)
                            val absX = abs(totalDx)
                            val absY = abs(totalDy)
                            when {
                                // 1. 干净点击 -> 必然切换展开/收起（彻底解决点不开问题）
                                dist <= tapSlopPx -> {
                                    latestToggleExpand()
                                }
                                // 2. 上滑 -> 展开态收起 / 紧凑态关闭
                                totalDy < -swipeVerticalPx && absY >= absX -> {
                                    if (latestExpanded) latestToggleExpand() else latestDismiss()
                                }
                                // 3. 下拉 -> 紧凑态快速展开
                                totalDy > swipeVerticalPx && !latestExpanded && absY >= absX -> {
                                    latestToggleExpand()
                                }
                                // 4. 左右滑 -> 多条待办翻页，单条大幅度滑出关闭
                                absX > swipeHorizontalPx && absX > absY -> {
                                    if (latestTaskCount > 1) {
                                        if (totalDx < 0f) {
                                            slideDirection = 1
                                            latestSelectIndex((latestIndex + 1) % latestTaskCount)
                                        } else {
                                            slideDirection = -1
                                            latestSelectIndex((latestIndex - 1 + latestTaskCount) % latestTaskCount)
                                        }
                                    } else if (absX > dismissHorizontalPx) {
                                        latestDismiss()
                                    }
                                }
                            }
                        }
                    } finally {
                        // 无论正常结束还是被系统打断，强制复位到 0，外壳位置绝对不偏移
                        nudgeX = 0f
                        nudgeY = 0f
                    }
                }
            },
        contentAlignment = Alignment.TopCenter
    ) {
        Surface(
            modifier = Modifier
                .width(animatedWidth)
                .height(animatedHeight)
                .graphicsLayer {
                    translationX = smoothNudgeX
                    translationY = smoothNudgeY
                },
            shape = RoundedCornerShape(animatedRadius),
            color = Color(0xFF000000),
            border = BorderStroke(0.5.dp, Color(0xFF28282B)),
            shadowElevation = if (expanded) 16.dp else 4.dp
        ) {
            AnimatedContent(
                targetState = expanded,
                transitionSpec = {
                    fadeIn(spring(stiffness = 500f)) togetherWith fadeOut(spring(stiffness = 600f))
                },
                label = "island_mode"
            ) { isExpanded ->
                if (!isExpanded) {
                    // 紧凑态：两侧元素严格避让中间前置摄像头（cutoutHoleWidthDp + 16dp 纯黑隔离区）
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(19.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.24f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (task.isPreAlert && !task.isOverdue) Icons.Rounded.Timer else Icons.Rounded.Alarm,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                            if (tasks.size > 1) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "${safeIndex + 1}/${tasks.size}",
                                    color = Color(0xFF98989F),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }

                        // 中央前置镜头绝对避让区（纯黑融合镜头，绝不压图标或文字）
                        Spacer(modifier = Modifier.width(cutoutHoleWidthDp + 16.dp))

                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Text(
                                text = compactRightText,
                                color = accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Clip
                            )
                        }
                    }
                } else {
                    // 展开态：顶部完整避让前置摄像头，正文与按钮全部位于镜头下方
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = cutoutClearanceTopDp, start = 16.dp, end = 16.dp, bottom = 10.dp)
                    ) {
                        AnimatedContent(
                            targetState = safeIndex,
                            modifier = Modifier.weight(1f),
                            transitionSpec = {
                                (slideInHorizontally { width -> slideDirection * (width / 2) } + fadeIn())
                                    .togetherWith(slideOutHorizontally { width -> -slideDirection * (width / 2) } + fadeOut())
                            },
                            label = "island_task_pager"
                        ) { idx ->
                            val current = tasks[idx.coerceIn(0, tasks.lastIndex)]
                            val itemAccent = when {
                                current.isPreAlert && !current.isOverdue -> AppleBlueDark
                                current.isOverdue -> AppleRedDark
                                else -> AppleOrangeDark
                            }
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .background(itemAccent.copy(alpha = 0.22f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (current.isPreAlert && !current.isOverdue) Icons.Rounded.Timer else Icons.Rounded.Alarm,
                                                contentDescription = null,
                                                tint = itemAccent,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = if (current.isPreAlert && !current.isOverdue) "轻记待办 · 临期倒计时" else "轻记待办 · 到期提醒",
                                                color = Color(0xFF98989F),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                text = if (current.isPreAlert && !current.isOverdue && !current.countdownText.isNullOrBlank()) {
                                                    "${current.countdownText} · ${current.dueLabel}"
                                                } else if (current.isOverdue) {
                                                    "已到期 · ${current.dueLabel}"
                                                } else {
                                                    current.dueLabel
                                                },
                                                color = itemAccent,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF2C2C2E))
                                            .clickable(onClick = onDismiss),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "关闭灵动岛",
                                            tint = Color(0xFFAEAEB2),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }

                                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                    Text(
                                        text = current.title,
                                        color = Color.White,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (current.note.isNotBlank()) {
                                        Text(
                                            text = current.note,
                                            color = Color(0xFF98989F),
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        onClick = { onComplete(current) },
                                        shape = RoundedCornerShape(17.dp),
                                        color = AppleGreenDark,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(Icons.Rounded.Check, null, tint = Color.Black, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("已完成", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }

                                    Surface(
                                        onClick = { onSnooze(current) },
                                        shape = RoundedCornerShape(17.dp),
                                        color = Color(0xFF2C2C2E),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(Icons.Rounded.Snooze, null, tint = AppleBlueDark, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("15分钟后", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                        }
                                    }
                                }
                            }
                        }

                        // 底部页码指示点（清晰展示当前第几条，提示可左右滑切任务）
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (tasks.size > 1) {
                                tasks.indices.forEach { dotIdx ->
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 3.dp)
                                            .size(if (dotIdx == safeIndex) 5.dp else 4.dp)
                                            .clip(CircleShape)
                                            .background(if (dotIdx == safeIndex) Color.White else Color(0xFF48484A))
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .width(32.dp)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(Color(0xFF3A3A3C))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
