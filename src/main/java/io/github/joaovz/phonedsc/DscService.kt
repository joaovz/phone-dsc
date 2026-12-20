package io.github.joaovz.phonedsc

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager

/**
 * Foreground service that runs the orientation tracker and the BBox server.
 *
 * Android stops sending continuous sensor data to apps in the background. A
 * foreground service (the one with the persistent notification) does not count
 * as background, so the DSC keeps working while SkySafari is in front. A partial
 * wake lock keeps the sensors running if the screen turns off, so the gyroscope
 * keeps following the tube.
 */
class DscService : Service() {
    /** Source of the tube's altitude and azimuth. */
    lateinit var tracker: OrientationTracker
        private set

    /** Server SkySafari connects to. */
    lateinit var server: BBoxServer
        private set

    private var sensorMissing = false
    private lateinit var wakeLock: PowerManager.WakeLock

    /** Why the DSC is not working, or null if it is. */
    val problem: String?
        get() = when {
            sensorMissing -> "This phone has no gyroscope-based rotation sensor."
            server.error != null -> "Cannot open port $PORT: ${server.error}"
            else -> null
        }

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION_ID, buildNotification())
        tracker = OrientationTracker(this)
        server = BBoxServer(PORT, tracker)
        sensorMissing = !tracker.start()
        server.start()
        wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PhoneDSC:sensors")
            .apply { acquire() }
        running = this
    }

    override fun onDestroy() {
        running = null
        server.stop()
        tracker.stop()
        wakeLock.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * Builds the persistent notification a foreground service must show.
     * @return the notification; tapping it opens the app.
     */
    private fun buildNotification(): Notification {
        val channel = NotificationChannel(CHANNEL_ID, "DSC server", NotificationManager.IMPORTANCE_LOW)
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFFF5A5A.toInt()) // the icon's red, used by Android for the notification's accent
            .setContentTitle("Phone DSC running")
            .setContentText("Port $PORT, ${BBoxServer.STEPS} steps per revolution")
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    companion object {
        /** TCP port SkySafari connects to (its default for Wi-Fi telescopes). */
        const val PORT = 4030
        private const val CHANNEL_ID = "dsc"
        private const val NOTIFICATION_ID = 1

        /** The running service, or null when stopped; MainActivity reads it for its display. */
        @Volatile var running: DscService? = null
            private set
    }
}
