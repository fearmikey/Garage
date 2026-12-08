package com.fearmikey.garage.ui.maintenance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fearmikey.garage.data.local.entity.CustomTask
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.repository.CustomTaskRepository
import com.fearmikey.garage.data.schedule.CustomTaskNames
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Custom task names (issue #75) for the service sheet's task picker and Settings › Custom tasks. */
@HiltViewModel
class CustomTasksViewModel @Inject constructor(
    private val repository: CustomTaskRepository,
) : ViewModel() {
    val tasks: StateFlow<List<CustomTask>> = repository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Adds [rawName] under [category] and returns the name the record should use right away (the
     * existing spelling when the category already has it), or null when it is blank.
     */
    fun add(category: MaintenanceCategory, rawName: String): String? {
        val name = CustomTaskNames.clean(rawName) ?: return null
        val existing = CustomTaskNames.existingName(name, category, tasks.value)
        viewModelScope.launch { repository.add(category, name) }
        return existing ?: name
    }

    /** True when [rawName] can't be used for [task]: blank, or taken in its category. */
    fun renameProblem(task: CustomTask, rawName: String): Boolean {
        val name = CustomTaskNames.clean(rawName) ?: return true
        if (CustomTaskNames.key(name) == CustomTaskNames.key(task.name)) return false
        return CustomTaskNames.existingName(name, task.category, tasks.value.filter { it.id != task.id }) != null
    }

    fun rename(task: CustomTask, rawName: String) {
        viewModelScope.launch { repository.rename(task, rawName) }
    }

    fun delete(task: CustomTask) {
        viewModelScope.launch { repository.delete(task) }
    }
}
