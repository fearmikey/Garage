package com.fearmikey.garage.widget

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.fearmikey.garage.MainActivity
import com.fearmikey.garage.R
import com.fearmikey.garage.data.repository.ReminderStatus
import com.fearmikey.garage.ui.theme.AppThemePalette

/** Below this width (dp) titles drop their leading icon and buttons drop their labels. */
internal val NARROW_WIDTH = 150.dp

/**
 * Loads the widget's data, then keeps it current: switching vehicles or a [WidgetRefresher] refresh
 * changes the widget state, which restarts the producer while the Glance session is alive.
 */
internal suspend fun GlanceAppWidget.provideWidgetContent(
    context: Context,
    id: GlanceId,
    reminderScope: ReminderScope,
    includeFuel: Boolean,
    content: @Composable (WidgetSnapshot) -> Unit,
) {
    val loader = WidgetDataLoader(context)
    val initial = loader.load(WidgetState.read(context, id)[WidgetState.VEHICLE_ID], reminderScope, includeFuel)
    var firstRun = true
    provideContent {
        val prefs = currentState<Preferences>()
        val storedVehicle = prefs[WidgetState.VEHICLE_ID]
        val tick = prefs[WidgetState.REFRESH_TICK]
        val snapshot by produceState(initial, storedVehicle, tick) {
            if (firstRun) {
                firstRun = false
            } else {
                value = loader.load(storedVehicle, reminderScope, includeFuel)
            }
        }
        GarageWidgetTheme(snapshot.dynamicColor, snapshot.paletteId) {
            content(snapshot)
        }
    }
}

/** Follows the app's color settings: wallpaper colors on Android 12+ when enabled, else the chosen palette. */
@Composable
internal fun GarageWidgetTheme(dynamicColor: Boolean, paletteId: String, content: @Composable () -> Unit) {
    val useDynamic = dynamicColor && (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
    val paletteColors = remember(paletteId) {
        val palette = AppThemePalette.fromId(paletteId)
        ColorProviders(light = palette.lightColors, dark = palette.darkColors)
    }
    GlanceTheme(colors = if (useDynamic) GlanceTheme.colors else paletteColors, content = content)
}

internal object WidgetColors {
    /** Amber that stays readable on light and dark widget backgrounds (the app's StatusUpcoming is too dark at night). */
    val upcoming: ColorProvider = ColorProvider(day = Color(0xFF8A6100), night = Color(0xFFF2C14E))

    @Composable
    fun status(status: ReminderStatus): ColorProvider = when (status) {
        ReminderStatus.OVERDUE -> GlanceTheme.colors.error
        ReminderStatus.UPCOMING -> upcoming
        else -> GlanceTheme.colors.primary
    }
}

/** Shapes for [roundedSurface]: Android 10/11 can't clip, so they use tinted shape drawables. */
internal enum class WidgetShape(val radius: Dp, @DrawableRes val legacyDrawable: Int) {
    CARD(16.dp, R.drawable.widget_background),
    PILL(20.dp, R.drawable.widget_pill),
    CIRCLE(0.dp, R.drawable.widget_circle),
}

/** Colored rounded background that also looks right below Android 12 (where cornerRadius is ignored). */
internal fun GlanceModifier.roundedSurface(color: ColorProvider, shape: WidgetShape, size: Dp = 0.dp): GlanceModifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        background(color).cornerRadius(if (shape == WidgetShape.CIRCLE) size / 2 else shape.radius)
    } else {
        background(ImageProvider(shape.legacyDrawable), colorFilter = ColorFilter.tint(color))
    }

/** Rounded widget surface: system corner radius on Android 12+, a tinted rounded drawable below. */
@Composable
internal fun WidgetFrame(
    onClick: Action? = null,
    padding: Dp = 12.dp,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    val surface = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        GlanceModifier
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(android.R.dimen.system_app_widget_background_radius)
    } else {
        GlanceModifier.roundedSurface(GlanceTheme.colors.widgetBackground, WidgetShape.CARD)
    }
    var modifier = GlanceModifier.fillMaxSize().then(surface).appWidgetBackground().padding(padding)
    if (onClick != null) modifier = modifier.clickable(onClick)
    Column(modifier = modifier, verticalAlignment = verticalAlignment, content = content)
}

/**
 * Title row. With several vehicles the title becomes a chip that cycles the vehicle shown on this
 * widget instance (and, on the maintenance widget, "All vehicles").
 */
