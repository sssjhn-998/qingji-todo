package com.qingji.todo.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.qingji.todo.data.RepeatRule
import com.qingji.todo.data.SubTask
import com.qingji.todo.data.TodoCategory
import com.qingji.todo.data.TodoItem
import com.qingji.todo.data.TodoRepository
import com.qingji.todo.reminder.CalendarBatchSyncResult
import com.qingji.todo.util.DateTimeUtil
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class TodoFilter(val label: String, val sectionTitle: String) {
    TODAY("今天", "今天到期"),
    SCHEDULED("计划", "定时计划"),
    ALL("全部", "全部提醒"),
    COMPLETED("已完成", "已完成事项")
}

data class MainUiState(
    val allItems: List<TodoItem> = emptyList(),
    val visibleItems: List<TodoItem> = emptyList(),
    val filter: TodoFilter = TodoFilter.ALL,
    val selectedCategory: TodoCategory? = null,
    val pendingCount: Int = 0,
    val todayPendingCount: Int = 0,
    val scheduledCount: Int = 0,
    val completedCount: Int = 0,
    val overdueCount: Int = 0
)

class MainViewModel(
    private val repository: TodoRepository
) : ViewModel() {

    private val selectedFilter = MutableStateFlow(TodoFilter.ALL)
    private val selectedCategory = MutableStateFlow<TodoCategory?>(null)

    val uiState: StateFlow<MainUiState> = combine(
        repository.todosFlow,
        selectedFilter,
        selectedCategory
    ) { items, filter, category ->
        val now = System.currentTimeMillis()
        val pending = items.filter { !it.isCompleted }
        val completed = items.filter { it.isCompleted }
        val todayPending = pending.filter {
            DateTimeUtil.isDueToday(it.dueAtMillis, now) || DateTimeUtil.isOverdue(it.dueAtMillis, false, now)
        }
        val scheduled = pending.filter { it.dueAtMillis != null }
        val overdue = pending.count { DateTimeUtil.isOverdue(it.dueAtMillis, false, now) }

        val byFilter = when (filter) {
            TodoFilter.TODAY -> todayPending
            TodoFilter.SCHEDULED -> scheduled
            TodoFilter.ALL -> items
            TodoFilter.COMPLETED -> completed
        }
        val visible = if (category == null) {
            byFilter
        } else {
            byFilter.filter { it.category == category.name }
        }

        MainUiState(
            allItems = items,
            visibleItems = visible,
            filter = filter,
            selectedCategory = category,
            pendingCount = pending.size,
            todayPendingCount = todayPending.size,
            scheduledCount = scheduled.size,
            completedCount = completed.size,
            overdueCount = overdue
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MainUiState()
    )

    fun selectFilter(filter: TodoFilter) {
        selectedFilter.value = filter
    }

    fun selectCategory(category: TodoCategory?) {
        selectedCategory.value = category
    }

    fun addTodo(
        title: String,
        note: String,
        dueAtMillis: Long?,
        reminderEnabled: Boolean,
        repeatRule: RepeatRule = RepeatRule.NONE,
        category: TodoCategory = TodoCategory.GENERAL,
        subtasks: List<SubTask> = emptyList(),
        syncToCalendar: Boolean = false,
        systemAlarmAdded: Boolean = false
    ) {
        viewModelScope.launch {
            repository.addTodo(
                title = title,
                note = note,
                dueAtMillis = dueAtMillis,
                reminderEnabled = reminderEnabled,
                repeatRule = repeatRule,
                category = category,
                subtasks = subtasks,
                syncToCalendar = syncToCalendar,
                systemAlarmAdded = systemAlarmAdded
            )
        }
    }

    fun syncAllPendingTodosToCalendar(onDone: (CalendarBatchSyncResult) -> Unit) {
        viewModelScope.launch {
            val result = repository.syncAllPendingTodosToCalendar()
            onDone(result)
        }
    }

    fun updateTodo(item: TodoItem) {
        viewModelScope.launch {
            repository.updateTodo(item)
        }
    }

    fun toggleComplete(id: Long) {
        viewModelScope.launch {
            repository.toggleComplete(id)
        }
    }

    fun postponeOneDay(id: Long, onDone: (Long?) -> Unit) {
        viewModelScope.launch {
            val newDue = repository.postponeOneDay(id)
            onDone(newDue)
        }
    }

    fun deleteTodo(item: TodoItem) {
        viewModelScope.launch {
            repository.deleteTodo(item)
        }
    }

    fun restoreTodo(item: TodoItem) {
        viewModelScope.launch {
            repository.restoreTodo(item)
        }
    }

    fun clearCompleted() {
        viewModelScope.launch {
            repository.clearCompleted()
        }
    }

    fun refreshExternalSurfaces() {
        viewModelScope.launch {
            repository.syncExternalSurfaces()
        }
    }

    class Factory(private val repository: TodoRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repository) as T
        }
    }
}
