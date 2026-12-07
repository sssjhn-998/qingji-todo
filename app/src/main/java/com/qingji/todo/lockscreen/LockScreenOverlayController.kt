package com.qingji.todo.lockscreen

import android.app.KeyguardManager
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.qingji.todo.TodoApplication
import com.qingji.todo.data.TodoItem
import com.qingji.todo.util.DateTimeUtil
import com.qingji.todo.util.DayPeriod
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 解锁瞬时隐藏判定器（纯函数，可 100% 单元测试）：
 * - 在 vivo OriginOS 上，指纹/人脸解锁通过瞬间 isDeviceLocked 立即变 false（t=0ms），
 *   而 isKeyguardLocked 要等解锁动画结束后约 300ms 才变 false；
 * - 因此在设备启用了安全锁屏（isDeviceSecure=true）时，一旦 !isDeviceLocked 即可提前 300ms 抢先隐藏，彻底零残留。
 */
object LockScreenVisibilityGuard {
    fun shouldHide(
        isKeyguardLocked: Boolean,
        isDeviceSecure: Boolean,
        isDeviceLocked: Boolean
    ): Boolean {
        if (!isKeyguardLocked) return true
        if (isDeviceSecure && !isDeviceLocked) return true
        return false
    }
}

/**
 * 锁屏悬浮窗安全区布局策略（纯函数，可 100% 单元测试）：
 * - 顶部起于 36.5% 屏高：完整避开 OriginOS / Android 锁屏大时钟与天气/日出小组件（约 27%-34.5%）；
 * - 底部硬上限 64.5% 屏高：确保无论待办数量多少，窗口下沿始终停留在屏下指纹解锁区（约 69%-77%）上方，
 *   不遮挡指纹图标，也不拦截指纹区域触控；超出高度的待办在卡片内部平滑滚动查看。
 */
data class LockScreenOverlayBounds(
    val topYPx: Int,
    val maxHeightPx: Int,
    val maxHeightDp: Float,
    val safeBottomYPx: Int
)

object LockScreenLayoutPolicy {
    const val TOP_RATIO = 0.365f
    const val SAFE_BOTTOM_RATIO = 0.645f
    const val MIN_HEIGHT_DP = 136f
    const val MAX_HEIGHT_DP = 250f

    fun computeOverlayBounds(screenHeightPx: Int, density: Float): LockScreenOverlayBounds {
        val safeHeight = screenHeightPx.coerceAtLeast(1)
        val safeDensity = density.coerceAtLeast(1f)
        val topY = (safeHeight * TOP_RATIO).toInt().coerceAtLeast(0)
        val safeBottomY = (safeHeight * SAFE_BOTTOM_RATIO).toInt().coerceAtLeast(topY + 1)
        val availablePx = (safeBottomY - topY).coerceAtLeast(1)
        val clampedDp = (availablePx / safeDensity).coerceIn(MIN_HEIGHT_DP, MAX_HEIGHT_DP)
        val finalMaxHeightPx = minOf((clampedDp * safeDensity).toInt(), availablePx).coerceAtLeast(1)
        return LockScreenOverlayBounds(
            topYPx = topY,
            maxHeightPx = finalMaxHeightPx,
            maxHeightDp = finalMaxHeightPx / safeDensity,
            safeBottomYPx = safeBottomY
        )
    }
}

/**
 * 原生 OriginOS / iOS 18 液态毛玻璃质感「锁屏悬浮待办小组件」：
 * - 与 vivo 锁屏天气/日出挂件同款轻透液态玻璃视觉（通透白雾玻璃渐变 + 顶部高光细描边 + 纯白微阴影文字）
 * - 精准定位在屏幕 39% 高度处：完整避开锁屏大时钟与天气/日出小组件，且与底部超声波指纹区保持充裕留白
 * - 运行在 IslandAccessibilityService 顶层图层，退出/划掉软件后依然稳定显示，解锁瞬间毫秒级隐藏
 */
