package dev.letsmoe.drift.notifications

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import dev.letsmoe.drift.settings.SettingsStorage

private const val NOTIFICATION_PERMISSION_SDK = 33
private const val ASKED_KEY = "notification_permission_asked"

/** Why the app wants to show notifications; the rationale is worded for it. */
enum class NotificationReason(val rationale: String) {
    Import("Drift shows the progress of your import in a notification, and lets you cancel it from there."),
    Jam("Drift shows your jam in a notification while it is open, so you can let people in or end it without opening the app."),
    Playback("Drift shows what is playing in a notification, with controls for the lock screen."),
    NewReleases("Drift tells you in a notification when an artist you follow puts out a new album or single."),
}

/**
 * Whether to ask for the notification permission now: only on Android 13 and later, only while it
 * is missing and only once, so a person who said no is not asked again.
 */
fun shouldAskForNotifications(sdkInt: Int, granted: Boolean, alreadyAsked: Boolean): Boolean {
    if (sdkInt < NOTIFICATION_PERMISSION_SDK) {
        return false
    }
    return !granted && !alreadyAsked
}

/**
 * The notification permission shared by everything that runs a foreground service with a
 * notification (import, jam) and by playback. The foreground services run without it; only the
 * notification stays hidden, so a refusal costs nothing but visibility and is remembered.
 */
class NotificationPermission(private val context: Context, private val storage: SettingsStorage) {
    fun isGranted(): Boolean {
        if (Build.VERSION.SDK_INT < NOTIFICATION_PERMISSION_SDK) {
            return true
        }
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun shouldAsk(): Boolean =
        shouldAskForNotifications(Build.VERSION.SDK_INT, isGranted(), storage.readBoolean(ASKED_KEY) == true)

    /** Records that the person was asked, whatever they answered. */
    fun markAsked() {
        storage.writeBoolean(ASKED_KEY, true)
    }
}
