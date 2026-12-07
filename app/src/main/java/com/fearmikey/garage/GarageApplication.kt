package com.fearmikey.garage

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.fearmikey.garage.data.local.CloudBackupPreferencesManager
import com.fearmikey.garage.data.repository.AutoBackupManager
import com.fearmikey.garage.data.sync.GarageSyncEditTrigger
import com.fearmikey.garage.data.sync.GarageSyncPreferences
import com.fearmikey.garage.di.ApplicationScope
import com.fearmikey.garage.notification.CloudBackupScheduler
import com.fearmikey.garage.notification.GarageSyncScheduler
import com.fearmikey.garage.notification.WorkScheduler
import com.fearmikey.garage.ui.util.AppLanguage
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Main [Application] class for Garage.
 *
 * NOTE: Garage is strictly a 100% Free and Open Source (FOSS) application built for
 * F-Droid and open-source distribution. It contains zero Google Play Services, zero ads,
 * zero analytics, and zero proprietary binary dependencies.
 */
@HiltAndroidApp
class GarageApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var cloudBackupPreferencesManager: CloudBackupPreferencesManager

    @Inject
    lateinit var autoBackupManager: AutoBackupManager

    @Inject
    lateinit var garageSyncPreferences: GarageSyncPreferences

    @Inject
    lateinit var garageSyncEditTrigger: GarageSyncEditTrigger

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        // Android 10-12: apply the in-app language before anything builds text.
        AppLanguage.applyToApplication(this)
        WorkScheduler.scheduleReminderChecks(this)
        WorkScheduler.scheduleLubeLoggerSync(this)
        WorkScheduler.triggerImmediateLubeLoggerSync(this)
        // Reading DataStore does disk I/O; don't block cold start on it.
        applicationScope.launch {
            val cloudSyncEnabled = cloudBackupPreferencesManager.cloudSyncEnabled.first()
            CloudBackupScheduler.scheduleOrCancel(this@GarageApplication, enabled = cloudSyncEnabled)
            val garageSync = garageSyncPreferences.current()
            val syncOn = garageSync.enabled && garageSync.configured
            GarageSyncScheduler.scheduleOrCancel(this@GarageApplication, enabled = syncOn)
            if (syncOn) GarageSyncScheduler.syncSoon(this@GarageApplication)
        }
        // Sync shortly after each edit (checks the setting itself, so it's always watching).
        garageSyncEditTrigger.start()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // A system configuration change resets the application resources to the system language.
        AppLanguage.applyToApplication(this)
    }
}
