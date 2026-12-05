package com.qingji.todo.widget

import android.content.Context
import androidx.glance.appwidget.updateAll

object WidgetUpdater {
    suspend fun refreshAll(context: Context) {
        val appContext = context.applicationContext
        try {
            TodoWidget().updateAll(appContext)
        } catch (_: Exception) {
            // 如果桌面暂未添加 4×2 小组件，安全忽略
        }
        try {
            TodoWidgetLarge().updateAll(appContext)
        } catch (_: Exception) {
            // 如果桌面暂未添加 4×4 小组件，安全忽略
        }
    }
}
