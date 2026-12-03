package com.qingji.todo.island

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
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
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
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

data class IslandPlacement(
    val windowTopY: Int,
    val safeTopPx: Int
)

/**
 * 物理挖孔几何定位器（用于 TYPE_ACCESSIBILITY_OVERLAY 顶层图层，直接包裹 vivo X300 前置镜头）
 */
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
 * 状态栏安全区下方定位计算器（用于未开无障碍时的 TYPE_APPLICATION_OVERLAY 自动回退）
 */
object IslandPlacementCalculator {
    fun calculateBelowStatusBar(
        statusBarTopPx: Int,
        cutoutSafeTopPx: Int,
        density: Float,
        userOffsetDp: Int
    ): IslandPlacement {
        val safeDensity = if (density > 0f) density else 3f
        val minStatusPx = (36f * safeDensity).toInt()
        val safeTopPx = maxOf(statusBarTopPx, cutoutSafeTopPx, minStatusPx)
        val gapPx = (4f * safeDensity).toInt()
        val userOffsetPx = (userOffsetDp * safeDensity).toInt()
        val minAllowedY = (safeTopPx - (8f * safeDensity).toInt()).coerceAtLeast(0)
        val windowTopY = (safeTopPx + gapPx + userOffsetPx).coerceAtLeast(minAllowedY)
        return IslandPlacement(windowTopY = windowTopY, safeTopPx = safeTopPx)
    }
}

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
        val tapSlop = 16f * density
        val horizThreshold = 32f * density
        val vertThreshold = 26f * density
        val dismissHorizThreshold = 82f * density

        val dist = hypot(dxPx.toDouble(), dyPx.toDouble()).toFloat()
        if (dist <= tapSlop) return IslandGestureResult.TAP_TOGGLE

        return if (abs(dxPx) >= abs(dyPx)) {
            if (taskCount > 1 && abs(dxPx) >= horizThreshold) {
                if (dxPx < 0f) IslandGestureResult.SWIPE_NEXT else IslandGestureResult.SWIPE_PREV
            } else if (taskCount <= 1 && abs(dxPx) >= dismissHorizThreshold) {
                IslandGestureResult.SWIPE_DISMISS
            } else {
                IslandGestureResult.NONE
            }
        } else {
            when {
                dyPx <= -vertThreshold -> IslandGestureResult.SWIPE_UP
                dyPx >= vertThreshold -> IslandGestureResult.SWIPE_DOWN
                else -> IslandGestureResult.NONE
            }
        }
    }
}

/**
 * 零横向偏移的双恒定尺寸窗口灵动岛引擎（v1.4.9）：
 * - 彻底摒弃对单个 WindowManager 窗口动态修改 width（此前从 MATCH_PARENT 缩小到 compactW 时，
 *   SurfaceFlinger 会把旧缓冲偏移渲染 1-2 帧，导致「缩小后左右滑动/跳动」）；
 * - 改为「恒定宽紧凑窗」与「恒定宽展开窗」两套严格居中、绝不改宽度的窗口同像素坐标交接，
 *   并强制 windowAnimations = 0，展开/缩小全程 0px 横向偏移！
 */
