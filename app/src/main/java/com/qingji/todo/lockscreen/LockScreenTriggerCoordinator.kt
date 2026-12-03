package com.qingji.todo.lockscreen

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.qingji.todo.TodoApplication
import com.qingji.todo.data.AppPreferences
import com.qingji.todo.island.IslandAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 锁屏小组件统一触发协调器：
 * - 优先路径（100% 稳定抗划杀）：若无障碍顶层服务在线，直接使用 TYPE_ACCESSIBILITY_OVERLAY
 *   将苹果风小组件浮现在原生锁屏界面之上（无需 startActivity，OriginOS 无法拦截）；
 * - 兜底路径：未开启无障碍时，同步刷新系统锁屏通知卡片 + 尝试拉起 LockScreenWidgetActivity。
 */
object LockScreenTriggerCoordinator {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var lastTriggerAtMs: Long = 0L

    @Volatile
    private var lastTriggerAction: String = ""

    fun onScreenEvent(context: Context, action: String) {
        if (action != Intent.ACTION_SCREEN_OFF && action != Intent.ACTION_SCREEN_ON) return
        val appContext = context.applicationContext
        if (!AppPreferences.isLockScreenTodoEnabled(appContext)) {
            IslandAccessibilityService.instance?.hideLockScreenWidget()
            return
        }

        val now = System.currentTimeMillis()
        if (action == lastTriggerAction && now - lastTriggerAtMs < 400L) return
        lastTriggerAction = action
        lastTriggerAtMs = now

        scope.launch {
            try {
                val app = appContext as TodoApplication
                val allItems = app.repository.getAllSync()
                val pending = allItems.filter { !it.isCompleted }

                val acc = IslandAccessibilityService.instance
                if (pending.isEmpty()) {
                    acc?.hideLockScreenWidget()
                    LockScreenTodoManager.cancel(appContext)
                    return@launch
                }

                // 1. 优先使用无障碍顶层液态毛玻璃锁屏小组件（并清理冗余锁屏通知条，避免锁屏出现重复「1个通知」）
                if (acc != null) {
                    LockScreenTodoManager.cancel(appContext)
                    if (action == Intent.ACTION_SCREEN_ON) {
                        val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                        if (LockScreenVisibilityGuard.shouldHide(
                                isKeyguardLocked = km.isKeyguardLocked,
                                isDeviceSecure = km.isDeviceSecure,
                                isDeviceLocked = km.isDeviceLocked
                            )
                        ) {
                            acc.hideLockScreenWidget()
                            return@launch
                        }
                    }
                    val isScreenOff = (action == Intent.ACTION_SCREEN_OFF)
                    acc.showLockScreenWidget(pending, forceEvenIfUnlocked = isScreenOff)
                    return@launch
                }

                // 2. 未开启无障碍时的兜底方案：系统锁屏通知卡片 + LockScreenWidgetActivity
                LockScreenTodoManager.refresh(appContext, allItems, forceRepush = false)
                if (!Settings.canDrawOverlays(appContext)) return@launch
                if (action == Intent.ACTION_SCREEN_ON) {
                    val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                    if (!km.isKeyguardLocked) return@launch
                }
                appContext.startActivity(
                    LockScreenWidgetActivity.createIntent(appContext, previewMode = false)
                )
            } catch (_: Exception) {
            }
        }
    }
}

/**
 * 划掉最近任务后由 AlarmManager 触发的轻量复活接收器
 */
class LockScreenReviveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val appContext = context.applicationContext
        if (!AppPreferences.isLockScreenTodoEnabled(appContext)) return
        LockScreenWakeService.syncState(appContext)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = appContext as TodoApplication
                LockScreenTodoManager.refresh(appContext, app.repository.getAllSync(), forceRepush = false)
            } catch (_: Exception) {
            }
        }
    }
}
