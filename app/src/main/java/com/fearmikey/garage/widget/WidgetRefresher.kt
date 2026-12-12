package com.fearmikey.garage.widget

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState

/**
 * Shared helper to force an immediate refresh of any placed Garage widget instances
 * ([GarageWidget], [LogFuelWidget], [QuickActionsWidget], [UpdateOdometerWidget]),
 * e.g. after data changes like fuel logs, odometer updates, or vehicle settings edits.
 */
object WidgetRefresher {
    private const val TAG = "WidgetRefresher"

    suspend fun refresh(context: Context) {
        // Best-effort: widget update failures (e.g. no widgets currently placed) should
        // never fail the caller's otherwise-successful operation.
        try {
            val manager = GlanceAppWidgetManager(context)
            val tick = System.currentTimeMillis()
            listOf<GlanceAppWidget>(GarageWidget(), LogFuelWidget(), QuickActionsWidget(), UpdateOdometerWidget())
                .forEach { widget ->
                    manager.getGlanceIds(widget.javaClass).forEach { id ->
                        // A running Glance session only recomposes on update(); bumping the state
                        // tick makes it reload the data too (see provideWidgetContent).
                        updateAppWidgetState(context, id) { it[WidgetState.REFRESH_TICK] = tick }
                        widget.update(context, id)
                    }
                }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to refresh Garage widgets", e)
        }
    }
}
