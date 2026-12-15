package dev.letsmoe.drift.releases.platform

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.letsmoe.drift.MainActivity
import dev.letsmoe.drift.R
import dev.letsmoe.drift.core.model.NewRelease
import dev.letsmoe.drift.notifications.NotificationPermission
import dev.letsmoe.drift.releases.releaseNotificationContent

private const val CHANNEL_ID = "new_releases"
private const val NOTIFICATION_ID = 4
private const val REQUEST_OPEN = 10

/** The intent extra that makes [MainActivity] open the new releases page. */
const val EXTRA_OPEN_NEW_RELEASES = "dev.letsmoe.drift.OPEN_NEW_RELEASES"

/**
 * Posts one grouped notification for a batch of new releases: a headline, the artists as the
 * collapsed text and one line per release when expanded. A later batch replaces the earlier one.
 */
class NewReleaseNotifier(
    private val context: Context,
    private val permission: NotificationPermission,
) {
    /** Whether a notification can be shown at all; without the permission nothing is announced. */
    fun canNotify(): Boolean = permission.isGranted()

    // The permission is checked by canNotify() before every call.
    @SuppressLint("MissingPermission")
    fun announce(releases: List<NewRelease>) {
        if (releases.isEmpty() || !canNotify()) {
            return
        }
        createChannel()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, buildNotification(releases))
    }

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "New releases", NotificationManager.IMPORTANCE_DEFAULT)
        channel.description = "New albums and singles from artists you follow"
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(releases: List<NewRelease>): android.app.Notification {
        val content = releaseNotificationContent(releases)
        val style = NotificationCompat.InboxStyle().setBigContentTitle(content.title)
        for (line in content.lines) {
            style.addLine(line)
        }
        if (content.moreCount > 0) {
            style.setSummaryText("+ ${content.moreCount} more")
        }
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_monochrome)
            .setContentTitle(content.title)
            .setContentText(content.text)
            .setStyle(style)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setContentIntent(openReleasesIntent())
            .build()
    }

    private fun openReleasesIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_OPEN_NEW_RELEASES, true)
        return PendingIntent.getActivity(
            context,
            REQUEST_OPEN,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
