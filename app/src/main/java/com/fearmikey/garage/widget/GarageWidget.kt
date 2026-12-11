package com.fearmikey.garage.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.fearmikey.garage.MainActivity
import com.fearmikey.garage.R
import com.fearmikey.garage.data.repository.ReminderStatus

/**
 * Maintenance widget: overdue and upcoming reminders for all vehicles (or the one picked with the
 * header chip), sorted by urgency, plus the quick logging actions when there's room.
 */
class GarageWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(
        setOf(
            DpSize(110.dp, 50.dp),
            DpSize(180.dp, 50.dp),
            DpSize(250.dp, 50.dp),
            DpSize(110.dp, 110.dp),
            DpSize(250.dp, 110.dp),
            DpSize(180.dp, 180.dp),
            DpSize(250.dp, 180.dp),
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideWidgetContent(context, id, ReminderScope.ALL_OR_SELECTED, includeFuel = false) { snapshot ->
            MaintenanceWidgetContent(snapshot)
        }
    }
}

@Composable
private fun MaintenanceWidgetContent(snapshot: WidgetSnapshot) {
    if (!snapshot.hasVehicles) {
        NoVehicleContent()
        return
    }
    val size = LocalSize.current
    when (widgetTier(size.width.value, size.height.value)) {
        WidgetTier.TINY, WidgetTier.ROW -> MaintenanceRow(snapshot, showActions = size.width >= 250.dp)
        WidgetTier.COMPACT -> MaintenanceList(snapshot, showActions = false)
        WidgetTier.FULL -> MaintenanceList(snapshot, showActions = true)
    }
}

/** One-row layout: status badge, summary and the most urgent reminder. */
@Composable
private fun MaintenanceRow(snapshot: WidgetSnapshot, showActions: Boolean) {
    val context = LocalContext.current
    val top = snapshot.reminders.firstOrNull()
    val targetVehicle = top?.vehicleId ?: snapshot.vehicle?.id
    WidgetFrame(
        onClick = openAction(context, MainActivity.ACTION_OPEN_REMINDERS, targetVehicle),
        padding = 8.dp,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Narrow (2 cells): no badge, the summary itself carries the status color.
        val wide = LocalSize.current.width >= 180.dp
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (wide) {
                StatusBadge(snapshot.counts)
                Spacer(GlanceModifier.width(10.dp))
            }
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = summaryText(context, snapshot.counts),
                    maxLines = 1,
                    style = TextStyle(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            wide -> GlanceTheme.colors.onSurface
                            snapshot.counts.overdue > 0 -> GlanceTheme.colors.error
                            snapshot.counts.upcoming > 0 -> WidgetColors.upcoming
                            else -> GlanceTheme.colors.primary
                        },
                    ),
                )
                WidgetSecondaryText(
                    text = when {
                        top == null -> snapshot.vehicle?.label ?: context.getString(R.string.widget_nothing_due)
                        wide -> "${top.taskName} · ${top.dueText}"
                        else -> top.taskName
                    },
                )
            }
            if (showActions) {
                WidgetAction.entries.forEach { action ->
                    Spacer(GlanceModifier.width(6.dp))
                    WidgetActionButton(action, snapshot.vehicle?.id, labeled = false, modifier = GlanceModifier.size(36.dp))
                }
            }
        }
    }
}

