package com.qingji.todo.island

import android.accessibilityservice.AccessibilityService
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
import com.qingji.todo.lockscreen.LockScreenTriggerCoordinator
import com.qingji.todo.lockscreen.LockScreenWakeService

/**
 * 极简无障碍顶层图层服务：
 * - 零屏幕内容读取（canRetrieveWindowContent=false，不监听任何无障碍事件）
 * - 唯一作用：使用 Android 官方 TYPE_ACCESSIBILITY_OVERLAY 最高优先级窗口，
 *   让灵动岛绘制在系统状态栏之上并完美贴合 vivo X300 前置摄像头挖孔，且优先响应点击与滑页。
 */
class IslandAccessibilityService : AccessibilityService(), LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private var controller: DynamicIslandHostController? = null
    private var screenReceiverRegistered = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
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
        if (!screenReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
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
        // 无障碍接管后可停止冗余前台守护服务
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

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 零监听、零读取屏幕内容
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        unregisterScreenReceiverSafely()
        if (instance === this) instance = null
        controller?.destroy()
        controller = null
        LockScreenWakeService.syncState(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        unregisterScreenReceiverSafely()
        if (instance === this) instance = null
        controller?.destroy()
        controller = null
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
