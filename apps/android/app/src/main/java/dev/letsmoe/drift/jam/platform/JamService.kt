package dev.letsmoe.drift.jam.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.letsmoe.drift.DriftApplication
import dev.letsmoe.drift.MainActivity
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.jam.JamController
import dev.letsmoe.drift.jam.JamKeepAlive
import dev.letsmoe.drift.jam.JamNotificationContent
import dev.letsmoe.drift.jam.jamNotificationContent
import dev.letsmoe.drift.jam.needsKeepAlive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val TAG = "DriftJam"
private const val CHANNEL_ID = "jam"
private const val NOTIFICATION_ID = 3
private const val ACTION_CLOSE = "dev.letsmoe.drift.jam.CLOSE"
private const val ACTION_LET_IN = "dev.letsmoe.drift.jam.LET_IN"
private const val EXTRA_REQUEST_ID = "requestId"
private const val REQUEST_OPEN = 0
private const val REQUEST_CLOSE = 1
private const val REQUEST_LET_IN = 2

/** Starts and stops [JamService] for the jam watcher. */
class ServiceJamKeepAlive(private val context: Context) : JamKeepAlive {
    override fun start() {
        try {
            ContextCompat.startForegroundService(context, Intent(context, JamService::class.java))
        } catch (error: IllegalStateException) {
            // Android refuses a foreground service started while the app is in the background.
            Log.w(TAG, "jam service not started", error)
        }
    }

    override fun stop() {
        context.stopService(Intent(context, JamService::class.java))
    }
}

/**
 * Foreground service (type connectedDevice, a session with devices on the local network) that keeps
 * the process alive while a jam is open, for a host or a guest. Its ongoing notification shows the
 * jam and offers to let a waiting guest in and to end or leave it; the Wi-Fi and multicast locks
 * are held for as long as it runs. It ends itself when the jam does.
 */
class JamService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observing: Job? = null
    private lateinit var wifiLocks: JamWifiLocks

    private val controller: JamController
        get() = (application as DriftApplication).container.jamController

    override fun onCreate() {
        super.onCreate()
        wifiLocks = JamWifiLocks(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        showInForeground(jamNotificationContent(controller.state.value))
        wifiLocks.acquire()
        handleAction(intent)
        if (observing == null) {
            observing = scope.launch { followJam() }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        wifiLocks.release()
        super.onDestroy()
    }

    private fun handleAction(intent: Intent?) {
        when (intent?.action) {
            ACTION_CLOSE -> controller.leave()
            ACTION_LET_IN -> letIn(intent.getStringExtra(EXTRA_REQUEST_ID))
        }
    }

    private fun letIn(requestId: String?) {
        if (requestId != null) {
            controller.approve(requestId)
        }
    }

    private suspend fun followJam() {
        controller.state
            .map { state -> notificationContentOrNull(state) }
            .distinctUntilChanged()
            .collect { content -> showOrStop(content) }
    }

    // The jam state changes with every queue and playback update; only the notification's text matters here.
    private fun notificationContentOrNull(state: JamState): JamNotificationContent? {
        if (!state.needsKeepAlive) {
            return null
        }
        return jamNotificationContent(state)
    }

    private fun showOrStop(content: JamNotificationContent?) {
        if (content == null) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(content))
    }

    private fun showInForeground(content: JamNotificationContent) {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(content),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
    }

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Jam", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(content: JamNotificationContent): Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(content.title)
            .setContentText(content.text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(openAppIntent())
            .addAction(0, content.closeActionLabel, closeIntent())
        val requestId = content.letInRequestId
        if (requestId != null) {
            builder.addAction(0, "Let in", letInIntent(requestId))
        }
        return builder.build()
    }

    private fun openAppIntent(): PendingIntent =
        PendingIntent.getActivity(
            this,
            REQUEST_OPEN,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )

    private fun closeIntent(): PendingIntent =
        PendingIntent.getService(
            this,
            REQUEST_CLOSE,
            Intent(this, JamService::class.java).setAction(ACTION_CLOSE),
            PendingIntent.FLAG_IMMUTABLE,
        )

    // The request ID is an extra, so the intent is updated for each waiting guest.
    private fun letInIntent(requestId: String): PendingIntent =
        PendingIntent.getService(
            this,
            REQUEST_LET_IN,
            Intent(this, JamService::class.java).setAction(ACTION_LET_IN).putExtra(EXTRA_REQUEST_ID, requestId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