@Composable
internal fun WidgetHeader(
    title: String,
    kind: WidgetKind,
    canSwitch: Boolean,
    @DrawableRes icon: Int = R.drawable.ic_widget_car,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val context = LocalContext.current
    val showIcon = LocalSize.current.width >= NARROW_WIDTH
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        var chip = GlanceModifier.defaultWeight()
        if (canSwitch) {
            chip = chip
                .roundedSurface(GlanceTheme.colors.secondaryContainer, WidgetShape.PILL)
                .clickable(actionRunCallback<SwitchVehicleAction>(actionParametersOf(WidgetKind.PARAM to kind.name)))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        }
        Row(modifier = chip, verticalAlignment = Alignment.CenterVertically) {
            val contentColor = if (canSwitch) GlanceTheme.colors.onSecondaryContainer else GlanceTheme.colors.primary
            if (showIcon) {
                Image(
                    provider = ImageProvider(icon),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(contentColor),
                    modifier = GlanceModifier.size(16.dp),
                )
                Spacer(GlanceModifier.width(6.dp))
            }
            Text(
                text = title,
                maxLines = 1,
                style = TextStyle(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (canSwitch) GlanceTheme.colors.onSecondaryContainer else GlanceTheme.colors.onSurface,
                ),
                modifier = GlanceModifier.defaultWeight(),
            )
            if (canSwitch) {
                Spacer(GlanceModifier.width(4.dp))
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_swap),
                    contentDescription = context.getString(R.string.widget_switch_vehicle),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
                    modifier = GlanceModifier.size(16.dp),
                )
            }
        }
        trailing()
    }
}

/** The three one-tap logging actions shared by the widgets, app shortcuts and tiles. */
internal enum class WidgetAction(val intentAction: String, @DrawableRes val icon: Int, @StringRes val label: Int) {
    FUEL(MainActivity.ACTION_LOG_FUEL, R.drawable.ic_shortcut_fuel, R.string.widget_log_fuel),
    ODOMETER(MainActivity.ACTION_UPDATE_ODOMETER, R.drawable.ic_shortcut_odometer, R.string.widget_odometer),
    SERVICE(MainActivity.ACTION_LOG_SERVICE, R.drawable.ic_widget_service, R.string.widget_log_service),
}

internal fun appIntent(context: Context, action: String?, vehicleId: Long?): Intent =
    Intent(context, MainActivity::class.java).apply {
        action?.let { setAction(it) }
        vehicleId?.let { putExtra(MainActivity.EXTRA_VEHICLE_ID, it) }
    }

internal fun openAction(context: Context, action: String?, vehicleId: Long?): Action =
    actionStartActivity(appIntent(context, action, vehicleId))

/**
 * Rounded button with an icon and an optional label. Glance's FilledButton pads too much for
 * three buttons side by side on a phone, so the widgets draw their own.
 */
@Composable
internal fun PillButton(
    @DrawableRes icon: Int,
    label: String?,
    contentDescription: String,
    onClick: Action,
    modifier: GlanceModifier = GlanceModifier,
    primary: Boolean = false,
) {
    val background = if (primary) GlanceTheme.colors.primary else GlanceTheme.colors.secondaryContainer
    val foreground = if (primary) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onSecondaryContainer
    Row(
        modifier = modifier
            .roundedSurface(background, WidgetShape.PILL)
            .clickable(onClick)
            .padding(horizontal = if (label != null) 8.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = if (label == null) contentDescription else null,
            colorFilter = ColorFilter.tint(foreground),
            modifier = GlanceModifier.size(20.dp),
        )
        if (label != null) {
            Spacer(GlanceModifier.width(6.dp))
            Text(
                text = label,
                maxLines = 1,
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = foreground),
            )
        }
    }
}

@Composable
internal fun WidgetActionButton(
    action: WidgetAction,
    vehicleId: Long?,
    labeled: Boolean,
    modifier: GlanceModifier = GlanceModifier,
    primary: Boolean = false,
) {
    val context = LocalContext.current
    val label = context.getString(action.label)
    PillButton(
        icon = action.icon,
        label = label.takeIf { labeled },
        contentDescription = label,
        onClick = openAction(context, action.intentAction, vehicleId),
        modifier = modifier,
        primary = primary,
    )
}

/** Round "+" button that starts the widget's logging action. */
@Composable
internal fun AddButton(action: WidgetAction, vehicleId: Long?) {
    val context = LocalContext.current
    Column(
        modifier = GlanceModifier
            .size(36.dp)
            .roundedSurface(GlanceTheme.colors.primary, WidgetShape.CIRCLE, 36.dp)
            .clickable(openAction(context, action.intentAction, vehicleId)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            provider = ImageProvider(R.drawable.ic_widget_add),
            contentDescription = context.getString(action.label),
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
            modifier = GlanceModifier.size(22.dp),
        )
    }
}

@Composable
internal fun WidgetSecondaryText(
    text: String,
    modifier: GlanceModifier = GlanceModifier,
    maxLines: Int = 1,
    color: ColorProvider = GlanceTheme.colors.onSurfaceVariant,
) {
    Text(
        text = text,
        maxLines = maxLines,
        style = TextStyle(fontSize = 12.sp, color = color),
        modifier = modifier,
    )
}

/** Circular icon badge used as the leading element of single-row layouts. */
@Composable
internal fun WidgetBadge(@DrawableRes icon: Int, background: ColorProvider, foreground: ColorProvider, size: Dp = 40.dp) {
    Column(
        modifier = GlanceModifier.size(size).roundedSurface(background, WidgetShape.CIRCLE, size),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = null,
            colorFilter = ColorFilter.tint(foreground),
            modifier = GlanceModifier.size(size * 0.55f),
        )
    }
}