class LockScreenOverlayController(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val savedStateOwner: SavedStateRegistryOwner
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var overlayView: FrameLayout? = null
    private var unlockWatchJob: Job? = null
    private var pendingItems by mutableStateOf<List<TodoItem>>(emptyList())

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    fun show(items: List<TodoItem>) {
        runOnMain {
            if (items.isEmpty()) {
                hideOnMain()
                return@runOnMain
            }
            pendingItems = items
            if (overlayView != null) return@runOnMain

            val density = context.resources.displayMetrics.density
            val screenHeight = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                windowManager.currentWindowMetrics.bounds.height()
            } else {
                context.resources.displayMetrics.heightPixels
            }
            // 计算指纹安全区内的悬浮窗位置与硬高度上限：绝不向下延伸遮挡指纹解锁
            val bounds = LockScreenLayoutPolicy.computeOverlayBounds(screenHeight, density)
            val targetTopY = bounds.topYPx
            val maxCardHeightDp = bounds.maxHeightDp.dp
            val cardWidthPx = (336f * density).toInt()

            val composeView = ComposeView(context).apply {
                setViewTreeLifecycleOwner(lifecycleOwner)
                setViewTreeSavedStateRegistryOwner(savedStateOwner)
                setContent {
                    LockScreenLiquidGlassWidgetCard(
                        items = pendingItems,
                        maxCardHeight = maxCardHeightDp,
                        onComplete = { item ->
                            val remaining = pendingItems.filterNot { it.id == item.id }
                            pendingItems = remaining
                            if (remaining.isEmpty()) {
                                hideOnMain()
                            }
                            scope.launch {
                                try {
                                    (context.applicationContext as TodoApplication).repository.markCompleted(item.id)
                                } catch (_: Exception) {
                                }
                            }
                        },
                        onClose = { hideOnMain() }
                    )
                }
            }

            val container = FrameLayout(context).apply {
                setViewTreeLifecycleOwner(lifecycleOwner)
                setViewTreeSavedStateRegistryOwner(savedStateOwner)
                addView(
                    composeView,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT
                    )
                )
            }

            @Suppress("DEPRECATION")
            val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED

            val params = WindowManager.LayoutParams(
                cardWidthPx,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                x = 0
                y = targetTopY
                windowAnimations = 0
            }

            try {
                windowManager.addView(container, params)
                overlayView = container
                if (powerManager.isInteractive) {
                    startUnlockWatcher()
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun shouldHideNow(): Boolean {
        return LockScreenVisibilityGuard.shouldHide(
            isKeyguardLocked = keyguardManager.isKeyguardLocked,
            isDeviceSecure = keyguardManager.isDeviceSecure,
            isDeviceLocked = keyguardManager.isDeviceLocked
        )
    }

    /**
     * 亮屏瞬间启动 16ms 高频锁屏态监测（仅在亮屏且卡片可见的几秒内运行，息屏或解锁立即停止，零额外耗电）：
     * 结合 isDeviceLocked（指纹/人脸通过瞬间即变 false）与窗口切换事件，抢先于桌面动画 0-16ms 内移除卡片。
     */
    fun onScreenTurnedOn() {
        runOnMain {
            if (overlayView == null) return@runOnMain
            if (shouldHideNow()) {
                hideOnMain()
            } else {
                startUnlockWatcher()
            }
        }
    }

    fun onScreenTurnedOff() {
        unlockWatchJob?.cancel()
        unlockWatchJob = null
    }

    private fun startUnlockWatcher() {
        unlockWatchJob?.cancel()
        unlockWatchJob = scope.launch {
            while (isActive) {
                if (!powerManager.isInteractive) {
                    break
                }
                if (shouldHideNow()) {
                    runOnMain { hideOnMain() }
                    break
                }
                delay(16L)
            }
        }
    }

    fun hide() {
        runOnMain { hideOnMain() }
    }

    fun destroy() {
        runOnMain {
            hideOnMain()
            scope.cancel()
        }
    }

    private fun hideOnMain() {
        unlockWatchJob?.cancel()
        unlockWatchJob = null
        overlayView?.let { view ->
            try {
                windowManager.removeViewImmediate(view)
            } catch (_: Exception) {
            }
        }
        overlayView = null
    }
}

@Composable
fun LockScreenLiquidGlassWidgetCard(
    items: List<TodoItem>,
    onComplete: (TodoItem) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    maxCardHeight: Dp = 224.dp
) {
    if (items.isEmpty()) return
    val now = System.currentTimeMillis()
    val overdueCount = items.count { DateTimeUtil.isOverdue(it.dueAtMillis, it.isCompleted, now) }
    val orderedGroups = DateTimeUtil.groupByDayPeriod(items)
    var collapsed by remember { mutableStateOf(false) }

    val glassShape = RoundedCornerShape(24.dp)
    val glassFill = Brush.verticalGradient(
        colors = listOf(
            Color(0x4A263042),
            Color(0x3D1C2434)
        )
    )
    val glassSpecularOverlay = Brush.verticalGradient(
        colors = listOf(
            Color(0x36FFFFFF),
            Color(0x12FFFFFF),
            Color(0x08FFFFFF)
        )
    )
    val glassRim = Brush.verticalGradient(
        colors = listOf(
            Color(0x80FFFFFF),
            Color(0x28FFFFFF),
            Color(0x40FFFFFF)
        )
    )
    val legibleShadow = Shadow(
        color = Color(0x55000000),
        offset = Offset(0f, 1.2f),
        blurRadius = 4f
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = maxCardHeight)
            .clip(glassShape)
            .background(glassFill)
            .background(glassSpecularOverlay)
            .border(BorderStroke(0.85.dp, glassRim), glassShape)
            .padding(horizontal = 15.dp, vertical = 10.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 极简液态玻璃顶栏：点击可一键折叠/展开，避让锁屏通知与指纹区
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { collapsed = !collapsed },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Checklist,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "提醒事项",
                    style = TextStyle(
                        color = Color.White.copy(alpha = 0.95f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        shadow = legibleShadow
                    )
                )
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x2AFFFFFF))
                        .padding(horizontal = 7.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = items.size.toString(),
                        style = TextStyle(
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            shadow = legibleShadow
                        )
                    )
                }
                if (overdueCount > 0) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x45FF453A))
                            .border(0.5.dp, Color(0x70FF6961), RoundedCornerShape(10.dp))
                            .padding(horizontal = 7.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "$overdueCount 项逾期",
                            color = Color(0xFFFFD1CE),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                if (collapsed) {
                    Text(
                        text = "展开",
                        style = TextStyle(
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 11.sp,
                            shadow = legibleShadow
                        )
                    )
                }
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .clickable { collapsed = !collapsed },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (collapsed) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                        contentDescription = if (collapsed) "展开待办" else "折叠待办",
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(2.dp))
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "暂时收起",
                        tint = Color.White.copy(alpha = 0.62f),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            if (!collapsed) {
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(thickness = 0.5.dp, color = Color(0x2BFFFFFF))

                // 卡片内部可滚动列表：待办再多也严格控制在指纹安全线上方，支持上下滑动查看全部
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    orderedGroups.forEachIndexed { groupIdx, group ->
                        val periodAccent = when (group.period) {
                            DayPeriod.MORNING -> Color(0xFFFFD166)
                            DayPeriod.AFTERNOON -> Color(0xFFFFB36B)
                            DayPeriod.EVENING -> Color(0xFFB8B8FF)
                            DayPeriod.UNSCHEDULED -> Color.White.copy(alpha = 0.72f)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = if (groupIdx == 0) 5.dp else 6.dp, bottom = 1.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(periodAccent)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = group.period.sectionLabel,
                                style = TextStyle(
                                    color = periodAccent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    shadow = legibleShadow
                                )
                            )
                        }

                        group.items.forEachIndexed { idx, item ->
                            val overdue = DateTimeUtil.isOverdue(item.dueAtMillis, item.isCompleted, now)
                            val timeOnly = item.dueAtMillis?.let { DateTimeUtil.formatTimeOnly(it) }
                            val shortDateTag = item.dueAtMillis?.let { DateTimeUtil.formatShortDateTag(it, now) }
                            val periodLine = when {
                                timeOnly == null -> "未定时"
                                shortDateTag != null -> "$shortDateTag·${group.period.shortLabel}"
                                else -> group.period.shortLabel
                            }
                            val statusBg = when {
                                item.isCompleted -> Color(0x3D30D158)
                                overdue -> Color(0x45FF453A)
                                else -> Color(0x24FFFFFF)
                            }
                            val statusTint = when {
                                item.isCompleted -> Color(0xFF9BF6B0)
                                overdue -> Color(0xFFFFD4D0)
                                else -> Color.White.copy(alpha = 0.90f)
                            }
                            val statusLabel = when {
                                item.isCompleted -> "已完成"
                                overdue -> "已逾期"
                                else -> "未完成"
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onComplete(item) }
                                    .padding(vertical = 5.5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // 1. 左侧：时间 + 上午/下午/晚上
                                Column(
                                    modifier = Modifier.width(48.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = timeOnly ?: "全天",
                                        style = TextStyle(
                                            color = if (overdue) Color(0xFFFFB4AE) else Color.White,
                                            fontSize = if (timeOnly != null) 12.5.sp else 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            shadow = legibleShadow
                                        ),
                                        maxLines = 1
                                    )
                                    Text(
                                        text = periodLine,
                                        style = TextStyle(
                                            color = if (overdue) Color(0xFFFFB4AE) else periodAccent,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            shadow = legibleShadow
                                        ),
                                        maxLines = 1
                                    )
                                }

                                Spacer(modifier = Modifier.width(7.dp))
                                Box(
                                    modifier = Modifier
                                        .width(2.dp)
                                        .height(22.dp)
                                        .clip(RoundedCornerShape(1.dp))
                                        .background(if (overdue) Color(0xFFFF7A72) else periodAccent.copy(alpha = 0.85f))
                                )
                                Spacer(modifier = Modifier.width(8.dp))

                                // 2. 中间：待办标题
                                Text(
                                    text = item.title,
                                    style = TextStyle(
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        shadow = legibleShadow
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )

                                Spacer(modifier = Modifier.width(8.dp))

                                // 3. 右侧：完成状态胶囊
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = statusBg
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .clip(CircleShape)
                                                .border(1.2.dp, statusTint, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (item.isCompleted) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = statusTint,
                                                    modifier = Modifier.size(8.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = statusLabel,
                                            color = statusTint,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            if (idx < group.items.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 65.dp),
                                    thickness = 0.5.dp,
                                    color = Color(0x1FFFFFFF)
                                )
                            }
                        }
                    }
                }

                if (items.size > 3) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "共 ${items.size} 项待办 · 上下滑动查看全部",
                        style = TextStyle(
                            color = Color.White.copy(alpha = 0.68f),
                            fontSize = 10.sp,
                            shadow = legibleShadow
                        ),
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
            }
        }
    }
}
