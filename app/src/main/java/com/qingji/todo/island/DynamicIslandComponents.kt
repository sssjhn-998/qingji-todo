package com.qingji.todo.island

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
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
 * 120Hz 原生挖孔比例苹果/OriginOS 灵动岛组件：
 * - 紧凑态严格贴合前置摄像头挖孔（高 32dp，左图标 + 中间挖孔隐藏区 + 右状态胶囊）
 * - 展开/收起采用固定窗口内纯 Compose 弹簧插值（无逐帧 WindowManager 重分配卡顿）
 * - 支持左右跟手滑动切换多条待办（单条时大幅度左/右滑或上滑关闭）
 */
@Composable
fun DynamicIslandCapsule(
    tasks: List<IslandTaskCard>,
    currentIndex: Int,
    expanded: Boolean,
    cutoutHoleWidthDp: Dp = 28.dp,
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

    // 120Hz 弹性宽高与圆角插值（对齐 vivo X300 原生原子岛精巧比例）
    val targetWidth = if (expanded) 348.dp else 188.dp
    val targetHeight = if (expanded) 168.dp else 32.dp
    val targetRadius = if (expanded) 28.dp else 18.dp

    val animatedWidth by animateDpAsState(
        targetValue = targetWidth,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
        label = "island_w"
    )
    val animatedHeight by animateDpAsState(
        targetValue = targetHeight,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
        label = "island_h"
    )
    val animatedRadius by animateDpAsState(
        targetValue = targetRadius,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
        label = "island_r"
    )

    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var slideDirection by remember { mutableIntStateOf(1) }

    val smoothOffsetX by animateFloatAsState(
        targetValue = dragX,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
        label = "island_drag_x"
    )
    val smoothOffsetY by animateFloatAsState(
        targetValue = dragY,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
        label = "island_drag_y"
    )

    Surface(
        modifier = modifier
            .width(animatedWidth)
            .height(animatedHeight)
            .graphicsLayer {
                translationX = smoothOffsetX
                translationY = smoothOffsetY
            }
            .pointerInput(expanded, safeIndex, tasks.size) {
                detectDragGestures(
                    onDragStart = {
                        dragX = 0f
                        dragY = 0f
                    },
                    onDragCancel = {
                        dragX = 0f
                        dragY = 0f
                    },
                    onDragEnd = {
                        val absX = abs(dragX)
                        val absY = abs(dragY)
                        when {
                            // 上滑收起或关闭
                            dragY < -28f && absY >= absX -> {
                                if (expanded) onToggleExpand() else onDismiss()
                            }
                            // 紧凑态下拉快速展开
                            dragY > 26f && !expanded && absY >= absX -> {
                                onToggleExpand()
                            }
                            // 左右滑动：多条待办循环切换，单条时大幅度滑出关闭
                            absX > 36f -> {
                                if (tasks.size > 1) {
                                    if (dragX < 0f) {
                                        slideDirection = 1
                                        onSelectIndex((safeIndex + 1) % tasks.size)
                                    } else {
                                        slideDirection = -1
                                        onSelectIndex((safeIndex - 1 + tasks.size) % tasks.size)
                                    }
                                } else if (absX > 72f) {
                                    onDismiss()
                                }
                            }
                        }
                        dragX = 0f
                        dragY = 0f
                    },
                    onDrag = { _, dragAmount ->
                        // 阻尼跟手回弹感
                        dragX = (dragX + dragAmount.x * 0.55f).coerceIn(-96f, 96f)
                        dragY = (dragY + dragAmount.y * 0.45f).coerceIn(-56f, 40f)
                    }
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggleExpand
            ),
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
                // 紧凑态：与 vivo X300 顶部挖孔融为一体的 32dp 原生比例胶囊
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // 挖孔左侧：微光提醒图标 + 多条数角标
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
                                color = Color(0xFF8E8E93),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }

                    // 中间挖孔吸收区（纯黑覆盖前置镜头，避免文字压到镜头）
                    Spacer(modifier = Modifier.width(cutoutHoleWidthDp + 6.dp))

                    // 挖孔右侧：精炼倒计时/到期状态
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
                // 展开态：支持左右滑动切换任务的丝滑卡片
                AnimatedContent(
                    targetState = safeIndex,
                    transitionSpec = {
                        (slideInHorizontally { width -> slideDirection * width / 3 } + fadeIn())
                            .togetherWith(slideOutHorizontally { width -> -slideDirection * width / 3 } + fadeOut())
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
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

                        Column(modifier = Modifier.padding(vertical = 6.dp)) {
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

                        // 底部页码指示点（多条待办时提示可左右滑动切换）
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
                                            .padding(horizontal = 2.5.dp)
                                            .size(if (dotIdx == idx) 5.dp else 4.dp)
                                            .clip(CircleShape)
                                            .background(if (dotIdx == idx) Color.White else Color(0xFF48484A))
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
