package com.qingji.todo.island

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.qingji.todo.R
import com.qingji.todo.TodoApplication
import com.qingji.todo.data.AppPreferences
import com.qingji.todo.util.DateTimeUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot

data class CutoutPlacement(
    val windowTopY: Int,
    val holeWidthDp: Int,
    val holeHeightDp: Int,
    val expandedTopClearanceDp: Int
)

object CutoutGeometryCalculator {
    fun calculate(
        lensTopPx: Float,
        lensBottomPx: Float,
        lensWidthPx: Float,
        density: Float,
        userOffsetDp: Int
    ): CutoutPlacement {
        val safeDensity = if (density > 0f) density else 3f
        val lensHeightDp = ((lensBottomPx - lensTopPx) / safeDensity).toInt().coerceIn(18, 36)
        val lensWidthDp = (lensWidthPx / safeDensity).toInt().coerceIn(20, 44)

        val pillHeightDp = maxOf(lensHeightDp + 6, 32)
        val pillHeightPx = pillHeightDp * safeDensity
        val lensCenterY = (lensTopPx + lensBottomPx) / 2f
        val userOffsetPx = userOffsetDp * safeDensity

        val windowTopY = (lensCenterY - pillHeightPx / 2f + userOffsetPx).toInt().coerceAtLeast(0)
        val lensBottomInWindowDp = ((lensBottomPx - windowTopY) / safeDensity).toInt().coerceAtLeast(pillHeightDp - 4)
        val expandedTopClearanceDp = (lensBottomInWindowDp + 6).coerceIn(28, 48)

        return CutoutPlacement(
            windowTopY = windowTopY,
            holeWidthDp = lensWidthDp,
            holeHeightDp = lensHeightDp,
            expandedTopClearanceDp = expandedTopClearanceDp
        )
    }
}

/**
 * 原生手势分类器（纯函数，可 100% 单元测试验证）：
 * 杜绝点击展开失灵与左右滑动误判
 */
enum class IslandGestureResult {
    NONE,
    TAP_TOGGLE,
    SWIPE_NEXT,
    SWIPE_PREV,
    SWIPE_UP,
    SWIPE_DOWN,
    SWIPE_DISMISS
}

object IslandGestureClassifier {
    fun classify(
        dxPx: Float,
        dyPx: Float,
        density: Float,
        taskCount: Int
    ): IslandGestureResult {
        val tapSlop = 14f * density
        val horizThreshold = 26f * density
        val vertThreshold = 24f * density
        val dismissHorizThreshold = 78f * density

        val dist = hypot(dxPx.toDouble(), dyPx.toDouble()).toFloat()
        if (dist <= tapSlop) return IslandGestureResult.TAP_TOGGLE

        val absX = abs(dxPx)
        val absY = abs(dyPx)
        return when {
            absX > absY && absX >= horizThreshold -> {
                if (taskCount > 1) {
                    if (dxPx < 0f) IslandGestureResult.SWIPE_NEXT else IslandGestureResult.SWIPE_PREV
                } else if (absX >= dismissHorizThreshold) {
                    IslandGestureResult.SWIPE_DISMISS
                } else {
                    IslandGestureResult.NONE
                }
            }
            dyPx <= -vertThreshold && absY >= absX -> IslandGestureResult.SWIPE_UP
            dyPx >= vertThreshold && absY >= absX -> IslandGestureResult.SWIPE_DOWN
            else -> IslandGestureResult.NONE
        }
    }
}

/**
 * 120Hz 原生手势驱动灵动岛悬浮服务（v1.4.5）：
 * - 手势全部在原生 FrameLayout.dispatchTouchEvent 中基于 rawX/rawY 判定：
 *   彻底解决 Compose pointerInput 在 WindowManager 缩放后“只能打开缩小两次”的失灵问题
 * - 窗口 flags 保持恒定（不反复切换 FLAG_WATCH_OUTSIDE_TOUCH），x 坐标恒为 0，外壳 100% 不偏移
 */
