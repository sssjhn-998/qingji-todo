package com.qingji.todo.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import com.qingji.todo.TodoApplication
import com.qingji.todo.data.AppPreferences

object TodoWidgetActionKeys {
    val TodoId = ActionParameters.Key<Long>("todo_id")
    val CategoryFilter = ActionParameters.Key<String>("category_filter")
}

class ToggleTodoAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val todoId = parameters[TodoWidgetActionKeys.TodoId] ?: return
        val app = context.applicationContext as TodoApplication
        app.repository.toggleComplete(todoId)
    }
}

class SwitchWidgetCategoryAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val filter = parameters[TodoWidgetActionKeys.CategoryFilter] ?: "ALL"
        AppPreferences.setWidgetCategoryFilter(context, filter)
        WidgetUpdater.refreshAll(context)
    }
}
