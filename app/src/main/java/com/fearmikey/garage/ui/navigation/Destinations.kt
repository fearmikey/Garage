package com.fearmikey.garage.ui.navigation

import androidx.navigation.NavType
import androidx.navigation.navArgument

/** Route constants + helpers for the app's single-activity Nav Host. */
object Destinations {
    const val STARTUP = "startup"
    const val DASHBOARD_TAB_ARG = "dashboardTab"
    const val DASHBOARD = "dashboard?$DASHBOARD_TAB_ARG={$DASHBOARD_TAB_ARG}"
    fun dashboardRoute(tab: Int = 0) = "dashboard?$DASHBOARD_TAB_ARG=$tab"
    val dashboardArgs = listOf(
        navArgument(DASHBOARD_TAB_ARG) {
            type = NavType.IntType
            defaultValue = 0
        },
    )

    const val SETTINGS = "settings"
    const val SETTINGS_USER_PREFERENCES = "settings/user_preferences"
    const val SETTINGS_APPEARANCE = "settings/appearance"
    const val SETTINGS_REMINDERS = "settings/reminders"
    const val SETTINGS_BACKUP = "settings/backup"
    const val SETTINGS_IMPORT = "settings/import"
    const val SETTINGS_GARAGE_SYNC = "settings/garage_sync"
    const val SETTINGS_CUSTOM_TASKS = "settings/custom_tasks"
    const val LUBE_LOGGER_DUPLICATES = "lubelogger_duplicates"

    const val VEHICLE_ID_ARG = "vehicleId"
    const val NO_VEHICLE_ID = -1L

    const val ADD_EDIT_VEHICLE_ROUTE = "vehicle/edit?$VEHICLE_ID_ARG={$VEHICLE_ID_ARG}"
    fun addVehicleRoute() = "vehicle/edit?$VEHICLE_ID_ARG=$NO_VEHICLE_ID"
    fun editVehicleRoute(vehicleId: Long) = "vehicle/edit?$VEHICLE_ID_ARG=$vehicleId"
    val addEditVehicleArgs = listOf(
        navArgument(VEHICLE_ID_ARG) {
            type = NavType.LongType
            defaultValue = NO_VEHICLE_ID
        },
    )

    const val VEHICLE_DETAIL_TAB_ARG = "tab"
    const val VEHICLE_DETAIL_OPEN_ADD_ARG = "openAdd"
    const val VEHICLE_DETAIL_ROUTE =
        "vehicle/{$VEHICLE_ID_ARG}?$VEHICLE_DETAIL_TAB_ARG={$VEHICLE_DETAIL_TAB_ARG}&$VEHICLE_DETAIL_OPEN_ADD_ARG={$VEHICLE_DETAIL_OPEN_ADD_ARG}"
    fun vehicleDetailRoute(vehicleId: Long, tab: Int = 0, openAdd: Boolean = false) =
        "vehicle/$vehicleId?$VEHICLE_DETAIL_TAB_ARG=$tab&$VEHICLE_DETAIL_OPEN_ADD_ARG=$openAdd"
    val vehicleDetailArgs = listOf(
        navArgument(VEHICLE_ID_ARG) { type = NavType.LongType },
        navArgument(VEHICLE_DETAIL_TAB_ARG) {
            type = NavType.IntType
            defaultValue = 0
        },
        navArgument(VEHICLE_DETAIL_OPEN_ADD_ARG) {
            type = NavType.BoolType
            defaultValue = false
        },
    )

    const val EDIT_PARTS_ROUTE = "vehicle/parts/edit?$VEHICLE_ID_ARG={$VEHICLE_ID_ARG}"
    fun editPartsRoute(vehicleId: Long) = "vehicle/parts/edit?$VEHICLE_ID_ARG=$vehicleId"
    val editPartsArgs = listOf(
        navArgument(VEHICLE_ID_ARG) { type = NavType.LongType },
    )

    const val EDIT_DOCUMENTS_ROUTE = "vehicle/documents/edit?$VEHICLE_ID_ARG={$VEHICLE_ID_ARG}"
    fun editDocumentsRoute(vehicleId: Long) = "vehicle/documents/edit?$VEHICLE_ID_ARG=$vehicleId"
    val editDocumentsArgs = listOf(
        navArgument(VEHICLE_ID_ARG) { type = NavType.LongType },
    )

    const val EXPORT_MAINTENANCE_ROUTE = "vehicle/export?$VEHICLE_ID_ARG={$VEHICLE_ID_ARG}"
    fun exportMaintenanceRoute(vehicleId: Long) = "vehicle/export?$VEHICLE_ID_ARG=$vehicleId"
    val exportMaintenanceArgs = listOf(
        navArgument(VEHICLE_ID_ARG) { type = NavType.LongType },
    )

    const val KNOWLEDGE_BASE_ROUTE = "vehicle/knowledge?$VEHICLE_ID_ARG={$VEHICLE_ID_ARG}"
    fun knowledgeBaseRoute(vehicleId: Long) = "vehicle/knowledge?$VEHICLE_ID_ARG=$vehicleId"
    val knowledgeBaseArgs = listOf(
        navArgument(VEHICLE_ID_ARG) { type = NavType.LongType },
    )
}
