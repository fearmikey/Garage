package com.fearmikey.garage.data.repository

import com.fearmikey.garage.data.local.PreferencesManager
import com.fearmikey.garage.obd.ObdAdapterConfig
import com.fearmikey.garage.ui.util.AppCurrency
import com.fearmikey.garage.ui.util.UnitSystem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface PreferencesRepository {
    val unitsType: Flow<String>
    val unitSystem: Flow<UnitSystem>
    val currencyCode: Flow<String>
    val appCurrency: Flow<AppCurrency>
    val themeType: Flow<String>
    val amoledDark: Flow<Boolean>
        get() = flowOf(false)
    val dynamicColor: Flow<Boolean>
        get() = flowOf(true)
    val appPalette: Flow<String>
        get() = flowOf("default")
    val vehicleThemingEnabled: Flow<Boolean>
        get() = flowOf(true)
    val onboardingCompleted: Flow<Boolean>
    /** The user's explicitly chosen default vehicle, or `null` if none has been chosen. */
    val defaultVehicleId: Flow<Long?>
    val maintenanceMileageWindow: Flow<Int>
    val maintenanceDaysWindow: Flow<Int>
        get() = flowOf(10)
    val appOpenCount: Flow<Int>
    val buyMeACoffeeDontAskAgain: Flow<Boolean>
    val buyMeACoffeeNextPromptOpenCount: Flow<Int>
    val isModsGridView: Flow<Boolean>
        get() = flowOf(false)
    val includeModsInCost: Flow<Boolean>
        get() = flowOf(false)
    val includePurchaseInCost: Flow<Boolean>
        get() = flowOf(false)
    val affiliateLinksEnabled: Flow<Boolean>
        get() = flowOf(true)
    val showFuelTrendGraph: Flow<Boolean>
        get() = flowOf(true)
    val showFleetOverview: Flow<Boolean>
        get() = flowOf(false)
    /** Fill-up sheet distance entry: true = trip distance, false = odometer reading (default). */
    val fuelTripDistanceMode: Flow<Boolean>
        get() = flowOf(false)
    val mileageReimbursementRate: Flow<Double>
        get() = flowOf(PreferencesManager.DEFAULT_MILEAGE_REIMBURSEMENT_RATE)
    val defaultHiddenTabs: Flow<String>
        get() = flowOf("")
    val activeTripDistance: Flow<Double>
        get() = flowOf(0.0)
    val activeTripStartTime: Flow<Long>
        get() = flowOf(0L)
    val activeTripIsPaused: Flow<Boolean>
        get() = flowOf(false)
    val activeTripLastLat: Flow<Double?>
        get() = flowOf(null)
    val activeTripLastLng: Flow<Double?>
        get() = flowOf(null)
    val activeTripVehicleId: Flow<Long?>
        get() = flowOf(null)
    val documentExpirationRemindersEnabled: Flow<Boolean>
        get() = flowOf(true)
    val documentExpirationDaysWindow: Flow<Int>
        get() = flowOf(30)
    val overdueRemindFrequency: Flow<OverdueRemindFrequency>
        get() = flowOf(OverdueRemindFrequency.DEFAULT)
    val driversLicenseNumber: Flow<String?>
        get() = flowOf(null)
    val driversLicenseState: Flow<String?>
        get() = flowOf(null)
    val driversLicenseExpiration: Flow<Long?>
        get() = flowOf(null)
    val driversLicenseNotes: Flow<String?>
        get() = flowOf(null)
    val driversLicenseImageFront: Flow<String?>
        get() = flowOf(null)
    val driversLicenseImageBack: Flow<String?>
        get() = flowOf(null)
    /** The saved OBD2 adapter (Bluetooth, BLE, or Wi-Fi), or `null` if none saved. */
    val savedObdAdapter: Flow<ObdAdapterConfig?>
        get() = flowOf(null)

    suspend fun setUnitsType(units: String)
    suspend fun setCurrencyCode(currencyCode: String)
    suspend fun setThemeType(theme: String)
    suspend fun setAmoledDark(enabled: Boolean) {}
    suspend fun setDynamicColor(enabled: Boolean) {}
    suspend fun setAppPalette(palette: String) {}
    suspend fun setVehicleThemingEnabled(enabled: Boolean) {}
    suspend fun setOnboardingCompleted(completed: Boolean)
    suspend fun setDefaultVehicleId(vehicleId: Long?)
    suspend fun setMaintenanceMileageWindow(miles: Int)
    suspend fun setMaintenanceDaysWindow(days: Int) {}
    suspend fun incrementAppOpenCount(): Int
    suspend fun setBuyMeACoffeeDontAskAgain(dontAskAgain: Boolean)
    suspend fun setBuyMeACoffeeNextPromptOpenCount(openCount: Int)
    suspend fun setModsGridView(isGrid: Boolean) {}
    suspend fun setIncludeModsInCost(includeMods: Boolean) {}
    suspend fun setIncludePurchaseInCost(include: Boolean) {}
    suspend fun setAffiliateLinksEnabled(enabled: Boolean) {}
    suspend fun setShowFuelTrendGraph(enabled: Boolean) {}
    suspend fun setShowFleetOverview(enabled: Boolean) {}
    suspend fun setFuelTripDistanceMode(enabled: Boolean) {}
    suspend fun setMileageReimbursementRate(rate: Double) {}
    suspend fun setDefaultHiddenTabs(raw: String) {}
    suspend fun setDocumentExpirationRemindersEnabled(enabled: Boolean) {}
    suspend fun setDocumentExpirationDaysWindow(days: Int) {}
    suspend fun setOverdueRemindFrequency(frequency: OverdueRemindFrequency) {}
    fun getTabOrder(vehicleId: Long): Flow<String> = flowOf("")
    suspend fun setTabOrder(vehicleId: Long, rawOrder: String) {}
    suspend fun setActiveTripDistance(distance: Double) {}
    suspend fun setActiveTripStartTime(startTime: Long) {}
    suspend fun setActiveTripIsPaused(isPaused: Boolean) {}
    suspend fun setActiveTripLastLocation(lat: Double, lng: Double) {}
    suspend fun setActiveTripVehicleId(vehicleId: Long) {}
    suspend fun clearActiveTrip() {}
    suspend fun setDriversLicense(
        number: String?,
        state: String?,
        expiration: Long?,
        notes: String?,
        imageFront: String?,
        imageBack: String?,
    ) {}
    /** Saves the preferred OBD2 adapter; pass null to clear it. */
    suspend fun setSavedObdAdapter(config: ObdAdapterConfig?) {}
}

