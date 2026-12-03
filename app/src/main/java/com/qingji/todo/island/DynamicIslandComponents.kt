package com.qingji.todo.island

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qingji.todo.ui.theme.AppleBlueDark
import com.qingji.todo.ui.theme.AppleGreenDark
import com.qingji.todo.ui.theme.AppleOrangeDark
import com.qingji.todo.ui.theme.AppleRedDark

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
 * 120Hz 纯净版苹果/OriginOS 灵动岛组件（v1.4.5）：
 * - 零外壳位移：移除所有外壳 translationX/Y，外壳 100% 锁死在前置摄像头正中，左右滑动绝不移动哪怕 1px
 * - 仅内部文字与任务信息在圆角裁切框内左右丝滑翻页（slideDirection 由底层原生手势引擎传入）
 * - 点击展开/收起、左右滑切待办、上滑收起/关闭全部由 DynamicIslandOverlayService 的原生 MotionEvent 统一驱动，
 *   彻底杜绝 Compose pointerInput 在 WindowManager 窗口缩放后失灵（只能开合两次）的问题
 */
@Composable
fun DynamicIslandCapsule(
    tasks: List<IslandTaskCard>,
    currentIndex: Int,
    expanded: Boolean,
    slideDirection: Int = 1,
    cutoutHoleWidthDp: Dp = 28.dp,
    cutoutHoleHeightDp: Dp = 24.dp,
    cutoutClearanceTopDp: Dp = 34.dp,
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

    // 外壳完全静止锚定在摄像头中心，绝不施加任何 translationX / translationY
    Surface(
        modifier = modifier
            .width(animatedWidth)
            .height(animatedHeight),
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
                // 紧凑态：两侧信息严格绕开中间前置摄像头，内部支持左右翻页淡入滑入
                AnimatedContent(
                    targetState = safeIndex,
                    transitionSpec = {
                        (slideInHorizontally { w -> slideDirection * (w / 4) } + fadeIn())
                            .togetherWith(slideOutHorizontally { w -> -slideDirection * (w / 4) } + fadeOut())
                    },
                    label = "island_compact_pager"
                ) { idx ->
                    val cur = tasks[idx.coerceIn(0, tasks.lastIndex)]
                    val curAccent = when {
                        cur.isPreAlert && !cur.isOverdue -> AppleBlueDark
                        cur.isOverdue -> AppleRedDark
                        else -> AppleOrangeDark
                    }
                    val curRightText = when {
                        cur.isPreAlert && !cur.isOverdue && !cur.countdownText.isNullOrBlank() ->
                            cur.countdownText.removePrefix("剩 ")
                        cur.isOverdue -> "已到期"
                        else -> cur.dueLabel.takeLast(5)
                    }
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
                                    .background(curAccent.copy(alpha = 0.24f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (cur.isPreAlert && !cur.isOverdue) Icons.Rounded.Timer else Icons.Rounded.Alarm,
                                    contentDescription = null,
                                    tint = curAccent,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                            if (tasks.size > 1) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "${idx + 1}/${tasks.size}",
                                    color = Color(0xFF98989F),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }

                        // 中央前置镜头绝对避让区
                        Spacer(modifier = Modifier.width(cutoutHoleWidthDp + 16.dp))

                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Text(
                                text = curRightText,
                                color = curAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Clip
                            )
                        }
                    }
                }
            } else {
                // 展开态：顶部完整避让摄像头，仅内部内容左右翻页，外壳纹丝不动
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
                                        .size(28.dp)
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
