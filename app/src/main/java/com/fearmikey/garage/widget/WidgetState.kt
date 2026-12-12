package com.fearmikey.garage.widget

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first

/** Per-widget state, stored by Glance for each placed widget instance. */
internal object WidgetState {
    /** Vehicle picked with the widget's switch button; absent = default vehicle (or all, on the maintenance widget). */
    val VEHICLE_ID = longPreferencesKey("vehicle_id")

    /** Bumped by [WidgetRefresher] so a running widget session reloads its data. */
    val REFRESH_TICK = longPreferencesKey("refresh_tick")

    suspend fun read(context: Context, id: GlanceId): Preferences =
        getAppWidgetState(context, PreferencesGlanceStateDefinition, id)
}

/** The four widget types, so one action callback can switch vehicles on any of them. */
internal enum class WidgetKind(val allowAllVehicles: Boolean) {
    MAINTENANCE(allowAllVehicles = true),
    FUEL(allowAllVehicles = false),
    ODOMETER(allowAllVehicles = false),
    QUICK_ACTIONS(allowAllVehicles = false),
    ;

    fun widget(): GlanceAppWidget = when (this) {
        MAINTENANCE -> GarageWidget()
        FUEL -> LogFuelWidget()
        ODOMETER -> UpdateOdometerWidget()
        QUICK_ACTIONS -> QuickActionsWidget()
    }

    companion object {
        val PARAM = ActionParameters.Key<String>("widget_kind")
    }
}

/** Cycles the vehicle shown on one widget instance (All -> each vehicle on the maintenance widget). */
class SwitchVehicleAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val kind = parameters[WidgetKind.PARAM]?.let { runCatching { WidgetKind.valueOf(it) }.getOrNull() } ?: return
        val entryPoint = EntryPointAccessors.fromApplication<GarageWidgetEntryPoint>(context.applicationContext)
        val ids = entryPoint.vehicleRepository().getAllVehicles().first().map { it.id }
        val defaultId = entryPoint.preferencesRepository().defaultVehicleId.first()

        updateAppWidgetState(context, glanceId) { prefs ->
            val stored = prefs[WidgetState.VEHICLE_ID]
            val next = if (kind.allowAllVehicles) {
                nextWidgetVehicleSelection(ids, stored, allowAll = true)
            } else {
                nextWidgetVehicleSelection(ids, resolveWidgetVehicleId(ids, stored, defaultId), allowAll = false)
            }
            if (next == null) prefs.remove(WidgetState.VEHICLE_ID) else prefs[WidgetState.VEHICLE_ID] = next
        }
        kind.widget().update(context, glanceId)
    }
}