class PreferencesRepositoryImpl(private val preferencesManager: PreferencesManager) : PreferencesRepository {
    override val unitsType: Flow<String> = preferencesManager.unitsType
    override val unitSystem: Flow<UnitSystem> = preferencesManager.unitSystem
    override val currencyCode: Flow<String> = preferencesManager.currencyCode
    override val appCurrency: Flow<AppCurrency> = preferencesManager.appCurrency
    override val themeType: Flow<String> = preferencesManager.themeType
    override val amoledDark: Flow<Boolean> = preferencesManager.amoledDark
    override val dynamicColor: Flow<Boolean> = preferencesManager.dynamicColor
    override val appPalette: Flow<String> = preferencesManager.appPalette
    override val vehicleThemingEnabled: Flow<Boolean> = preferencesManager.vehicleThemingEnabled
    override val onboardingCompleted: Flow<Boolean> = preferencesManager.onboardingCompleted
    override val defaultVehicleId: Flow<Long?> = preferencesManager.defaultVehicleId
    override val maintenanceMileageWindow: Flow<Int> = preferencesManager.maintenanceMileageWindow
    override val maintenanceDaysWindow: Flow<Int> = preferencesManager.maintenanceDaysWindow
    override val appOpenCount: Flow<Int> = preferencesManager.appOpenCount
    override val buyMeACoffeeDontAskAgain: Flow<Boolean> = preferencesManager.buyMeACoffeeDontAskAgain
    override val buyMeACoffeeNextPromptOpenCount: Flow<Int> = preferencesManager.buyMeACoffeeNextPromptOpenCount
    override val isModsGridView: Flow<Boolean> = preferencesManager.isModsGridView
    override val includeModsInCost: Flow<Boolean> = preferencesManager.includeModsInCost
    override val includePurchaseInCost: Flow<Boolean> = preferencesManager.includePurchaseInCost
    override val affiliateLinksEnabled: Flow<Boolean> = preferencesManager.affiliateLinksEnabled
    override val showFuelTrendGraph: Flow<Boolean> = preferencesManager.showFuelTrendGraph
    override val showFleetOverview: Flow<Boolean> = preferencesManager.showFleetOverview
    override val fuelTripDistanceMode: Flow<Boolean> = preferencesManager.fuelTripDistanceMode
    override val mileageReimbursementRate: Flow<Double> = preferencesManager.mileageReimbursementRate
    override val defaultHiddenTabs: Flow<String> = preferencesManager.defaultHiddenTabs
    override val activeTripDistance: Flow<Double> = preferencesManager.activeTripDistance
    override val activeTripStartTime: Flow<Long> = preferencesManager.activeTripStartTime
    override val activeTripIsPaused: Flow<Boolean> = preferencesManager.activeTripIsPaused
    override val activeTripLastLat: Flow<Double?> = preferencesManager.activeTripLastLat
    override val activeTripLastLng: Flow<Double?> = preferencesManager.activeTripLastLng
    override val activeTripVehicleId: Flow<Long?> = preferencesManager.activeTripVehicleId
    override val documentExpirationRemindersEnabled: Flow<Boolean> = preferencesManager.documentExpirationRemindersEnabled
    override val documentExpirationDaysWindow: Flow<Int> = preferencesManager.documentExpirationDaysWindow
    override val overdueRemindFrequency: Flow<OverdueRemindFrequency> = preferencesManager.overdueRemindFrequency
    override val driversLicenseNumber: Flow<String?> = preferencesManager.driversLicenseNumber
    override val driversLicenseState: Flow<String?> = preferencesManager.driversLicenseState
    override val driversLicenseExpiration: Flow<Long?> = preferencesManager.driversLicenseExpiration
    override val driversLicenseNotes: Flow<String?> = preferencesManager.driversLicenseNotes
    override val driversLicenseImageFront: Flow<String?> = preferencesManager.driversLicenseImageFront
    override val driversLicenseImageBack: Flow<String?> = preferencesManager.driversLicenseImageBack
    override val savedObdAdapter: Flow<ObdAdapterConfig?> = preferencesManager.savedObdAdapter

