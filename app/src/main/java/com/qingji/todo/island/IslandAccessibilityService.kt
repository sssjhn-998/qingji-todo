package com.qingji.todo.island

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import com.qingji.todo.data.AppPreferences
import com.qingji.todo.data.TodoItem
import com.qingji.todo.lockscreen.LockScreenOverlayController
import com.qingji.todo.lockscreen.LockScreenTriggerCoordinator
import com.qingji.todo.lockscreen.LockScreenVisibilityGuard
import com.qingji.todo.lockscreen.LockScreenWakeService

/**
 * 独立轻量进程（:island）的无障碍顶层图层服务：
 * - 与主界面进程完全隔离：从最近任务划掉关闭轻记待办时，独立守护进程不被误杀，锁屏小组件持续有效；
 * - 零屏幕内容读取（canRetrieveWindowContent=false），仅监听窗口包名切换（TYPE_WINDOW_STATE_CHANGED），
 *   一旦指纹/人脸解锁进入桌面（非 SystemUI 窗口），0ms 同步隐藏锁屏小组件，彻底告别桌面残留；
 * - 通过应用内跨进程广播接收主进程/闹钟的灵动岛展示与配置同步指令。
 */
class IslandAccessibilityService : AccessibilityService(), LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private var controller: DynamicIslandHostController? = null
    private var lockScreenOverlay: LockScreenOverlayController? = null
    private var screenReceiverRegistered = false
    private var ipcReceiverRegistered = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == Intent.ACTION_USER_PRESENT) {
                lockScreenOverlay?.hide()
                return
            }
            if (action == Intent.ACTION_SCREEN_ON) {
                val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                if (LockScreenVisibilityGuard.shouldHide(
                        isKeyguardLocked = km.isKeyguardLocked,
                        isDeviceSecure = km.isDeviceSecure,
                        isDeviceLocked = km.isDeviceLocked
                    )
                ) {
                    lockScreenOverlay?.hide()
                    return
                }
                lockScreenOverlay?.onScreenTurnedOn()
            } else if (action == Intent.ACTION_SCREEN_OFF) {
                lockScreenOverlay?.onScreenTurnedOff()
            }
            LockScreenTriggerCoordinator.onScreenEvent(this@IslandAccessibilityService, action)
        }
    }

    private val ipcReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_IPC_SHOW_ISLAND -> {
                    val todoId = intent.getLongExtra(EXTRA_TODO_ID, -1L)
                    val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
                    val note = intent.getStringExtra(EXTRA_NOTE).orEmpty()
                    val dueMillis = intent.getLongExtra(EXTRA_DUE_MILLIS, System.currentTimeMillis())
                    val isPreAlert = intent.getBooleanExtra(EXTRA_IS_PRE_ALERT, false)
                    if (intent.hasExtra(EXTRA_TOP_OFFSET_DP)) {
                        AppPreferences.setIslandTopOffsetDp(
                            this@IslandAccessibilityService,
                            intent.getIntExtra(EXTRA_TOP_OFFSET_DP, 0)
                        )
                    }
                    showTask(todoId, title, note, dueMillis, isPreAlert)
                }

                ACTION_IPC_DISMISS_ISLAND -> {
                    dismissIsland()
                }

                ACTION_IPC_SYNC_CONFIG -> {
                    if (intent.hasExtra(EXTRA_LOCK_SCREEN_ENABLED)) {
                        val enabled = intent.getBooleanExtra(EXTRA_LOCK_SCREEN_ENABLED, true)
                        AppPreferences.setLockScreenTodoEnabled(this@IslandAccessibilityService, enabled)
                        if (!enabled) {
                            hideLockScreenWidget()
                        }
                    }
                    if (intent.hasExtra(EXTRA_TOP_OFFSET_DP)) {
                        AppPreferences.setIslandTopOffsetDp(
                            this@IslandAccessibilityService,
                            intent.getIntExtra(EXTRA_TOP_OFFSET_DP, 0)
                        )
                    }
                }
            }
        }
    }

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        controller = DynamicIslandHostController(
            context = this,
            windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            wrapCameraHole = true,
            lifecycleOwner = this,
            savedStateOwner = this
        )
        lockScreenOverlay = LockScreenOverlayController(
            context = this,
            lifecycleOwner = this,
            savedStateOwner = this
        )
        if (!screenReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            ContextCompat.registerReceiver(
                this,
                screenReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            screenReceiverRegistered = true
        }
        if (!ipcReceiverRegistered) {
            val ipcFilter = IntentFilter().apply {
                addAction(ACTION_IPC_SHOW_ISLAND)
                addAction(ACTION_IPC_DISMISS_ISLAND)
                addAction(ACTION_IPC_SYNC_CONFIG)
            }
            ContextCompat.registerReceiver(
                this,
                ipcReceiver,
                ipcFilter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            ipcReceiverRegistered = true
        }
        instance = this
        LockScreenWakeService.syncState(this)
    }

    fun showTask(
        todoId: Long,
        title: String,
        note: String,
        dueMillis: Long,
        isPreAlert: Boolean
    ) {
        controller?.showTask(
            todoId = todoId,
            title = title,
            note = note,
            dueMillis = dueMillis,
            isPreAlert = isPreAlert
        )
    }

    fun dismissIsland() {
        controller?.dismiss()
    }

    fun showLockScreenWidget(pendingItems: List<TodoItem>, forceEvenIfUnlocked: Boolean = false) {
        if (!forceEvenIfUnlocked) {
            val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            if (LockScreenVisibilityGuard.shouldHide(
                    isKeyguardLocked = km.isKeyguardLocked,
                    isDeviceSecure = km.isDeviceSecure,
                    isDeviceLocked = km.isDeviceLocked
                )
            ) {
                lockScreenOverlay?.hide()
                return
            }
        }
        lockScreenOverlay?.show(pendingItems)
    }

    fun hideLockScreenWidget() {
        lockScreenOverlay?.hide()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 仅检查顶级窗口切换包名，绝不读取任何界面文本或视图树：
        // 一旦离开 SystemUI 锁屏进入桌面（如 com.bbk.launcher2）或任意应用，0ms 同步隐藏锁屏小组件
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString()
            if (!pkg.isNullOrBlank() && pkg != "com.android.systemui" && pkg != packageName) {
                lockScreenOverlay?.hide()
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        unregisterReceiversSafely()
        if (instance === this) instance = null
        controller?.destroy()
        controller = null
        lockScreenOverlay?.destroy()
        lockScreenOverlay = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        unregisterReceiversSafely()
        if (instance === this) instance = null
        controller?.destroy()
        controller = null
        lockScreenOverlay?.destroy()
        lockScreenOverlay = null
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }

    private fun unregisterReceiversSafely() {
        if (screenReceiverRegistered) {
            try {
                unregisterReceiver(screenReceiver)
            } catch (_: Exception) {
            }
            screenReceiverRegistered = false
        }
        if (ipcReceiverRegistered) {
            try {
                unregisterReceiver(ipcReceiver)
            } catch (_: Exception) {
            }
            ipcReceiverRegistered = false
        }
    }

    companion object {
        private const val ACTION_IPC_SHOW_ISLAND = "com.qingji.todo.IPC_SHOW_ISLAND"
        private const val ACTION_IPC_DISMISS_ISLAND = "com.qingji.todo.IPC_DISMISS_ISLAND"
        private const val ACTION_IPC_SYNC_CONFIG = "com.qingji.todo.IPC_SYNC_CONFIG"
        private const val EXTRA_TODO_ID = "extra_todo_id"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_NOTE = "extra_note"
        private const val EXTRA_DUE_MILLIS = "extra_due_millis"
        private const val EXTRA_IS_PRE_ALERT = "extra_is_pre_alert"
        private const val EXTRA_TOP_OFFSET_DP = "extra_top_offset_dp"
        private const val EXTRA_LOCK_SCREEN_ENABLED = "extra_lock_screen_enabled"

        @Volatile
        var instance: IslandAccessibilityService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            if (instance != null) return true
            return try {
                val enabled = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ) ?: return false
                val target = ComponentName(context, IslandAccessibilityService::class.java).flattenToString()
                val shortTarget = ComponentName(context, IslandAccessibilityService::class.java).flattenToShortString()
                enabled.split(':').any { it.equals(target, ignoreCase = true) || it.equals(shortTarget, ignoreCase = true) }
            } catch (_: Exception) {
                false
            }
        }

        fun dispatchShowTask(
            context: Context,
            todoId: Long,
            title: String,
            note: String,
            dueMillis: Long,
            isPreAlert: Boolean
        ) {
            val local = instance
            if (local != null) {
                local.showTask(todoId, title, note, dueMillis, isPreAlert)
                return
            }
            val intent = Intent(ACTION_IPC_SHOW_ISLAND).apply {
                setPackage(context.packageName)
                putExtra(EXTRA_TODO_ID, todoId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_NOTE, note)
                putExtra(EXTRA_DUE_MILLIS, dueMillis)
                putExtra(EXTRA_IS_PRE_ALERT, isPreAlert)
                putExtra(EXTRA_TOP_OFFSET_DP, AppPreferences.getIslandTopOffsetDp(context))
            }
            context.sendBroadcast(intent)
        }

        fun dispatchDismiss(context: Context) {
            val local = instance
            if (local != null) {
                local.dismissIsland()
                return
            }
            context.sendBroadcast(Intent(ACTION_IPC_DISMISS_ISLAND).setPackage(context.packageName))
        }

        fun dispatchSyncConfig(
            context: Context,
            lockScreenEnabled: Boolean? = null,
            topOffsetDp: Int? = null
        ) {
            val intent = Intent(ACTION_IPC_SYNC_CONFIG).apply {
                setPackage(context.packageName)
                if (lockScreenEnabled != null) putExtra(EXTRA_LOCK_SCREEN_ENABLED, lockScreenEnabled)
                if (topOffsetDp != null) putExtra(EXTRA_TOP_OFFSET_DP, topOffsetDp)
            }
            context.sendBroadcast(intent)
        }
    }
}
