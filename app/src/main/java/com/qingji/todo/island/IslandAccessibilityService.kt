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
import com.qingji.todo.data.TodoItem
import com.qingji.todo.lockscreen.LockScreenOverlayController
import com.qingji.todo.lockscreen.LockScreenTriggerCoordinator
import com.qingji.todo.lockscreen.LockScreenWakeService

/**
 * 极简无障碍顶层图层服务：
 * - 零屏幕内容读取（canRetrieveWindowContent=false，不监听任何无障碍事件）
 * - 双重作用（均为 Android 官方 TYPE_ACCESSIBILITY_OVERLAY 最高优先级图层）：
 *   1. 灵动岛绘制在系统状态栏之上并包裹 vivo X300 前置镜头，优先响应点击与滑页；
 *   2. 划掉关闭 App 后仍由系统托管，锁屏亮屏时直接在原生锁屏壁纸与时钟下方悬浮展示苹果风待办小组件，
 *      解锁（ACTION_USER_PRESENT）瞬间毫秒级隐藏。
 */
class IslandAccessibilityService : AccessibilityService(), LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private var controller: DynamicIslandHostController? = null
    private var lockScreenOverlay: LockScreenOverlayController? = null
    private var screenReceiverRegistered = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == Intent.ACTION_USER_PRESENT) {
                lockScreenOverlay?.hide()
                return
            }
            if (action == Intent.ACTION_SCREEN_ON) {
                val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                if (!km.isKeyguardLocked) {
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
            if (!km.isKeyguardLocked) {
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
        // 零监听、零读取屏幕内容
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        unregisterScreenReceiverSafely()
        if (instance === this) instance = null
        controller?.destroy()
        controller = null
        lockScreenOverlay?.destroy()
        lockScreenOverlay = null
        LockScreenWakeService.syncState(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        unregisterScreenReceiverSafely()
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

    private fun unregisterScreenReceiverSafely() {
        if (screenReceiverRegistered) {
            try {
                unregisterReceiver(screenReceiver)
            } catch (_: Exception) {
            }
            screenReceiverRegistered = false
        }
    }

    companion object {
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
    }
}