    override suspend fun setUnitsType(units: String) {
        preferencesManager.setUnitsType(units)
    }

    override suspend fun setCurrencyCode(currencyCode: String) {
        preferencesManager.setCurrencyCode(currencyCode)
    }

    override suspend fun setThemeType(theme: String) {
        preferencesManager.setThemeType(theme)
    }

    override suspend fun setAmoledDark(enabled: Boolean) {
        preferencesManager.setAmoledDark(enabled)
    }

    override suspend fun setDynamicColor(enabled: Boolean) {
        preferencesManager.setDynamicColor(enabled)
    }

    override suspend fun setAppPalette(palette: String) {
        preferencesManager.setAppPalette(palette)
    }

    override suspend fun setVehicleThemingEnabled(enabled: Boolean) {
        preferencesManager.setVehicleThemingEnabled(enabled)
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        preferencesManager.setOnboardingCompleted(completed)
    }

    override suspend fun setDefaultVehicleId(vehicleId: Long?) {
        preferencesManager.setDefaultVehicleId(vehicleId)
    }

    override suspend fun setMaintenanceMileageWindow(miles: Int) {
        preferencesManager.setMaintenanceMileageWindow(miles)
    }

    override suspend fun setMaintenanceDaysWindow(days: Int) {
        preferencesManager.setMaintenanceDaysWindow(days)
    }

    override suspend fun incrementAppOpenCount(): Int {
        return preferencesManager.incrementAppOpenCount()
    }

    override suspend fun setBuyMeACoffeeDontAskAgain(dontAskAgain: Boolean) {
        preferencesManager.setBuyMeACoffeeDontAskAgain(dontAskAgain)
    }

    override suspend fun setBuyMeACoffeeNextPromptOpenCount(openCount: Int) {
        preferencesManager.setBuyMeACoffeeNextPromptOpenCount(openCount)
    }

    override suspend fun setModsGridView(isGrid: Boolean) {
        preferencesManager.setModsGridView(isGrid)
    }

    override suspend fun setIncludeModsInCost(includeMods: Boolean) {
        preferencesManager.setIncludeModsInCost(includeMods)
    }

    override suspend fun setIncludePurchaseInCost(include: Boolean) {
        preferencesManager.setIncludePurchaseInCost(include)
    }

    override suspend fun setAffiliateLinksEnabled(enabled: Boolean) {
        preferencesManager.setAffiliateLinksEnabled(enabled)
    }

    override suspend fun setShowFuelTrendGraph(enabled: Boolean) {
        preferencesManager.setShowFuelTrendGraph(enabled)
    }

    override suspend fun setFuelTripDistanceMode(enabled: Boolean) {
        preferencesManager.setFuelTripDistanceMode(enabled)
    }

    override suspend fun setShowFleetOverview(enabled: Boolean) {
        preferencesManager.setShowFleetOverview(enabled)
    }

    override suspend fun setDocumentExpirationRemindersEnabled(enabled: Boolean) {
        preferencesManager.setDocumentExpirationRemindersEnabled(enabled)
    }

    override suspend fun setDocumentExpirationDaysWindow(days: Int) {
        preferencesManager.setDocumentExpirationDaysWindow(days)
    }

    override suspend fun setOverdueRemindFrequency(frequency: OverdueRemindFrequency) {
        preferencesManager.setOverdueRemindFrequency(frequency)
    }

    override suspend fun setDriversLicense(
        number: String?,
        state: String?,
        expiration: Long?,
        notes: String?,
        imageFront: String?,
        imageBack: String?,
    ) {
        preferencesManager.setDriversLicense(number, state, expiration, notes, imageFront, imageBack)
    }

    override suspend fun setSavedObdAdapter(config: ObdAdapterConfig?) {
        preferencesManager.setSavedObdAdapter(config)
    }

    override fun getTabOrder(vehicleId: Long): Flow<String> = preferencesManager.getTabOrder(vehicleId)

    override suspend fun setTabOrder(vehicleId: Long, rawOrder: String) {
        preferencesManager.setTabOrder(vehicleId, rawOrder)
    }
}
