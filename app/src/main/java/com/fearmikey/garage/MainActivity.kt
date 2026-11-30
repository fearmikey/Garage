package com.fearmikey.garage

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import com.fearmikey.garage.ui.util.rememberSafeUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fearmikey.garage.ui.components.BuyMeACoffeeDialog
import com.fearmikey.garage.ui.navigation.GarageNavHost
import com.fearmikey.garage.ui.theme.GarageTheme
import com.fearmikey.garage.ui.util.AppLanguage
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Only for a fresh launch: on recreation (rotation, theme change, restore after process
        // death) the original widget/notification intent is still attached and was already handled.
        if (savedInstanceState == null) {
            handleDeepLinkIntent(intent)
        }
        setContent {
            val themeType by mainViewModel.themeType.collectAsStateWithLifecycle()
            val amoledDark by mainViewModel.amoledDark.collectAsStateWithLifecycle()
            val dynamicColor by mainViewModel.dynamicColor.collectAsStateWithLifecycle()
            val appPalette by mainViewModel.appPalette.collectAsStateWithLifecycle()
            val pendingDeepLink by mainViewModel.pendingDeepLink.collectAsStateWithLifecycle()
            val isOnboardingCompleted by mainViewModel.isOnboardingCompleted.collectAsStateWithLifecycle()
            val showBuyMeACoffeePrompt by mainViewModel.showBuyMeACoffeePrompt.collectAsStateWithLifecycle()
            val uriHandler = rememberSafeUriHandler()

            val isDarkTheme = when (themeType) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }

            GarageTheme(
                darkTheme = isDarkTheme,
                amoledDark = amoledDark,
                dynamicColor = dynamicColor,
                paletteId = appPalette,
            ) {
                GarageNavHost(
                    mainViewModel = mainViewModel,
                    pendingDeepLink = pendingDeepLink,
                    onDeepLinkHandled = mainViewModel::clearPendingDeepLink,
                    isOnboardingCompleted = isOnboardingCompleted,
                )

                if (showBuyMeACoffeePrompt) {
                    BuyMeACoffeeDialog(
                        onSupportClicked = {
                            mainViewModel.onBuyMeACoffeeClicked()
                            uriHandler.openUri("https://buymeacoffee.com/XimW7nXI1j")
                        },
                        onDontAskAgainClicked = {
                            mainViewModel.onBuyMeACoffeeDontAskAgain()
                        },
                        onMaybeLaterClicked = {
                            mainViewModel.onBuyMeACoffeeMaybeLater()
                        },
                    )
                }
            }
        }
    }

    // Handles the case where the activity is already running (e.g. app was already
    // open when a widget button was tapped) so the deep link still gets processed.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent) {
        mainViewModel.handleDeepLinkIntent(
            intent.action,
            intent.getLongExtra(EXTRA_VEHICLE_ID, NO_VEHICLE_ID_EXTRA),
        )
    }

    companion object {
        const val ACTION_LOG_SERVICE = "com.fearmikey.garage.action.LOG_SERVICE"
        const val ACTION_LOG_FUEL = "com.fearmikey.garage.action.LOG_FUEL"
        const val ACTION_UPDATE_ODOMETER = "com.fearmikey.garage.action.UPDATE_ODOMETER"
        const val ACTION_OPEN_REMINDERS = "com.fearmikey.garage.action.OPEN_REMINDERS"
        const val ACTION_OPEN_DOCUMENTS = "com.fearmikey.garage.action.OPEN_DOCUMENTS"
        const val ACTION_OPEN_DRIVERS_LICENSE = "com.fearmikey.garage.action.OPEN_DRIVERS_LICENSE"
        const val EXTRA_VEHICLE_ID = "vehicleId"
        const val NO_VEHICLE_ID_EXTRA = -1L
    }
}
