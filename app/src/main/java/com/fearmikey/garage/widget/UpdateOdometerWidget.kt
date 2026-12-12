package com.fearmikey.garage.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.layout.padding
import com.fearmikey.garage.MainActivity
import com.fearmikey.garage.R
import com.fearmikey.garage.data.repository.ReminderStatus

/** Odometer widget: current mileage, the next service due, and a one-tap update button. */
class UpdateOdometerWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(STAT_WIDGET_SIZES)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideWidgetContent(context, id, ReminderScope.SELECTED_VEHICLE, includeFuel = false) { snapshot ->
            UpdateOdometerWidgetContent(snapshot)
        }
    }
}

@Composable
private fun UpdateOdometerWidgetContent(snapshot: WidgetSnapshot) {
    val context = LocalContext.current
    StatWidget(
        snapshot = snapshot,
        kind = WidgetKind.ODOMETER,
        action = WidgetAction.ODOMETER,
        value = snapshot.odometer,
        caption = context.getString(R.string.widget_odometer),
        emptyText = context.getString(R.string.widget_no_mileage),
        buttonLabel = R.string.widget_update,
    ) {
        snapshot.reminders.firstOrNull()?.let { next ->
            WidgetSecondaryText(
                text = context.getString(R.string.widget_next_service, "${next.taskName} · ${next.dueText}"),
                maxLines = 2,
                color = if (next.status == ReminderStatus.OVERDUE) GlanceTheme.colors.error else WidgetColors.upcoming,
                modifier = GlanceModifier
                    .padding(top = 2.dp)
                    .clickable(openAction(context, MainActivity.ACTION_OPEN_REMINDERS, next.vehicleId)),
            )
        }
    }
}