class DynamicIslandOverlayService : Service(), LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var autoDismissJob: Job? = null
    private var shrinkWindowJob: Job? = null

    private var windowManager: WindowManager? = null
    private var rootContainer: FrameLayout? = null
    private var windowParams: WindowManager.LayoutParams? = null

    private var taskCards by mutableStateOf<List<IslandTaskCard>>(emptyList())
    private var currentIndex by mutableIntStateOf(0)
    private var slideDirection by mutableIntStateOf(1)
    private var primaryDueMillis by mutableLongStateOf(0L)
    private var isPreAlertMode by mutableStateOf(false)
    private var isExpanded by mutableStateOf(false)
    private var placement by mutableStateOf(
        CutoutPlacement(windowTopY = 24, holeWidthDp = 26, holeHeightDp = 24, expandedTopClearanceDp = 34)
    )

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISMISS) {
            dismissAndStop()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val todoId = intent?.getLongExtra(EXTRA_TODO_ID, -1L) ?: -1L
        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "待办事项到期提醒" }
        val note = intent?.getStringExtra(EXTRA_NOTE).orEmpty()
        val dueMillis = intent?.getLongExtra(EXTRA_DUE_MILLIS, System.currentTimeMillis())
            ?: System.currentTimeMillis()
        val isDemo = intent?.getBooleanExtra(EXTRA_IS_DEMO, false) ?: false
        val isPreAlert = intent?.getBooleanExtra(EXTRA_IS_PRE_ALERT, false) ?: false

        primaryDueMillis = dueMillis
        isPreAlertMode = isPreAlert

        val primaryCard = IslandTaskCard(
            id = todoId,
            title = title,
            note = note,
            dueLabel = DateTimeUtil.formatDueLabel(dueMillis),
            isOverdue = !isDemo && !isPreAlert && dueMillis <= System.currentTimeMillis(),
            isPreAlert = isPreAlert,
            countdownText = if (isPreAlert) formatCountdown(dueMillis) else null
        )

        taskCards = listOf(primaryCard)
        currentIndex = 0
        promoteForeground(title)

        val wantExpanded = !isPreAlert
        showOrUpdateOverlay(initiallyExpanded = wantExpanded)
        loadAdditionalPendingTasks(primaryCard, isDemo)
        scheduleAutoCollapse()

        return START_NOT_STICKY
    }

    private fun loadAdditionalPendingTasks(primary: IslandTaskCard, isDemo: Boolean) {
        serviceScope.launch {
            val extraCards = withContext(Dispatchers.IO) {
                val repo = (application as TodoApplication).repository
                val now = System.currentTimeMillis()
                val realPending = repo.getAllSync()
                    .filter { !it.isCompleted && it.id != primary.id }
                    .take(4)
                    .map { item ->
                        val due = item.dueAtMillis
                        IslandTaskCard(
                            id = item.id,
                            title = item.title,
                            note = item.note,
                            dueLabel = due?.let { DateTimeUtil.formatDueLabel(it, now) } ?: "未设时间",
                            isOverdue = DateTimeUtil.isOverdue(due, false, now),
                            isPreAlert = false
                        )
                    }
                if (realPending.isEmpty() && isDemo) {
                    listOf(
                        IslandTaskCard(
                            id = -2L,
                            title = "左右滑动原地切换待办（外壳不动）",
                            note = "点击可无限次展开/收起，上滑关闭",
                            dueLabel = "今天 20:00",
                            isOverdue = false
                        ),
                        IslandTaskCard(
                            id = -3L,
                            title = "锁屏已升级为苹果小组件卡片",
                            note = "亮屏可直接点击任意条目圆圈勾选",
                            dueLabel = "明天 09:00",
                            isOverdue = false
                        )
                    )
                } else {
                    realPending
                }
            }
            if (extraCards.isNotEmpty()) {
                taskCards = listOf(primary) + extraCards
            }
        }
    }

    private fun measureCutoutPlacement(): CutoutPlacement {
        val density = resources.displayMetrics.density
        val userOffsetDp = AppPreferences.getIslandTopOffsetDp(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val metrics = windowManager?.currentWindowMetrics
                val cutout = metrics?.windowInsets?.displayCutout
                if (cutout != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val path = cutout.cutoutPath
                        if (path != null && !path.isEmpty) {
                            val bounds = RectF()
                            @Suppress("DEPRECATION")
                            path.computeBounds(bounds, true)
                            if (bounds.height() > 0f && bounds.width() > 0f) {
                                return CutoutGeometryCalculator.calculate(
                                    lensTopPx = bounds.top,
                                    lensBottomPx = bounds.bottom,
                                    lensWidthPx = bounds.width(),
                                    density = density,
                                    userOffsetDp = userOffsetDp
                                )
                            }
                        }
                    }

                    val rect = cutout.boundingRectTop
                    if (rect.height() > 0) {
                        val estDiameterPx = (22f * density).coerceAtMost(rect.height().toFloat())
                        val estBottom = rect.bottom.toFloat() - 2f * density
                        val estTop = (estBottom - estDiameterPx).coerceAtLeast(rect.top.toFloat())
                        val estWidth = rect.width().toFloat().coerceIn(20f * density, 38f * density)
                        return CutoutGeometryCalculator.calculate(
                            lensTopPx = estTop,
                            lensBottomPx = estBottom,
                            lensWidthPx = estWidth,
                            density = density,
                            userOffsetDp = userOffsetDp
                        )
                    }
                }

                val statusTop = metrics?.windowInsets?.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars())?.top ?: 0
                if (statusTop > 0) {
                    val estDiameter = 22f * density
                    val centerY = statusTop * 0.56f
                    return CutoutGeometryCalculator.calculate(
                        lensTopPx = centerY - estDiameter / 2f,
                        lensBottomPx = centerY + estDiameter / 2f,
                        lensWidthPx = 24f * density,
                        density = density,
                        userOffsetDp = userOffsetDp
                    )
                }
            } catch (_: Exception) {
            }
        }
        return CutoutGeometryCalculator.calculate(
            lensTopPx = 12f * density,
            lensBottomPx = 34f * density,
            lensWidthPx = 24f * density,
            density = density,
            userOffsetDp = userOffsetDp
        )
    }

    private fun promoteForeground(title: String) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_todo)
            .setContentTitle(if (isPreAlertMode) "灵动岛临期倒计时中" else "灵动岛提醒中")
            .setContentText(title)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    FOREGROUND_NOTIF_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(FOREGROUND_NOTIF_ID, notification)
            }
        } catch (_: Exception) {
        }
    }

    private fun computeWindowSize(expanded: Boolean): Pair<Int, Int> {
        val density = resources.displayMetrics.density
        return if (expanded) {
            val h = ((placement.expandedTopClearanceDp + 178) * density).toInt()
            WindowManager.LayoutParams.MATCH_PARENT to h
        } else {
            val compactW = ((maxOf(placement.holeWidthDp + 162, 204) + 28) * density).toInt()
            val compactH = ((maxOf(placement.holeHeightDp + 6, 32) + 22) * density).toInt()
            compactW to compactH
        }
    }

    private fun constantWindowFlags(): Int {
        return WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
    }

    private fun showOrUpdateOverlay(initiallyExpanded: Boolean) {
        val measured = measureCutoutPlacement()
        placement = measured

        if (rootContainer != null) {
            windowParams?.let { params ->
                params.x = 0
                params.y = measured.windowTopY
                try {
                    windowManager?.updateViewLayout(rootContainer, params)
                } catch (_: Exception) {
                }
            }
            setExpandedSmooth(initiallyExpanded)
            return
        }

        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        val (initW, initH) = computeWindowSize(initiallyExpanded)

        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@DynamicIslandOverlayService)
            setViewTreeSavedStateRegistryOwner(this@DynamicIslandOverlayService)
            setContent {
                LaunchedEffect(primaryDueMillis, isPreAlertMode) {
                    if (isPreAlertMode) {
                        while (true) {
                            val remainSec = ((primaryDueMillis - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
                            val updatedList = taskCards.toMutableList()
                            if (updatedList.isNotEmpty()) {
                                val first = updatedList[0]
                                if (remainSec <= 0L) {
                                    updatedList[0] = first.copy(
                                        isPreAlert = false,
                                        isOverdue = true,
                                        countdownText = null
                                    )
                                    taskCards = updatedList
                                    isPreAlertMode = false
                                    setExpandedSmooth(true)
                                    scheduleAutoCollapse()
                                    break
                                } else {
                                    updatedList[0] = first.copy(countdownText = formatCountdown(primaryDueMillis))
                                    taskCards = updatedList
                                }
                            }
                            delay(1_000L)
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    DynamicIslandCapsule(
                        tasks = taskCards,
                        currentIndex = currentIndex,
                        expanded = isExpanded,
                        slideDirection = slideDirection,
                        cutoutHoleWidthDp = placement.holeWidthDp.dp,
                        cutoutHoleHeightDp = placement.holeHeightDp.dp,
                        cutoutClearanceTopDp = placement.expandedTopClearanceDp.dp,
                        onComplete = { card ->
                            if (card.id > 0L) {
                                serviceScope.launch(Dispatchers.IO) {
                                    (application as TodoApplication).repository.markCompleted(card.id)
                                }
                            }
                            removeCardOrDismiss(card.id)
                        },
                        onSnooze = { card ->
                            if (card.id > 0L) {
                                serviceScope.launch(Dispatchers.IO) {
                                    (application as TodoApplication).repository.snoozeReminder(card.id, 15)
                                }
                            }
                            removeCardOrDismiss(card.id)
                        },
                        onDismiss = { dismissAndStop() }
                    )
                }
            }
        }

        val density = resources.displayMetrics.density

        // 原生 Android 级别手势分发器：不依赖 Compose pointerInput，彻底解决多次缩放后失灵
        val container = object : FrameLayout(this) {
            private var downRawX = 0f
            private var downRawY = 0f
            private var downLocalX = 0f
            private var downLocalY = 0f
            private var tracking = false
            private var interceptedSwipe = false

            override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
                if (ev == null) return false

                if (ev.action == MotionEvent.ACTION_OUTSIDE) {
                    if (isExpanded) {
                        setExpandedSmooth(false)
                        scheduleAutoCollapse()
                    }
                    return false
                }

                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawX = ev.rawX
                        downRawY = ev.rawY
                        downLocalX = ev.x
                        downLocalY = ev.y
                        tracking = true
                        interceptedSwipe = false
                        // 紧凑态不向子 View 传事件，直接由原生容器处理展开/滑动
                        if (!isExpanded) return true
                        // 展开态同时通知子 View（保证按钮按下态生效），并强制返回 true 确保空白/文字区也一定能收到 MOVE 与 UP
                        super.dispatchTouchEvent(ev)
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        if (!tracking) return super.dispatchTouchEvent(ev)
                        val dx = ev.rawX - downRawX
                        val dy = ev.rawY - downRawY
                        if (!isExpanded) return true
                        // 展开态一旦明确开始滑动，取消子按钮按下态防止误点「已完成」
                        if (!interceptedSwipe && hypot(dx.toDouble(), dy.toDouble()) > 16f * density) {
                            interceptedSwipe = true
                            val cancelEv = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
                            super.dispatchTouchEvent(cancelEv)
                            cancelEv.recycle()
                            return true
                        }
                        return if (interceptedSwipe) true else super.dispatchTouchEvent(ev)
                    }

                    MotionEvent.ACTION_UP -> {
                        if (!tracking) return super.dispatchTouchEvent(ev)
                        tracking = false
                        val dx = ev.rawX - downRawX
                        val dy = ev.rawY - downRawY
                        val gesture = IslandGestureClassifier.classify(dx, dy, density, taskCards.size)

                        if (!isExpanded) {
                            handleGesture(gesture)
                            return true
                        }

                        if (interceptedSwipe) {
                            handleGesture(gesture)
                            return true
                        }

                        // 展开态点击：精确判断是否落在按钮区（右上角 × 按钮 / 底部操作按钮行）
                        val cardHalfW = 176f * density
                        val cardRightX = (width / 2f) + cardHalfW
                        val hitCloseArea = downLocalX in (cardRightX - 54f * density)..(cardRightX + 4f * density) &&
                            downLocalY in (placement.expandedTopClearanceDp - 4f) * density..(placement.expandedTopClearanceDp + 44f) * density
                        val hitBottomButtons = downLocalY > (placement.expandedTopClearanceDp + 94f) * density

                        return if (gesture == IslandGestureResult.TAP_TOGGLE && !hitCloseArea && !hitBottomButtons) {
                            // 点击展开卡片正文/空白处 -> 直接丝滑收起
                            val cancelEv = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
                            super.dispatchTouchEvent(cancelEv)
                            cancelEv.recycle()
                            handleGesture(IslandGestureResult.TAP_TOGGLE)
                            true
                        } else {
                            // 点击「已完成」「15分钟后」「×」交由 Compose 按钮正常响应
                            super.dispatchTouchEvent(ev)
                        }
                    }

                    MotionEvent.ACTION_CANCEL -> {
                        tracking = false
                        interceptedSwipe = false
                        return if (!isExpanded) true else super.dispatchTouchEvent(ev)
                    }
                }
                return super.dispatchTouchEvent(ev)
            }
        }.apply {
            setViewTreeLifecycleOwner(this@DynamicIslandOverlayService)
            setViewTreeSavedStateRegistryOwner(this@DynamicIslandOverlayService)
            addView(
                composeView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val params = WindowManager.LayoutParams(
            initW,
            initH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            constantWindowFlags(),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = measured.windowTopY
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        try {
            windowManager?.addView(container, params)
            rootContainer = container
            windowParams = params
            isExpanded = false
            if (initiallyExpanded) {
                serviceScope.launch {
                    delay(16L)
                    isExpanded = true
                }
            }
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private fun handleGesture(gesture: IslandGestureResult) {
        when (gesture) {
            IslandGestureResult.TAP_TOGGLE -> {
                setExpandedSmooth(!isExpanded)
                scheduleAutoCollapse()
            }
            IslandGestureResult.SWIPE_NEXT -> {
                if (taskCards.size > 1) {
                    slideDirection = 1
                    currentIndex = (currentIndex + 1) % taskCards.size
                    scheduleAutoCollapse()
                }
            }
            IslandGestureResult.SWIPE_PREV -> {
                if (taskCards.size > 1) {
                    slideDirection = -1
                    currentIndex = (currentIndex - 1 + taskCards.size) % taskCards.size
                    scheduleAutoCollapse()
                }
            }
            IslandGestureResult.SWIPE_UP -> {
                if (isExpanded) {
                    setExpandedSmooth(false)
                    scheduleAutoCollapse()
                } else {
                    dismissAndStop()
                }
            }
            IslandGestureResult.SWIPE_DOWN -> {
                if (!isExpanded) {
                    setExpandedSmooth(true)
                    scheduleAutoCollapse()
                }
            }
            IslandGestureResult.SWIPE_DISMISS -> {
                dismissAndStop()
            }
            IslandGestureResult.NONE -> Unit
        }
    }

    private fun setExpandedSmooth(expand: Boolean) {
        shrinkWindowJob?.cancel()
        val view = rootContainer ?: return
        val params = windowParams ?: return

        if (expand) {
            val (w, h) = computeWindowSize(true)
            params.x = 0
            params.width = w
            params.height = h
            try {
                windowManager?.updateViewLayout(view, params)
                view.requestLayout()
            } catch (_: Exception) {
            }
            isExpanded = true
        } else {
            isExpanded = false
            shrinkWindowJob = serviceScope.launch {
                delay(320L)
                if (isExpanded) return@launch
                val v = rootContainer ?: return@launch
                val p = windowParams ?: return@launch
                val (w, h) = computeWindowSize(false)
                p.x = 0
                p.width = w
                p.height = h
                try {
                    windowManager?.updateViewLayout(v, p)
                    v.requestLayout()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun removeCardOrDismiss(cardId: Long) {
        val remaining = taskCards.filterNot { it.id == cardId }
        if (remaining.isEmpty()) {
            dismissAndStop()
        } else {
            taskCards = remaining
            currentIndex = currentIndex.coerceIn(0, remaining.lastIndex)
            scheduleAutoCollapse()
        }
    }

    private fun scheduleAutoCollapse() {
        autoDismissJob?.cancel()
        if (isPreAlertMode && !isExpanded) return
        autoDismissJob = serviceScope.launch {
            if (isExpanded) {
                delay(15_000L)
                setExpandedSmooth(false)
            }
            if (!isPreAlertMode) {
                delay(45_000L)
                dismissAndStop()
            }
        }
    }

    private fun formatCountdown(dueMillis: Long): String {
        val remainSec = ((dueMillis - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
        return String.format("剩 %02d:%02d", remainSec / 60, remainSec % 60)
    }

    private fun dismissAndStop() {
        autoDismissJob?.cancel()
        shrinkWindowJob?.cancel()
        rootContainer?.let { view ->
            try {
                windowManager?.removeViewImmediate(view)
            } catch (_: Exception) {
            }
        }
        rootContainer = null
        windowParams = null
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        stopSelf()
    }

    override fun onDestroy() {
        autoDismissJob?.cancel()
        shrinkWindowJob?.cancel()
        rootContainer?.let { view ->
            try {
                windowManager?.removeViewImmediate(view)
            } catch (_: Exception) {
            }
        }
        rootContainer = null
        windowParams = null
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "桌面灵动岛到时提示",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = "用于支撑桌面顶部灵动岛到期与临期倒计时胶囊展示"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "qingji_dynamic_island_channel"
        private const val FOREGROUND_NOTIF_ID = 9001

        const val ACTION_SHOW = "com.qingji.todo.ACTION_SHOW_ISLAND"
        const val ACTION_DISMISS = "com.qingji.todo.ACTION_DISMISS_ISLAND"

        const val EXTRA_TODO_ID = "island_todo_id"
        const val EXTRA_TITLE = "island_title"
        const val EXTRA_NOTE = "island_note"
        const val EXTRA_DUE_MILLIS = "island_due_millis"
        const val EXTRA_IS_DEMO = "island_is_demo"
        const val EXTRA_IS_PRE_ALERT = "island_is_pre_alert"

        fun showReminder(
            context: Context,
            todoId: Long,
            title: String,
            note: String,
            dueMillis: Long,
            isDemo: Boolean = false,
            isPreAlert: Boolean = false
        ): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            val intent = Intent(context, DynamicIslandOverlayService::class.java).apply {
                action = ACTION_SHOW
                putExtra(EXTRA_TODO_ID, todoId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_NOTE, note)
                putExtra(EXTRA_DUE_MILLIS, dueMillis)
                putExtra(EXTRA_IS_DEMO, isDemo)
                putExtra(EXTRA_IS_PRE_ALERT, isPreAlert)
            }
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (_: Exception) {
                try {
                    context.startService(intent)
                    true
                } catch (_: Exception) {
                    false
                }
            }
        }
    }
}
