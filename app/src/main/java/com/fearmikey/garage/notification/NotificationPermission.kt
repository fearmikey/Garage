package com.fearmikey.garage.notification

import android.Manifest
import android.annotation.SuppressLint

/**
 * The runtime notification permission, which only exists on Android 13+.
 *
 * Safe to pass to ContextCompat.checkSelfPermission and the AndroidX permission launchers on
 * Android 10-12 too: there the check answers "are notifications enabled for this app" (they are
 * by default), and a request returns that same answer without showing a dialog.
 */
@SuppressLint("InlinedApi")
const val POST_NOTIFICATIONS_PERMISSION: String = Manifest.permission.POST_NOTIFICATIONS
