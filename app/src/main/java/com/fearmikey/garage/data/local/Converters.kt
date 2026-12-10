package com.fearmikey.garage.data.local

import androidx.room.TypeConverter
import com.fearmikey.garage.data.local.entity.CustomSpec
import com.fearmikey.garage.data.local.entity.Drivetrain
import com.fearmikey.garage.data.local.entity.LubeLoggerRecordType
import com.fearmikey.garage.data.local.entity.MaintenanceAttachment
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.local.entity.ModificationCategory
import com.fearmikey.garage.data.local.entity.RecallState
import com.fearmikey.garage.data.local.entity.RecurringCostCategory
import com.fearmikey.garage.data.local.entity.RecurringCostInterval
import com.fearmikey.garage.data.local.entity.TripCategory
import com.fearmikey.garage.data.local.entity.VehicleType

/** Room type converters for enum columns not natively supported. */
class Converters {
    @TypeConverter
    fun fromMaintenanceCategory(category: MaintenanceCategory): String = category.name

    @TypeConverter
    fun toMaintenanceCategory(value: String): MaintenanceCategory =
        when (value) {
            "TIRE_ROTATION" -> MaintenanceCategory.TIRES
            else -> MaintenanceCategory.entries.firstOrNull { it.name == value } ?: MaintenanceCategory.OTHER
        }

    @TypeConverter
    fun fromDrivetrain(drivetrain: Drivetrain): String = drivetrain.name

    @TypeConverter
    fun toDrivetrain(value: String): Drivetrain =
        Drivetrain.entries.firstOrNull { it.name == value } ?: Drivetrain.UNKNOWN

    @TypeConverter
    fun fromVehicleType(type: VehicleType): String = type.name

    @TypeConverter
    fun toVehicleType(value: String): VehicleType =
        VehicleType.entries.firstOrNull { it.name == value } ?: VehicleType.CAR

    @TypeConverter
    fun fromModificationCategory(category: ModificationCategory): String = category.name

    @TypeConverter
    fun toModificationCategory(value: String): ModificationCategory =
        when (value) {
            "AUDIO_ELECTRONICS", "AUDIO_ELECTRICAL" -> ModificationCategory.AUDIO_ELECTRICAL
            else -> ModificationCategory.entries.firstOrNull { it.name == value } ?: ModificationCategory.OTHER
        }

    @TypeConverter
    fun fromRecallState(state: RecallState): String = state.name

    @TypeConverter
    fun toRecallState(value: String): RecallState =
        RecallState.entries.firstOrNull { it.name == value } ?: RecallState.OPEN

    @TypeConverter
    fun fromLubeLoggerRecordType(type: LubeLoggerRecordType): String = type.name

    @TypeConverter
    fun toLubeLoggerRecordType(value: String): LubeLoggerRecordType =
        LubeLoggerRecordType.entries.firstOrNull { it.name == value } ?: LubeLoggerRecordType.SERVICE

    @TypeConverter
    fun fromTripCategory(category: TripCategory): String = category.name

    @TypeConverter
    fun toTripCategory(value: String): TripCategory =
        TripCategory.entries.firstOrNull { it.name == value } ?: TripCategory.OTHER

    @TypeConverter
    fun fromRecurringCostCategory(category: RecurringCostCategory): String = category.name

    @TypeConverter
    fun toRecurringCostCategory(value: String): RecurringCostCategory =
        RecurringCostCategory.entries.firstOrNull { it.name == value } ?: RecurringCostCategory.OTHER

    @TypeConverter
    fun fromRecurringCostInterval(interval: RecurringCostInterval): String = interval.name

    @TypeConverter
    fun toRecurringCostInterval(value: String): RecurringCostInterval =
        RecurringCostInterval.entries.firstOrNull { it.name == value } ?: RecurringCostInterval.MONTHLY

    @TypeConverter
    fun fromCustomSpecs(specs: List<CustomSpec>): String = gson.toJson(specs.toTypedArray())

    @TypeConverter
    fun toCustomSpecs(value: String?): List<CustomSpec> =
        runCatching { gson.fromJson(value, Array<CustomSpec>::class.java) }
            .getOrNull()
            ?.filterNotNull()
            // Gson bypasses Kotlin defaults, so guard against missing fields in stored JSON.
            ?.map { CustomSpec(label = it.label.orEmpty(), value = it.value.orEmpty()) }
            .orEmpty()

    @TypeConverter
    fun fromMaintenanceAttachments(attachments: List<MaintenanceAttachment>): String =
        gson.toJson(attachments.toTypedArray())

    @TypeConverter
    fun toMaintenanceAttachments(value: String?): List<MaintenanceAttachment> =
        runCatching { gson.fromJson(value, Array<MaintenanceAttachment>::class.java) }
            .getOrNull()
            ?.filterNotNull()
            // Gson bypasses Kotlin null-safety: drop entries without a file instead of crashing.
            ?.mapNotNull { raw ->
                val storedName: String? = raw.filename
                val filename = storedName?.trim().orEmpty()
                if (filename.isEmpty()) null else raw.copy(filename = filename)
            }
            .orEmpty()

    @TypeConverter
    fun fromStringList(values: List<String>): String = gson.toJson(values.toTypedArray())

    @TypeConverter
    fun toStringList(value: String?): List<String> =
        runCatching { gson.fromJson(value, Array<String>::class.java) }
            .getOrNull()
            ?.filterNotNull()
            .orEmpty()

    private companion object {
        val gson = com.google.gson.Gson()
    }
}
