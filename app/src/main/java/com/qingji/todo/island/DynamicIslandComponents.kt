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
 * 苹果 / OriginOS 风格极简灵动岛胶囊（v1.4.6 状态栏下方防遮挡版）：
 * - 定位在系统状态栏与前置摄像头正下方 4dp 处：绝不被 OriginOS 状态栏遮挡或抢夺触控事件
 * - 外壳 100% 居中锁定不动（无任何 translationX / nudge），左右滑动仅驱动内部任务内容切页
 * - 手势统一由原生 FrameLayout.dispatchTouchEvent 处理，任意次数点击开合均 100% 灵敏
 */
@Composable
fun DynamicIslandCapsule(
    tasks: List<IslandTaskCard>,
    currentIndex: Int,
    expanded: Boolean,
    slideDirection: Int = 1,
    onComplete: (IslandTaskCard) -> Unit,
    onSnooze: (IslandTaskCard) -> Unit,
    onDismiss: () -> Unit
) {
    if (tasks.isEmpty()) return
    val safeIndex = currentIndex.coerceIn(0, tasks.lastIndex)
    val showDots = tasks.size > 1

    val compactWidth = if (showDots) 232.dp else 214.dp
    val compactHeight = 34.dp
    val expandedWidth = 352.dp
    val expandedHeight = if (showDots) 166.dp else 154.dp

    val animatedWidth by animateDpAsState(
        targetValue = if (expanded) expandedWidth else compactWidth,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 460f),
        label = "island_width"
    )
    val animatedHeight by animateDpAsState(
        targetValue = if (expanded) expandedHeight else compactHeight,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 440f),
        label = "island_height"
    )
    val animatedRadius by animateDpAsState(
        targetValue = if (expanded) 28.dp else 17.dp,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f),
        label = "island_radius"
    )

    // 底部留出温和的透明触控缓冲，使紧凑态手指点击命中率更高（且完全位于状态栏下方）
    Box(
        modifier = Modifier.padding(bottom = if (expanded) 8.dp else 10.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Surface(
            modifier = Modifier
                .width(animatedWidth)
                .height(animatedHeight),
            shape = RoundedCornerShape(animatedRadius),
            color = Color(0xFF050507),
            border = BorderStroke(0.75.dp, Color(0xFF2C2C30)),
            shadowElevation = if (expanded) 16.dp else 8.dp
        ) {
            if (!expanded) {
                // 紧凑态：直接展示图标 + 标题摘要 + 倒计时/状态，左右滑仅内容切页，黑壳纹丝不动
                AnimatedContent(
                    targetState = safeIndex,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        (slideInHorizontally { w -> slideDirection * (w / 3) } + fadeIn())
                            .togetherWith(slideOutHorizontally { w -> -slideDirection * (w / 3) } + fadeOut())
                    },
                    label = "compact_content_pager"
                ) { idx ->
                    val cur = tasks[idx.coerceIn(0, tasks.lastIndex)]
                    val curAccent = when {
                        cur.isPreAlert && !cur.isOverdue -> AppleBlueDark
                        cur.isOverdue -> AppleRedDark
                        else -> AppleOrangeDark
                    }
                    val curRightText = when {
                        cur.isPreAlert && !cur.isOverdue && !cur.countdownText.isNullOrBlank() ->
                            cur.countdownText.removePrefix("剩 ").trim()
                        cur.isOverdue -> "已到期"
                        else -> cur.dueLabel.substringAfterLast(" ", cur.dueLabel).take(5)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(curAccent.copy(alpha = 0.24f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (cur.isPreAlert && !cur.isOverdue) Icons.Rounded.Timer else Icons.Rounded.Alarm,
                                contentDescription = null,
                                tint = curAccent,
                                modifier = Modifier.size(12.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(7.dp))

                        Text(
                            text = cur.title,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        Text(
                            text = curRightText,
                            color = curAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )

                        if (showDots) {
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "${idx + 1}/${tasks.size}",
                                color = Color(0xFF8E8E93),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            } else {
                // 展开态：紧致饱满的苹果深色卡片，仅内部内容左右翻页，外壳纹丝不动
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 16.dp, top = 13.dp, end = 16.dp, bottom = 10.dp)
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
                                        contentDescription = "关闭",
                                        tint = Color(0xFFAEAEB2),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }

                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = current.title,
                                    color = Color.White,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (current.note.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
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
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    onClick = { onComplete(current) },
                                    shape = RoundedCornerShape(20.dp),
                                    color = AppleGreenDark,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(Icons.Rounded.Check, null, tint = Color(0xFF04220B), modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = "已完成",
                                            color = Color(0xFF04220B),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Surface(
                                    onClick = { onSnooze(current) },
                                    shape = RoundedCornerShape(20.dp),
                                    color = Color(0xFF262629),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(Icons.Rounded.Snooze, null, tint = AppleBlueDark, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = "15分钟后",
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (showDots) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            tasks.indices.forEach { index ->
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 3.dp)
                                        .size(if (index == safeIndex) 5.5.dp else 4.dp)
                                        .clip(CircleShape)
                                        .background(if (index == safeIndex) Color.White else Color(0xFF48484A))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