class DynamicIslandHostController(
    private val context: Context,
    private val windowType: Int,
    private val wrapCameraHole: Boolean,
    private val lifecycleOwner: LifecycleOwner,
    private val savedStateOwner: SavedStateRegistryOwner,
    private val onDismissed: () -> Unit = {}
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    private var compactWindow: FrameLayout? = null
    private var expandedWindow: FrameLayout? = null
    private var autoDismissJob: Job? = null
    private var handoffJob: Job? = null

    private var taskCards by mutableStateOf<List<IslandTaskCard>>(emptyList())
    private var currentIndex by mutableIntStateOf(0)
    private var slideDirection by mutableIntStateOf(1)
    private var isExpanded by mutableStateOf(false)
    private var isPreAlertMode by mutableStateOf(false)
    private var primaryDueMillis by mutableLongStateOf(0L)
    private var currentTopY by mutableIntStateOf(132)
    private var cutoutPlacement by mutableStateOf(CutoutPlacement(24, 24, 22, 34))

    fun showTask(
        todoId: Long,
        title: String,
        note: String,
        dueMillis: Long,
        isPreAlert: Boolean
    ) {
        runOnMain {
            showTaskOnMain(todoId, title, note, dueMillis, isPreAlert)
        }
    }

    private fun showTaskOnMain(
        todoId: Long,
        title: String,
        note: String,
        dueMillis: Long,
        isPreAlert: Boolean
    ) {
        val now = System.currentTimeMillis()
        val dueLabel = DateTimeUtil.formatDueLabel(dueMillis, now)
        val overdue = !isPreAlert && DateTimeUtil.isOverdue(dueMillis, false, now)

        val primaryCard = IslandTaskCard(
            id = todoId,
            title = title.ifBlank { "有一项待办已到期" },
            note = note,
            dueLabel = dueLabel,
            isOverdue = overdue,
            isPreAlert = isPreAlert,
            countdownText = if (isPreAlert) formatCountdown(dueMillis) else null
        )

        isPreAlertMode = isPreAlert
        primaryDueMillis = dueMillis
        taskCards = listOf(primaryCard)
        currentIndex = 0
        slideDirection = 1
        currentTopY = measureTopY()

        // 先挂载对应状态的恒定尺寸窗口
        if (isPreAlert) {
            isExpanded = false
            attachCompactWindow()
            removeExpandedWindow()
        } else {
            isExpanded = false
            attachExpandedWindow()
            removeCompactWindow()
            scope.launch {
                delay(16L)
                isExpanded = true
            }
        }

        loadAdditionalPendingTasks(primaryCard)
        scheduleAutoCollapse()
    }

    fun dismiss() {
        runOnMain {
            autoDismissJob?.cancel()
            handoffJob?.cancel()
            removeCompactWindow()
            removeExpandedWindow()
            onDismissed()
        }
    }

    fun destroy() {
        runOnMain {
            autoDismissJob?.cancel()
            handoffJob?.cancel()
            removeCompactWindow()
            removeExpandedWindow()
            scope.cancel()
        }
    }

    private fun attachCompactWindow() {
        val existing = compactWindow
        val topY = currentTopY
        if (existing != null) {
            val lp = existing.layoutParams as? WindowManager.LayoutParams
            if (lp != null && lp.y != topY) {
                lp.x = 0
                lp.y = topY
                try {
                    windowManager.updateViewLayout(existing, lp)
                } catch (_: Exception) {
                }
            }
            return
        }

        val (w, h) = computeCompactWindowSize()
        val container = buildWindowContainer(forExpandedWindow = false)
        val params = buildLayoutParams(w, h, topY)
        try {
            windowManager.addView(container, params)
            compactWindow = container
        } catch (_: Exception) {
        }
    }

    private fun attachExpandedWindow() {
        val existing = expandedWindow
        val topY = currentTopY
        if (existing != null) {
            val lp = existing.layoutParams as? WindowManager.LayoutParams
            if (lp != null && lp.y != topY) {
                lp.x = 0
                lp.y = topY
                try {
                    windowManager.updateViewLayout(existing, lp)
                } catch (_: Exception) {
                }
            }
            return
        }

        val (w, h) = computeExpandedWindowSize()
        val container = buildWindowContainer(forExpandedWindow = true)
        val params = buildLayoutParams(w, h, topY)
        try {
            windowManager.addView(container, params)
            expandedWindow = container
        } catch (_: Exception) {
        }
    }

    private fun removeCompactWindow() {
        compactWindow?.let { view ->
            try {
                windowManager.removeViewImmediate(view)
            } catch (_: Exception) {
            }
        }
        compactWindow = null
    }

    private fun removeExpandedWindow() {
        expandedWindow?.let { view ->
            try {
                windowManager.removeViewImmediate(view)
            } catch (_: Exception) {
            }
        }
        expandedWindow = null
    }

    private fun buildLayoutParams(w: Int, h: Int, topY: Int): WindowManager.LayoutParams {
        val baseFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        val flags = if (wrapCameraHole) {
            baseFlags or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        } else {
            baseFlags
        }
        return WindowManager.LayoutParams(
            w,
            h,
            windowType,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = topY
            // 彻底禁用系统窗口进出场/尺寸变换动画，消除 OriginOS 窗口交接时的任何位移
            windowAnimations = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun buildWindowContainer(forExpandedWindow: Boolean): FrameLayout {
        val density = context.resources.displayMetrics.density

        val composeView = ComposeView(context).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(savedStateOwner)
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
                        // 紧凑窗永久锁定渲染紧凑态；展开窗随 isExpanded 丝滑展开与收起
                        expanded = if (forExpandedWindow) isExpanded else false,
                        slideDirection = slideDirection,
                        wrapCameraHole = wrapCameraHole,
                        cutoutHoleWidthDp = cutoutPlacement.holeWidthDp.dp,
                        cutoutHoleHeightDp = cutoutPlacement.holeHeightDp.dp,
                        cutoutClearanceTopDp = cutoutPlacement.expandedTopClearanceDp.dp,
                        onComplete = { card ->
                            if (card.id > 0L) {
                                scope.launch(Dispatchers.IO) {
                                    (context.applicationContext as TodoApplication).repository.markCompleted(card.id)
                                }
                            }
                            removeCardOrDismiss(card.id)
                        },
                        onSnooze = { card ->
                            if (card.id > 0L) {
                                scope.launch(Dispatchers.IO) {
                                    (context.applicationContext as TodoApplication).repository.snoozeReminder(card.id, 15)
                                }
                            }
                            removeCardOrDismiss(card.id)
                        },
                        onDismiss = { dismiss() }
                    )
                }
            }
        }

        return object : FrameLayout(context) {
            private var downRawX = 0f
            private var downRawY = 0f
            private var downLocalX = 0f
            private var downLocalY = 0f
            private var tracking = false
            private var interceptedSwipe = false

            override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
                if (ev == null) return false

                if (ev.action == MotionEvent.ACTION_OUTSIDE) {
                    if (forExpandedWindow && isExpanded) {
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
                        if (!forExpandedWindow || !isExpanded) return true
                        super.dispatchTouchEvent(ev)
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        if (!tracking) return super.dispatchTouchEvent(ev)
                        val dx = ev.rawX - downRawX
                        val dy = ev.rawY - downRawY
                        if (!forExpandedWindow || !isExpanded) return true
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

                        if (!forExpandedWindow || !isExpanded) {
                            handleGesture(gesture)
                            return true
                        }

                        if (interceptedSwipe) {
                            handleGesture(gesture)
                            return true
                        }

                        val contentTopDp = if (wrapCameraHole) cutoutPlacement.expandedTopClearanceDp.toFloat() else 0f
                        val cardRightX = (width / 2f) + 176f * density
                        val hitCloseArea = downLocalX in (cardRightX - 54f * density)..(cardRightX + 4f * density) &&
                            downLocalY in ((contentTopDp - 4f).coerceAtLeast(0f) * density)..((contentTopDp + 48f) * density)
                        val hitBottomButtons = downLocalY > (contentTopDp + 94f) * density

                        return if (gesture == IslandGestureResult.TAP_TOGGLE && !hitCloseArea && !hitBottomButtons) {
                            val cancelEv = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
                            super.dispatchTouchEvent(cancelEv)
                            cancelEv.recycle()
                            handleGesture(IslandGestureResult.TAP_TOGGLE)
                            true
                        } else {
                            super.dispatchTouchEvent(ev)
                        }
                    }

                    MotionEvent.ACTION_CANCEL -> {
                        tracking = false
                        interceptedSwipe = false
                        return if (!forExpandedWindow || !isExpanded) true else super.dispatchTouchEvent(ev)
                    }
                }
                return super.dispatchTouchEvent(ev)
            }
        }.apply {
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
    }

    private fun setExpandedSmooth(expand: Boolean) {
        handoffJob?.cancel()
        if (expand) {
            // 先挂出恒定宽展开窗（初始仍绘制紧凑态同坐标），首帧后移除紧凑窗并弹簧展开
            if (expandedWindow == null) {
                isExpanded = false
                attachExpandedWindow()
                handoffJob = scope.launch {
                    delay(16L)
                    removeCompactWindow()
                    isExpanded = true
                }
            } else {
                removeCompactWindow()
                isExpanded = true
            }
        } else {
            // 在恒定宽展开窗内丝滑收缩到紧凑尺寸，落稳后再同坐标挂出恒定宽紧凑窗并卸载展开窗
            isExpanded = false
            handoffJob = scope.launch {
                delay(360L)
                if (isExpanded) return@launch
                attachCompactWindow()
                delay(32L)
                if (!isExpanded) {
                    removeExpandedWindow()
                }
            }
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
                    dismiss()
                }
            }
            IslandGestureResult.SWIPE_DOWN -> {
                if (!isExpanded) {
                    setExpandedSmooth(true)
                    scheduleAutoCollapse()
                }
            }
            IslandGestureResult.SWIPE_DISMISS -> dismiss()
            IslandGestureResult.NONE -> Unit
        }
    }

    private fun computeCompactWindowSize(): Pair<Int, Int> {
        val density = context.resources.displayMetrics.density
        return if (wrapCameraHole) {
            val w = ((maxOf(cutoutPlacement.holeWidthDp + 168, 206) + 20) * density).toInt()
            val h = ((maxOf(cutoutPlacement.holeHeightDp + 6, 32) + 18) * density).toInt()
            w to h
        } else {
            (244f * density).toInt() to (48f * density).toInt()
        }
    }

    private fun computeExpandedWindowSize(): Pair<Int, Int> {
        val density = context.resources.displayMetrics.density
        val h = if (wrapCameraHole) {
            ((cutoutPlacement.expandedTopClearanceDp + 174) * density).toInt()
        } else {
            (182f * density).toInt()
        }
        return (368f * density).toInt() to h
    }

    private fun measureTopY(): Int {
        val density = context.resources.displayMetrics.density
        val userOffsetDp = AppPreferences.getIslandTopOffsetDp(context)

        if (!wrapCameraHole) {
            var statusBarTopPx = 0
            var cutoutSafeTopPx = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    val metrics = windowManager.currentWindowMetrics
                    statusBarTopPx = metrics.windowInsets
                        .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
                    cutoutSafeTopPx = metrics.windowInsets.displayCutout?.safeInsetTop ?: 0
                } catch (_: Exception) {
                }
            }
            if (statusBarTopPx <= 0) {
                val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
                if (resId > 0) statusBarTopPx = context.resources.getDimensionPixelSize(resId)
            }
            return IslandPlacementCalculator.calculateBelowStatusBar(
                statusBarTopPx = statusBarTopPx,
                cutoutSafeTopPx = cutoutSafeTopPx,
                density = density,
                userOffsetDp = userOffsetDp
            ).windowTopY
        }

        val measured = measureCutoutPlacement(density, userOffsetDp)
        cutoutPlacement = measured
        return measured.windowTopY
    }

    private fun measureCutoutPlacement(density: Float, userOffsetDp: Int): CutoutPlacement {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val metrics = windowManager.currentWindowMetrics
                val cutout = metrics.windowInsets.displayCutout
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

    private fun loadAdditionalPendingTasks(primary: IslandTaskCard) {
        scope.launch {
            val extraCards = withContext(Dispatchers.IO) {
                val app = context.applicationContext as TodoApplication
                val now = System.currentTimeMillis()
                val realPending = app.repository.getAllSync()
                    .filter { !it.isCompleted && it.id != primary.id }
                    .take(4)
                    .map { item ->
                        IslandTaskCard(
                            id = item.id,
                            title = item.title,
                            note = item.note,
                            dueLabel = item.dueAtMillis?.let { DateTimeUtil.formatDueLabel(it, now) } ?: "随时处理",
                            isOverdue = DateTimeUtil.isOverdue(item.dueAtMillis, false, now)
                        )
                    }
                if (realPending.isEmpty() && primary.id <= 0L) {
                    listOf(
                        IslandTaskCard(
                            id = -2L,
                            title = "左右滑动切换多条待办（外壳固定不动）",
                            note = if (wrapCameraHole) "当前运行在最高优先级无障碍图层，完美覆盖挖孔" else "开启无障碍顶层置顶即可覆盖前置摄像头挖孔",
                            dueLabel = "今天 20:00",
                            isOverdue = false
                        ),
                        IslandTaskCard(
                            id = -3L,
                            title = "全新苹果风日历与滚轮时间选择器",
                            note = "单页一步设置日期与精确时间",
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

    private fun removeCardOrDismiss(cardId: Long) {
        val remaining = taskCards.filterNot { it.id == cardId }
        if (remaining.isEmpty()) {
            dismiss()
        } else {
            taskCards = remaining
            currentIndex = currentIndex.coerceIn(0, remaining.lastIndex)
            scheduleAutoCollapse()
        }
    }

    private fun scheduleAutoCollapse() {
        autoDismissJob?.cancel()
        if (isPreAlertMode && !isExpanded) return
        autoDismissJob = scope.launch {
            if (isExpanded) {
                delay(15_000L)
                setExpandedSmooth(false)
            }
            if (!isPreAlertMode) {
                delay(45_000L)
                dismiss()
            }
        }
    }

    private fun formatCountdown(dueMillis: Long): String {
        val remainSec = ((dueMillis - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
        return String.format("剩 %02d:%02d", remainSec / 60, remainSec % 60)
    }
}
