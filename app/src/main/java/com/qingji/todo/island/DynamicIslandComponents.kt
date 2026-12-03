package com.qingji.todo.island

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
 * 苹果 / OriginOS 风格极简灵动岛胶囊（v1.4.9 零横向偏移稳态版）：
 * - 紧凑态宽度严格恒定（不随任务条数增减跳变），收起弹簧采用临界阻尼（0.96f）无过冲回弹；
 * - 配合双恒定尺寸窗口无缝交接，缩小前后绝不发生 SurfaceFlinger 缓冲横向滑移；
 * - 紧凑态切页仅使用柔和淡入淡出（不横穿挖孔），展开态内部卡片优雅左右翻页、黑壳纹丝不动。
 */
@Composable
fun DynamicIslandCapsule(
    tasks: List<IslandTaskCard>,
    currentIndex: Int,
    expanded: Boolean,
    slideDirection: Int = 1,
    wrapCameraHole: Boolean = true,
    cutoutHoleWidthDp: Dp = 24.dp,
    cutoutHoleHeightDp: Dp = 22.dp,
    cutoutClearanceTopDp: Dp = 32.dp,
    onComplete: (IslandTaskCard) -> Unit,
    onSnooze: (IslandTaskCard) -> Unit,
    onDismiss: () -> Unit
) {
    if (tasks.isEmpty()) return
    val safeIndex = currentIndex.coerceIn(0, tasks.lastIndex)
    val showDots = tasks.size > 1

    // 紧凑态宽度严格恒定，避免异步加载更多待办后产生任何宽度跳变
    val compactWidth = if (wrapCameraHole) {
        maxOf(cutoutHoleWidthDp + 168.dp, 206.dp)
    } else {
        228.dp
    }
    val compactHeight = if (wrapCameraHole) {
        maxOf(cutoutHoleHeightDp + 6.dp, 32.dp)
    } else {
        34.dp
    }
    val expandedWidth = 352.dp
    val topContentPadding = if (wrapCameraHole) cutoutClearanceTopDp else 13.dp
    val expandedHeight = if (wrapCameraHole) {
        cutoutClearanceTopDp + (if (showDots) 158.dp else 146.dp)
    } else {
        if (showDots) 166.dp else 154.dp
    }

    // 展开时微弹灵动，收起时近临界阻尼稳稳落位，杜绝收起后的任何左右晃动
    val damping = if (expanded) 0.84f else 0.96f
    val animatedWidth by animateDpAsState(
        targetValue = if (expanded) expandedWidth else compactWidth,
        animationSpec = spring(dampingRatio = damping, stiffness = 460f),
        label = "island_width"
    )
    val animatedHeight by animateDpAsState(
        targetValue = if (expanded) expandedHeight else compactHeight,
        animationSpec = spring(dampingRatio = damping, stiffness = 460f),
        label = "island_height"
    )
    val animatedRadius by animateDpAsState(
        targetValue = if (expanded) 28.dp else (compactHeight / 2f),
        animationSpec = spring(dampingRatio = damping, stiffness = 460f),
        label = "island_radius"
    )

    Box(
        modifier = Modifier.padding(bottom = if (expanded) 8.dp else 12.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Surface(
            modifier = Modifier
                .width(animatedWidth)
                .height(animatedHeight),
            shape = RoundedCornerShape(animatedRadius),
            color = Color(0xFF000000),
            border = BorderStroke(0.7.dp, Color(0xFF28282C)),
            shadowElevation = if (expanded) 16.dp else 6.dp
        ) {
            if (!expanded) {
                // 紧凑态切页采用纯净淡入淡出，彻底杜绝内容或外壳在紧凑态出现左右滑动感
                AnimatedContent(
                    targetState = safeIndex,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        fadeIn(tween(170)).togetherWith(fadeOut(tween(130)))
                    },
                    label = "compact_content_fade"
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

                    if (wrapCameraHole) {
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
                                if (showDots) {
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "${idx + 1}/${tasks.size}",
                                        color = Color(0xFF98989F),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(cutoutHoleWidthDp + 16.dp))

                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Text(
                                    text = curRightText,
                                    color = curAccent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip
                                )
                            }
                        }
                    } else {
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
                }
            } else {
                // 展开态：内部任务卡片丝滑翻页，黑色外壳 100% 固定居中
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 16.dp, top = topContentPadding, end = 16.dp, bottom = 10.dp)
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
