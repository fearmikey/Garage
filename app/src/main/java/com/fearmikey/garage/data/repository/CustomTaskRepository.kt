package com.fearmikey.garage.data.repository

import com.fearmikey.garage.data.local.dao.CustomTaskDao
import com.fearmikey.garage.data.local.entity.CustomTask
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.schedule.CustomTaskNames
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** The user's custom task names (issue #75). Validation rules live in [CustomTaskNames]. */
@Singleton
class CustomTaskRepository @Inject constructor(
    private val dao: CustomTaskDao,
) {
    fun observeAll(): Flow<List<CustomTask>> = dao.observeAll()

    /**
     * Adds [rawName] under [category]. Returns the name to store on the record: the cleaned-up
     * name, or the existing spelling when the category already has it (built-in or custom), in
     * which case nothing is added. Null when the name is blank.
     */
    suspend fun add(category: MaintenanceCategory, rawName: String, nowMs: Long = System.currentTimeMillis()): String? {
        val name = CustomTaskNames.clean(rawName) ?: return null
        CustomTaskNames.existingName(name, category, dao.getAll())?.let { return it }
        dao.insert(CustomTask(name = name, category = category, createdAt = nowMs))
        return name
    }

    /** Renames [task]; past records keep the old name. False when the name is blank or taken. */
    suspend fun rename(task: CustomTask, rawName: String): Boolean {
        val name = CustomTaskNames.clean(rawName) ?: return false
        if (name == task.name) return true
        val taken = CustomTaskNames.existingName(name, task.category, dao.getAll().filter { it.id != task.id })
        if (taken != null) return false
        dao.rename(task.id, name)
        return true
    }

    /** Removes [task] from the list only; records that use the name keep it. */
    suspend fun delete(task: CustomTask) = dao.delete(task)
}
