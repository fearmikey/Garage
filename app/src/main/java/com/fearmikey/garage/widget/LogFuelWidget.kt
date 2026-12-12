package com.fearmikey.garage.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.layout.Alignment
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.size
import androidx.glance.layout.width
import com.fearmikey.garage.R

/** Log fuel widget: last tank and average economy, last fill-up or charge, and a one-tap log button. */
class LogFuelWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(STAT_WIDGET_SIZES)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideWidgetContent(context, id, ReminderScope.NONE, includeFuel = true) { snapshot ->
            LogFuelWidgetContent(snapshot)
        }
    }
}

/** Size buckets shared by the fuel and odometer widgets (1x1 up to 3x2 and wider). */
internal val STAT_WIDGET_SIZES = setOf(
    DpSize(57.dp, 50.dp),
    DpSize(57.dp, 110.dp),
    DpSize(110.dp, 50.dp),
    DpSize(180.dp, 50.dp),
    DpSize(110.dp, 110.dp),
    DpSize(180.dp, 110.dp),
    DpSize(110.dp, 180.dp),
    DpSize(180.dp, 180.dp),
)

@Composable
private fun LogFuelWidgetContent(snapshot: WidgetSnapshot) {
    val context = LocalContext.current
    val fuel = snapshot.fuel
    val narrow = LocalSize.current.width < NARROW_WIDTH
    StatWidget(
        snapshot = snapshot,
        kind = WidgetKind.FUEL,
        action = WidgetAction.FUEL,
        value = fuel?.lastEconomy,
        caption = context.getString(R.string.widget_last_tank),
        emptyText = fuel?.lastFillUp
            ?.let { context.getString(if (fuel.lastIsCharge) R.string.widget_last_charge else R.string.widget_last_fill_up, it) }
            ?: context.getString(R.string.widget_no_fill_ups),
        buttonLabel = R.string.widget_log_fuel,
    ) {
        fuel?.averageEconomy?.let { WidgetSecondaryText(context.getString(R.string.widget_average, it), maxLines = if (narrow) 2 else 1) }
        // Without an economy value the last fill-up is already the headline text; narrow widgets
        // have no room for a third line.
        val last = fuel?.lastFillUp
        if ((fuel?.lastEconomy != null) && (last != null) && !narrow) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    provider = ImageProvider(if (fuel.lastIsCharge) R.drawable.ic_widget_bolt else R.drawable.ic_shortcut_fuel),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                    modifier = GlanceModifier.size(14.dp),
                )
                Spacer(GlanceModifier.width(4.dp))
                WidgetSecondaryText(last)
            }
        }
    }
}
