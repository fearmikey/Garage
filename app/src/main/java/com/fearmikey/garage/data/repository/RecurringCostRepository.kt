package com.fearmikey.garage.data.repository

import com.fearmikey.garage.data.local.dao.RecurringCostDao
import com.fearmikey.garage.data.local.entity.RecurringCost
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** Recurring vehicle costs: insurance, tax, registration, loan/lease payments (issue #79). */
@Singleton
class RecurringCostRepository @Inject constructor(
    private val dao: RecurringCostDao,
) {
    fun getForVehicle(vehicleId: Long): Flow<List<RecurringCost>> = dao.getForVehicle(vehicleId)

    suspend fun save(cost: RecurringCost) {
        dao.upsert(cost)
    }

    suspend fun delete(cost: RecurringCost) {
        dao.delete(cost)
    }
}
