package com.fearmikey.garage.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import com.fearmikey.garage.data.local.entity.CustomTask
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomTaskDao {
    @Query("SELECT * FROM custom_tasks ORDER BY category, name COLLATE NOCASE")
    fun observeAll(): Flow<List<CustomTask>>

    @Query("SELECT * FROM custom_tasks")
    suspend fun getAll(): List<CustomTask>

    @Insert
    suspend fun insert(task: CustomTask): Long

    @Query("UPDATE custom_tasks SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Delete
    suspend fun delete(task: CustomTask)
}
