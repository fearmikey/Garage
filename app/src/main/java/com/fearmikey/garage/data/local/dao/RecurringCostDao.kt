package com.fearmikey.garage.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import com.fearmikey.garage.data.local.entity.RecurringCost
import kotlinx.coroutines.flow.Flow

@Dao
interface RecurringCostDao {
    @Query("SELECT * FROM recurring_costs WHERE vehicleId = :vehicleId ORDER BY name COLLATE NOCASE")
    fun getForVehicle(vehicleId: Long): Flow<List<RecurringCost>>

    @Upsert
    suspend fun upsert(cost: RecurringCost): Long

    @Delete
    suspend fun delete(cost: RecurringCost)
}