/** 1-cell layout: a big round action icon, with an optional value under it on taller cells. */
@Composable
internal fun TinyAction(action: WidgetAction, vehicleId: Long?, caption: String?) {
    val context = LocalContext.current
    WidgetFrame(
        onClick = openAction(context, action.intentAction, vehicleId),
        padding = 4.dp,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            WidgetBadge(action.icon, GlanceTheme.colors.primaryContainer, GlanceTheme.colors.onPrimaryContainer, size = 40.dp)
            caption?.let {
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    text = it,
                    maxLines = 2,
                    style = TextStyle(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        color = GlanceTheme.colors.onSurface,
                    ),
                )
            }
        }
    }
}

/** Shown when no vehicle exists yet; tapping opens the app. */
@Composable
internal fun NoVehicleContent() {
    val context = LocalContext.current
    WidgetFrame(onClick = openAction(context, null, null), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_car),
                contentDescription = null,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                modifier = GlanceModifier.size(24.dp),
            )
            Spacer(GlanceModifier.height(4.dp))
            Text(
                text = context.getString(R.string.widget_add_vehicle),
                maxLines = 2,
                style = TextStyle(
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    color = GlanceTheme.colors.onSurfaceVariant,
                ),
            )
        }
    }
}

/**
 * Shared layout of the fuel and odometer widgets: one headline value for the widget's vehicle,
 * a caption, optional details on tall sizes and the logging action.
 */
@Composable
internal fun StatWidget(
    snapshot: WidgetSnapshot,
    kind: WidgetKind,
    action: WidgetAction,
    value: String?,
    caption: String,
    emptyText: String,
    @StringRes buttonLabel: Int,
    details: @Composable ColumnScope.() -> Unit = {},
) {
    val context = LocalContext.current
    val size = LocalSize.current
    val vehicle = snapshot.vehicle
    if (vehicle == null) {
        if (size.width < 100.dp) TinyAction(action, null, null) else NoVehicleContent()
        return
    }
    val narrow = size.width < NARROW_WIDTH
    val onClick = openAction(context, action.intentAction, vehicle.id)

    when (widgetTier(size.width.value, size.height.value)) {
        WidgetTier.TINY -> TinyAction(action, vehicle.id, value.takeIf { size.height >= 100.dp })

        WidgetTier.ROW -> WidgetFrame(onClick = onClick, padding = 8.dp, verticalAlignment = Alignment.CenterVertically) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = GlanceModifier.defaultWeight().padding(start = 4.dp)) {
                    Text(
                        text = value ?: emptyText,
                        maxLines = 1,
                        style = TextStyle(
                            fontSize = if (value != null) 16.sp else 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = GlanceTheme.colors.onSurface,
                        ),
                    )
                    WidgetSecondaryText(vehicle.label)
                }
                // Two cells are too narrow for text and a button; the whole widget is the button then.
                if (!narrow && (size.width >= 180.dp)) {
                    Spacer(GlanceModifier.width(6.dp))
                    AddButton(action, vehicle.id)
                }
            }
        }

        WidgetTier.COMPACT -> WidgetFrame(onClick = onClick, padding = if (narrow) 10.dp else 12.dp) {
            WidgetHeader(title = vehicle.label, kind = kind, canSwitch = snapshot.canSwitchVehicle)
            Spacer(GlanceModifier.defaultWeight())
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(modifier = GlanceModifier.defaultWeight()) {
                    StatValue(value, caption, emptyText, valueSize = if (narrow) 17.sp else 21.sp)
                }
                // Narrow: the value needs the room, and the whole widget already opens the action.
                if (!narrow) {
                    Spacer(GlanceModifier.width(6.dp))
                    AddButton(action, vehicle.id)
                }
            }
        }

        WidgetTier.FULL -> WidgetFrame(padding = if (narrow) 10.dp else 12.dp) {
            WidgetHeader(title = vehicle.label, kind = kind, canSwitch = snapshot.canSwitchVehicle)
            Spacer(GlanceModifier.height(6.dp))
            StatValue(value, caption, emptyText, valueSize = if (narrow) 17.sp else 26.sp)
            details()
            Spacer(GlanceModifier.defaultWeight())
            PillButton(
                icon = action.icon,
                label = context.getString(buttonLabel).takeIf { !narrow },
                contentDescription = context.getString(buttonLabel),
                onClick = onClick,
                primary = true,
                modifier = GlanceModifier.fillMaxWidth().height(40.dp),
            )
        }
    }
}

@Composable
private fun StatValue(value: String?, caption: String, emptyText: String, valueSize: TextUnit) {
    if (value == null) {
        Text(
            text = emptyText,
            maxLines = 2,
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = GlanceTheme.colors.onSurfaceVariant),
        )
        return
    }
    Text(
        text = value,
        maxLines = 1,
        style = TextStyle(
            fontSize = valueSize,
            fontWeight = FontWeight.Bold,
            color = GlanceTheme.colors.onSurface,
        ),
    )
    WidgetSecondaryText(caption)
}
