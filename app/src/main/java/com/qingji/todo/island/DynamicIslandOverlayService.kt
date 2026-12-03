package com.qingji.todo.island

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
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

data class IslandPlacement(
    val windowTopY: Int,
    val safeTopPx: Int
)

/**
 * 状态栏安全区下方定位计算器（纯函数，可 100% 单元测试验证）：
 * Android 12-16 / vivo OriginOS 5-6 上，TYPE_APPLICATION_OVERLAY 永远绘制在系统状态栏图层下方，
 * 且系统状态栏会截获状态栏区域内的所有触控事件。
 * 因此灵动岛必须精准定位在 max(statusBarTop, cutoutSafeTop) + 4dp 处：
 * 1. 紧凑态与展开态均 100% 不被状态栏遮挡，也不撞击前置镜头；
 * 2. 100% 脱离状态栏触控截获区，无论反复缩小/放大多少次都立刻响应。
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

/**
 * 原生手势分类器（纯函数，可 100% 单元测试验证）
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
 * 桌面顶部苹果/OriginOS风格灵动岛服务（v1.4.6 状态栏下方防遮挡 + 无限次开合版）：
 * 1. 自动读取系统状态栏高度与 DisplayCutout 安全区，默认悬浮在状态栏正下方 4dp，彻底避免被状态栏遮挡和吞触控；
 * 2. 原生 FrameLayout.dispatchTouchEvent 统一处理点击与滑页，WindowManager 标志全程恒定且 params.x 永远为 0。
 */
class DynamicIslandOverlayService : Service(), LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var rootContainer: FrameLayout? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var autoDismissJob: Job? = null
    private var shrinkWindowJob: Job? = null

    private var taskCards by mutableStateOf<List<IslandTaskCard>>(emptyList())
    private var currentIndex by mutableIntStateOf(0)
    private var slideDirection by mutableIntStateOf(1)
    private var isExpanded by mutableStateOf(false)
    private var isPreAlertMode by mutableStateOf(false)
    private var primaryDueMillis by mutableLongStateOf(0L)
    private var placement by mutableStateOf(IslandPlacement(windowTopY = 132, safeTopPx = 120))

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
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
        val title = intent?.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: "有一项待办已到期"
        val note = intent?.getStringExtra(EXTRA_NOTE).orEmpty()
        val dueMillis = intent?.getLongExtra(EXTRA_DUE_MILLIS, System.currentTimeMillis()) ?: System.currentTimeMillis()
        val preAlert = intent?.getBooleanExtra(EXTRA_IS_PRE_ALERT, false) ?: false

        val now = System.currentTimeMillis()
        val dueLabel = DateTimeUtil.formatDueLabel(dueMillis, now)
        val overdue = !preAlert && DateTimeUtil.isOverdue(dueMillis, false, now)

        val primaryCard = IslandTaskCard(
            id = todoId,
            title = title,
            note = note,
            dueLabel = dueLabel,
            isOverdue = overdue,
            isPreAlert = preAlert,
            countdownText = if (preAlert) formatCountdown(dueMillis) else null
        )

        isPreAlertMode = preAlert
        primaryDueMillis = dueMillis
        taskCards = listOf(primaryCard)
        currentIndex = 0
        slideDirection = 1

        promoteForeground(title)
        showOrUpdateOverlay(initiallyExpanded = !preAlert)
        loadAdditionalPendingTasks(primaryCard)
        scheduleAutoCollapse()

        return START_NOT_STICKY
    }

    private fun loadAdditionalPendingTasks(primary: IslandTaskCard) {
        serviceScope.launch {
            val extraCards = withContext(Dispatchers.IO) {
                val app = application as TodoApplication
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
                            note = "点击胶囊可任意次数展开与收起",
                            dueLabel = "今天 20:00",
                            isOverdue = false
                        ),
                        IslandTaskCard(
                            id = -3L,
                            title = "锁屏支持苹果风小组件直接勾选",
                            note = "按电源键亮屏即可查看今日待办",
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

    private fun measureIslandPlacement(): IslandPlacement {
        val density = resources.displayMetrics.density
        val userOffsetDp = AppPreferences.getIslandTopOffsetDp(this)
        var statusBarTopPx = 0
        var cutoutSafeTopPx = 0

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val metrics = windowManager?.currentWindowMetrics
                statusBarTopPx = metrics?.windowInsets
                    ?.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars())?.top ?: 0
                cutoutSafeTopPx = metrics?.windowInsets?.displayCutout?.safeInsetTop ?: 0
            } catch (_: Exception) {
            }
        }

        if (statusBarTopPx <= 0) {
            val resId = resources.getIdentifier("status_bar_height", "dimen", "android")
            if (resId > 0) {
                statusBarTopPx = resources.getDimensionPixelSize(resId)
            }
        }

        return IslandPlacementCalculator.calculateBelowStatusBar(
            statusBarTopPx = statusBarTopPx,
            cutoutSafeTopPx = cutoutSafeTopPx,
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
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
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
            WindowManager.LayoutParams.MATCH_PARENT to (182f * density).toInt()
        } else {
            (248f * density).toInt() to (48f * density).toInt()
        }
    }

    private fun constantWindowFlags(): Int {
        return WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
    }

    private fun showOrUpdateOverlay(initiallyExpanded: Boolean) {
        val measured = measureIslandPlacement()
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

        // 原生 Android 级别手势分发器：位于状态栏安全区下方，任意次数开合与滑页均 100% 灵敏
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
                        if (!isExpanded) return true
                        super.dispatchTouchEvent(ev)
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        if (!tracking) return super.dispatchTouchEvent(ev)
                        val dx = ev.rawX - downRawX
                        val dy = ev.rawY - downRawY
                        if (!isExpanded) return true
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

                        // 展开态点击：精确区分右上角 × / 底部按钮行 vs 正文空白区（点正文直接收起）
                        val cardRightX = (width / 2f) + 176f * density
                        val hitCloseArea = downLocalX in (cardRightX - 54f * density)..(cardRightX + 4f * density) &&
                            downLocalY in 0f..(50f * density)
                        val hitBottomButtons = downLocalY > 94f * density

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
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_SECRET
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "qingji_dynamic_island_overlay"
        private const val FOREGROUND_NOTIF_ID = 9001
        private const val ACTION_DISMISS = "com.qingji.todo.ACTION_ISLAND_DISMISS"
        private const val EXTRA_TODO_ID = "extra_todo_id"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_NOTE = "extra_note"
        private const val EXTRA_DUE_MILLIS = "extra_due_millis"
        private const val EXTRA_IS_PRE_ALERT = "extra_is_pre_alert"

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
                putExtra(EXTRA_TODO_ID, if (isDemo) -1L else todoId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_NOTE, note)
                putExtra(EXTRA_DUE_MILLIS, dueMillis)
                putExtra(EXTRA_IS_PRE_ALERT, isPreAlert)
            }
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun dismiss(context: Context) {
            try {
                context.startService(
                    Intent(context, DynamicIslandOverlayService::class.java).apply {
                        action = ACTION_DISMISS
                    }
                )
            } catch (_: Exception) {
            }
        }
    }
}
