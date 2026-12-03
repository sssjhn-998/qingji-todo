package com.qingji.todo.widget

import android.content.Context
import androidx.glance.appwidget.updateAll

object WidgetUpdater {
    suspend fun refreshAll(context: Context) {
        try {
            TodoWidget().updateAll(context.applicationContext)
        } catch (_: Exception) {
            // 如果桌面暂未添加任何小组件，安全忽略
        }
    }
}
