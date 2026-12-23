package de.letheapp.nocturn.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.letheapp.nocturn.data.db.TaskEntity
import de.letheapp.nocturn.data.db.TaskListEntity
import de.letheapp.nocturn.data.repository.CalendarRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** Die vier Smart Lists der Aufgaben-Übersicht, angelehnt an Google Tasks/TickTick/Todoist. */
enum class TaskSmartList {
    HEUTE,
    UEBERFAELLIG,
    DIESE_WOCHE,
    ALLE
}

@HiltViewModel
class TasksViewModel @Inject constructor(
    private val calendarRepository: CalendarRepository
) : ViewModel() {

    private val smartListFlow = MutableStateFlow(TaskSmartList.ALLE)
    private val listFilterFlow = MutableStateFlow<Long?>(null)

    val smartList: StateFlow<TaskSmartList> = smartListFlow
    val listFilter: StateFlow<Long?> = listFilterFlow

    val taskLists: StateFlow<List<TaskListEntity>> = calendarRepository.observeTaskLists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** taskId -> (erledigte, gesamt) Unteraufgaben, für das Fortschritts-Badge ("2/5") je Zeile. */
    val subtaskCounts: StateFlow<Map<Long, Pair<Int, Int>>> = calendarRepository.observeSubtaskCounts()
        .map { rows -> rows.associate { it.taskId to (it.completedCount to it.total) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val visibleTasks: StateFlow<List<TaskEntity>> = combine(
        calendarRepository.observeAllTasks(),
        smartListFlow,
        listFilterFlow
    ) { tasks, smartList, listFilter ->
        val today = LocalDate.now().toEpochDay()
        tasks
            .filter { listFilter == null || it.listId == listFilter }
            .filter { task ->
                when (smartList) {
                    TaskSmartList.HEUTE -> task.dueEpochDay == today && !task.completed
                    TaskSmartList.UEBERFAELLIG -> task.dueEpochDay < today && !task.completed
                    TaskSmartList.DIESE_WOCHE -> task.dueEpochDay in today..(today + 6) && !task.completed
                    TaskSmartList.ALLE -> true
                }
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun selectSmartList(value: TaskSmartList) {
        smartListFlow.value = value
    }

    fun selectListFilter(value: Long?) {
        listFilterFlow.value = value
    }

    fun setCompleted(taskId: Long, completed: Boolean) {
        viewModelScope.launch { calendarRepository.setTaskCompleted(taskId, completed) }
    }

    fun deleteTask(task: TaskEntity) {
        viewModelScope.launch { calendarRepository.deleteTask(task) }
    }
}
