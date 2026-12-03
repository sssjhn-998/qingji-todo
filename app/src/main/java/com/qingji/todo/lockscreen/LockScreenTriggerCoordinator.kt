package com.qingji.todo.lockscreen

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.qingji.todo.TodoApplication
import com.qingji.todo.data.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 锁屏小组件统一触发协调器（防重入去抖）：
 * - 同时由 IslandAccessibilityService（系统级常驻，划掉 App 后依然存活）
 *   与 LockScreenWakeService（常规后台守护）调用；
 * - 800ms 内防重入，确保熄屏/亮屏只干净拉起一次 LockScreenWidgetActivity。
 */
object LockScreenTriggerCoordinator {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var lastTriggerAtMs: Long = 0L

    fun onScreenEvent(context: Context, action: String) {
        if (action != Intent.ACTION_SCREEN_OFF && action != Intent.ACTION_SCREEN_ON) return
        val appContext = context.applicationContext
        if (!AppPreferences.isLockScreenTodoEnabled(appContext)) return

        val now = System.currentTimeMillis()
        if (now - lastTriggerAtMs < 800L) return
        lastTriggerAtMs = now

        scope.launch {
            try {
                val app = appContext as TodoApplication
                val allItems = app.repository.getAllSync()
                val pending = allItems.filter { !it.isCompleted }

                // 同步刷新系统锁屏通知卡片（双保险）
                LockScreenTodoManager.refresh(appContext, allItems, forceRepush = false)

                if (pending.isEmpty()) return@launch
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
