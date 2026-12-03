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
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
 * 120Hz 原生挖孔贴合版灵动岛悬浮服务：
 * - 自动读取 DisplayCutout 精确对齐 vivo X300 顶部挖孔中心
 * - 展开/收起采用单次窗口尺寸切换 + 内部纯 Compose 弹簧插值，杜绝逐帧重分配卡顿
 * - 自动载入待办列表，支持在灵动岛内左右滑动切换多条待办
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
    private var overlayView: ComposeView? = null
    private var windowParams: WindowManager.LayoutParams? = null

    private var taskCards by mutableStateOf<List<IslandTaskCard>>(emptyList())
    private var currentIndex by mutableIntStateOf(0)
    private var primaryDueMillis by mutableLongStateOf(0L)
    private var isPreAlertMode by mutableStateOf(false)
    private var isExpanded by mutableStateOf(false)
    private var cutoutWidthDp by mutableIntStateOf(28)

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

        // 先显示紧凑胶囊或展开态，同时异步加载其余待办支持左右滑动切换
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
                            title = "左右滑动可切换下一条待办",
                            note = "轻触胶囊收起，上滑关闭灵动岛",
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

    private fun computeCutoutMetrics(): Pair<Int, Int> {
        val density = resources.displayMetrics.density
        val userOffsetPx = (AppPreferences.getIslandTopOffsetDp(this) * density).toInt()
        val pillHeightPx = (32f * density).toInt()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val metrics = windowManager?.currentWindowMetrics
                val cutout = metrics?.windowInsets?.displayCutout
                val rect = cutout?.boundingRectTop
                if (rect != null && rect.height() > 0) {
                    val holeWidthDp = (rect.width() / density).toInt().coerceIn(22, 46)
                    val holeCenterY = (rect.top + rect.bottom) / 2
                    val alignedTopY = (holeCenterY - pillHeightPx / 2 + userOffsetPx).coerceAtLeast(0)
                    return alignedTopY to holeWidthDp
                }
                val statusTop = metrics?.windowInsets?.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars())?.top ?: 0
                if (statusTop > 0) {
                    val alignedTopY = ((statusTop - pillHeightPx) / 2 + userOffsetPx).coerceAtLeast(0)
                    return alignedTopY to 28
                }
            } catch (_: Exception) {
            }
        }
        return ((10f * density).toInt() + userOffsetPx).coerceAtLeast(0) to 28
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

    private fun showOrUpdateOverlay(initiallyExpanded: Boolean) {
        val (topY, holeW) = computeCutoutMetrics()
        cutoutWidthDp = holeW

        if (overlayView != null) {
            setExpandedSmooth(initiallyExpanded)
            return
        }

        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        val density = resources.displayMetrics.density
        val initialW = if (initiallyExpanded) WindowManager.LayoutParams.MATCH_PARENT else (224 * density).toInt()
        val initialH = if (initiallyExpanded) (200 * density).toInt() else (46 * density).toInt()

        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@DynamicIslandOverlayService)
            setViewTreeSavedStateRegistryOwner(this@DynamicIslandOverlayService)
            setContent {
                // 临期倒计时每秒更新第一张卡片剩余时间，归零自动平滑展开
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    DynamicIslandCapsule(
                        tasks = taskCards,
                        currentIndex = currentIndex,
                        expanded = isExpanded,
                        cutoutHoleWidthDp = cutoutWidthDp.dp,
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

        val params = WindowManager.LayoutParams(
            initialW,
            initialH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = topY
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        try {
            windowManager?.addView(composeView, params)
            overlayView = composeView
            windowParams = params
            // 从紧凑胶囊丝滑弹开到展开态（保证入场 120Hz 弹性动画！）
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

    /**
     * 无卡顿窗口缩放：
     * - 展开时先一次性放大透明宿主窗口，再由 Compose 以 120Hz 弹簧展开卡片
     * - 收起时先由 Compose 弹簧收回胶囊，300ms 动画落定后再缩小宿主窗口释放状态栏触控区
     */
    private fun setExpandedSmooth(expand: Boolean) {
        shrinkWindowJob?.cancel()
        val view = overlayView ?: return
        val params = windowParams ?: return
        val density = resources.displayMetrics.density

        if (expand) {
            params.width = WindowManager.LayoutParams.MATCH_PARENT
            params.height = (200 * density).toInt()
            try {
                windowManager?.updateViewLayout(view, params)
            } catch (_: Exception) {
            }
            isExpanded = true
        } else {
            isExpanded = false
            shrinkWindowJob = serviceScope.launch {
                delay(320L)
                val v = overlayView ?: return@launch
                val p = windowParams ?: return@launch
                p.width = (224 * density).toInt()
                p.height = (46 * density).toInt()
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
                delay(35_000L)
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
        overlayView?.let { view ->
            try {
                windowManager?.removeViewImmediate(view)
            } catch (_: Exception) {
            }
        }
        overlayView = null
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
        overlayView?.let { view ->
            try {
                windowManager?.removeViewImmediate(view)
            } catch (_: Exception) {
            }
        }
        overlayView = null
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
