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

/**
 * 挖孔几何测量结果（纯数学可单测）
 */
data class CutoutPlacement(
    val windowTopY: Int,
    val holeWidthDp: Int,
    val holeHeightDp: Int,
    val expandedTopClearanceDp: Int
)

object CutoutGeometryCalculator {
    /**
     * 根据系统摄像头物理边界（优先 cutoutPath 紧致外接框，其次 boundingRectTop 底部估算）计算灵动岛精确坐标：
     * - 紧凑态胶囊垂直中心与摄像头物理圆心严格对齐
     * - 展开态顶部纯黑避让高度保证内容完全位于摄像头物理底边之下
     */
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
 * 120Hz 原生挖孔贴合版灵动岛悬浮服务（v1.4.4）：
 * - 使用 Android 12+ DisplayCutout.cutoutPath 精准获取前置镜头紧致物理边界
 * - 展开时启用 FLAG_WATCH_OUTSIDE_TOUCH，点击屏幕外部自动平滑收起为紧凑胶囊
 * - 修复多次展开/收起状态同步与窗口触控区尺寸问题，保证随时可点开、随时可收起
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
    private var primaryDueMillis by mutableLongStateOf(0L)
    private var isPreAlertMode by mutableStateOf(false)
    private var isExpanded by mutableStateOf(false)
    private var placement by mutableStateOf(CutoutPlacement(windowTopY = 24, holeWidthDp = 26, holeHeightDp = 24, expandedTopClearanceDp = 34))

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
                            title = "左右滑动可原地切换待办",
                            note = "点击胶囊可随时展开或收起，上滑关闭",
                            dueLabel = "今天 20:00",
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
                    // 优先使用 Android 12+ cutoutPath 获取前置镜头物理圆孔的紧致边界（不再从 y=0 误算中心）
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val path = cutout.cutoutPath
                        if (path != null && !path.isEmpty) {
                            val bounds = RectF()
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

                    // 兜底：若系统未返回 cutoutPath，挖孔通常位于 boundingRectTop 的偏底部（直径约 22dp）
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
            val h = ((placement.expandedTopClearanceDp + 188) * density).toInt()
            WindowManager.LayoutParams.MATCH_PARENT to h
        } else {
            val compactW = ((maxOf(placement.holeWidthDp + 162, 204) + 24) * density).toInt()
            val compactH = ((maxOf(placement.holeHeightDp + 6, 32) + 20) * density).toInt()
            compactW to compactH
        }
    }

    private fun computeWindowFlags(expanded: Boolean): Int {
        val base = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        return if (expanded) {
            base or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        } else {
            base
        }
    }

    private fun showOrUpdateOverlay(initiallyExpanded: Boolean) {
        val measured = measureCutoutPlacement()
        placement = measured

        if (rootContainer != null) {
            windowParams?.let { params ->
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
                        cutoutHoleWidthDp = placement.holeWidthDp.dp,
                        cutoutHoleHeightDp = placement.holeHeightDp.dp,
                        cutoutClearanceTopDp = placement.expandedTopClearanceDp.dp,
                        onToggleExpand = {
                            setExpandedSmooth(!isExpanded)
                            scheduleAutoCollapse()
                        },
                        onSelectIndex = { newIdx ->
                            currentIndex = newIdx
                            scheduleAutoCollapse()
                        },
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

        // 外层容器监听点击屏幕外部（ACTION_OUTSIDE）自动收起展开态灵动岛
        val container = object : FrameLayout(this) {
            override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
                if (ev?.action == MotionEvent.ACTION_OUTSIDE && isExpanded) {
                    setExpandedSmooth(false)
                    scheduleAutoCollapse()
                    return false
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
            computeWindowFlags(initiallyExpanded),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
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

    private fun setExpandedSmooth(expand: Boolean) {
        shrinkWindowJob?.cancel()
        val view = rootContainer ?: return
        val params = windowParams ?: return

        if (expand) {
            val (w, h) = computeWindowSize(true)
            params.width = w
            params.height = h
            params.flags = computeWindowFlags(true)
            try {
                windowManager?.updateViewLayout(view, params)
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
                p.width = w
                p.height = h
                p.flags = computeWindowFlags(false)
                try {
                    windowManager?.updateViewLayout(v, p)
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
                delay(12_000L)
                setExpandedSmooth(false)
            }
            if (!isPreAlertMode) {
                delay(40_000L)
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
