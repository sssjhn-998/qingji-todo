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
import com.qingji.todo.reminder.CalendarSyncOutcome
import com.qingji.todo.util.DateTaskMarker
import com.qingji.todo.util.DateTimeUtil
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class TodoFilter(val label: String, val sectionTitle: String) {
    TODAY("今天", "今天日程"),
    SCHEDULED("计划", "定时计划"),
    ALL("全部", "全部提醒"),
    COMPLETED("已完成", "已完成事项")
}

data class MainUiState(
    val allItems: List<TodoItem> = emptyList(),
    val visibleItems: List<TodoItem> = emptyList(),
    val priorOverdueItems: List<TodoItem> = emptyList(),
    val filter: TodoFilter = TodoFilter.ALL,
    val selectedCategory: TodoCategory? = null,
    val selectedDate: LocalDate? = null,
    val dateMarkers: Map<LocalDate, DateTaskMarker> = emptyMap(),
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
    private val selectedDate = MutableStateFlow<LocalDate?>(null)

    val uiState: StateFlow<MainUiState> = combine(
        repository.todosFlow,
        selectedFilter,
        selectedCategory,
        selectedDate
    ) { items, filter, category, date ->
        val now = System.currentTimeMillis()
        val pending = items.filter { !it.isCompleted }
        val completed = items.filter { it.isCompleted }
        val todayPending = pending.filter {
            DateTimeUtil.isDueToday(it.dueAtMillis, now) || DateTimeUtil.isOverdue(it.dueAtMillis, false, now)
        }
        val scheduled = pending.filter { it.dueAtMillis != null }
        val overdue = pending.count { DateTimeUtil.isOverdue(it.dueAtMillis, false, now) }

        val categoryFiltered = if (category == null) {
            items
        } else {
            items.filter { it.category == category.name }
        }
        val markers = DateTimeUtil.buildDateTaskMarkers(categoryFiltered, now)

        val (priorOverdue, visible) = if (date != null) {
            val baseForDate = if (filter == TodoFilter.SCHEDULED) {
                categoryFiltered.filter { !it.isCompleted }
            } else {
                categoryFiltered
            }
            DateTimeUtil.filterItemsForDate(
                items = baseForDate,
                targetDate = date,
                includePriorOverdueOnToday = true,
                nowMillis = now
            )
        } else {
            val byFilter = when (filter) {
                TodoFilter.TODAY -> todayPending
                TodoFilter.SCHEDULED -> scheduled
                TodoFilter.ALL -> items
                TodoFilter.COMPLETED -> completed
            }
            val visibleByCat = if (category == null) {
                byFilter
            } else {
                byFilter.filter { it.category == category.name }
            }
            emptyList<TodoItem>() to visibleByCat
        }

        MainUiState(
            allItems = items,
            visibleItems = visible,
            priorOverdueItems = priorOverdue,
            filter = filter,
            selectedCategory = category,
            selectedDate = date,
            dateMarkers = markers,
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
        selectedDate.value = if (filter == TodoFilter.TODAY) LocalDate.now() else null
    }

    fun selectCategory(category: TodoCategory?) {
        selectedCategory.value = category
    }

    fun selectDate(date: LocalDate?) {
        selectedDate.value = date
        if (date != null) {
            val today = LocalDate.now()
            selectedFilter.value = if (date == today) TodoFilter.TODAY else TodoFilter.ALL
        } else if (selectedFilter.value == TodoFilter.TODAY) {
            selectedFilter.value = TodoFilter.ALL
        }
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
        systemAlarmAdded: Boolean = false,
        imagePaths: List<String> = emptyList(),
        onCalendarResult: ((CalendarSyncOutcome) -> Unit)? = null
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
                systemAlarmAdded = systemAlarmAdded,
                imagePaths = imagePaths,
                onCalendarResult = onCalendarResult
            )
        }
    }

    fun updateTodo(
        item: TodoItem,
        onCalendarResult: ((CalendarSyncOutcome) -> Unit)? = null
    ) {
        viewModelScope.launch {
            repository.updateTodo(item, onCalendarResult = onCalendarResult)
        }
    }

    fun syncAllPendingTodosToCalendar(onDone: (CalendarBatchSyncResult) -> Unit) {
        viewModelScope.launch {
            val result = repository.syncAllPendingTodosToCalendar()
            onDone(result)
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