@Composable
private fun MaintenanceList(snapshot: WidgetSnapshot, showActions: Boolean) {
    val context = LocalContext.current
    val size = LocalSize.current
    val title = snapshot.vehicle?.label ?: context.getString(R.string.widget_all_vehicles)
    WidgetFrame {
        WidgetHeader(
            title = title,
            kind = WidgetKind.MAINTENANCE,
            canSwitch = snapshot.canSwitchVehicle,
            icon = if (snapshot.vehicle == null) R.drawable.ic_widget_service else R.drawable.ic_widget_car,
        ) {
            if (size.width >= 220.dp) CountPills(snapshot.counts)
        }
        Spacer(GlanceModifier.height(6.dp))
        Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
            if (snapshot.reminders.isEmpty()) {
                CaughtUp()
            } else {
                // Vehicle names only add noise when every row is for the same vehicle.
                val showVehicle = (snapshot.vehicle == null) && snapshot.canSwitchVehicle
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(snapshot.reminders) { reminder -> ReminderRow(reminder, showVehicle) }
                }
            }
        }
        if (showActions) {
            Spacer(GlanceModifier.height(8.dp))
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                WidgetAction.entries.forEachIndexed { index, action ->
                    if (index > 0) Spacer(GlanceModifier.width(6.dp))
                    WidgetActionButton(
                        action = action,
                        vehicleId = snapshot.vehicle?.id,
                        labeled = false,
                        modifier = GlanceModifier.defaultWeight().height(40.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ReminderRow(reminder: WidgetReminder, showVehicle: Boolean) {
    val context = LocalContext.current
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable(openAction(context, MainActivity.ACTION_OPEN_REMINDERS, reminder.vehicleId)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier
                .width(4.dp)
                .height(34.dp)
                .background(WidgetColors.status(reminder.status))
                .cornerRadius(2.dp),
        ) {}
        Spacer(GlanceModifier.width(10.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = reminder.taskName,
                maxLines = 1,
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = GlanceTheme.colors.onSurface),
            )
            Text(
                text = if (showVehicle) "${reminder.vehicleLabel} · ${reminder.dueText}" else reminder.dueText,
                maxLines = 1,
                style = TextStyle(
                    fontSize = 12.sp,
                    color = if (reminder.status == ReminderStatus.OVERDUE) GlanceTheme.colors.error else GlanceTheme.colors.onSurfaceVariant,
                ),
            )
        }
    }
}

@Composable
private fun CaughtUp() {
    val context = LocalContext.current
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            provider = ImageProvider(R.drawable.ic_widget_check),
            contentDescription = null,
            colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
            modifier = GlanceModifier.size(28.dp),
        )
        Spacer(GlanceModifier.height(4.dp))
        Text(
            text = context.getString(R.string.widget_all_caught_up),
            maxLines = 1,
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = GlanceTheme.colors.onSurface),
        )
        WidgetSecondaryText(context.getString(R.string.widget_nothing_due))
    }
}

@Composable
private fun StatusBadge(counts: ReminderCounts) {
    when {
        counts.overdue > 0 -> WidgetBadge(R.drawable.ic_widget_warning, GlanceTheme.colors.errorContainer, GlanceTheme.colors.onErrorContainer, 34.dp)
        counts.upcoming > 0 -> WidgetBadge(R.drawable.ic_widget_service, GlanceTheme.colors.tertiaryContainer, GlanceTheme.colors.onTertiaryContainer, 34.dp)
        else -> WidgetBadge(R.drawable.ic_widget_check, GlanceTheme.colors.primaryContainer, GlanceTheme.colors.onPrimaryContainer, 34.dp)
    }
}

@Composable
private fun CountPills(counts: ReminderCounts) {
    val res = LocalContext.current.resources
    if (counts.overdue > 0) {
        Spacer(GlanceModifier.width(6.dp))
        Pill(
            res.getQuantityString(R.plurals.widget_overdue_count, counts.overdue, counts.overdue),
            GlanceTheme.colors.errorContainer,
            GlanceTheme.colors.onErrorContainer,
        )
    }
    if (counts.upcoming > 0) {
        Spacer(GlanceModifier.width(6.dp))
        Pill(
            res.getQuantityString(R.plurals.widget_upcoming_count, counts.upcoming, counts.upcoming),
            GlanceTheme.colors.tertiaryContainer,
            GlanceTheme.colors.onTertiaryContainer,
        )
    }
}

@Composable
private fun Pill(text: String, background: ColorProvider, foreground: ColorProvider) {
    Text(
        text = text,
        maxLines = 1,
        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, color = foreground),
        modifier = GlanceModifier.roundedSurface(background, WidgetShape.PILL).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

private fun summaryText(context: Context, counts: ReminderCounts): String {
    val res = context.resources
    return when {
        counts.total == 0 -> context.getString(R.string.widget_all_caught_up)
        counts.overdue == 0 -> res.getQuantityString(R.plurals.widget_upcoming_count, counts.upcoming, counts.upcoming)
        counts.upcoming == 0 -> res.getQuantityString(R.plurals.widget_overdue_count, counts.overdue, counts.overdue)
        else -> listOf(
            res.getQuantityString(R.plurals.widget_overdue_count, counts.overdue, counts.overdue),
            res.getQuantityString(R.plurals.widget_upcoming_count, counts.upcoming, counts.upcoming),
        ).joinToString(" · ")
    }
}
