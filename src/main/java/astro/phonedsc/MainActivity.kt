package astro.phonedsc

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Locale

/**
 * @brief The app's only screen: start/stop and calibrate buttons and a live read-out, red on black for night use.
 *
 * The screen only displays; the work happens in DscService, which keeps
 * running after you switch to SkySafari.
 */
class MainActivity : Activity() {
    private lateinit var startStop: Button
    private lateinit var calibrate: Button
    private lateinit var readout: TextView
    private var calibrationProblem: String? = null
    private val handler = Handler(Looper.getMainLooper())

    /// Refreshes the screen five times per second while it is visible.
    private val refresh = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 200)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startStop = Button(this).apply { setOnClickListener { toggleService() } }
        calibrate = Button(this).apply { setOnClickListener { toggleCalibration() } }
        readout = TextView(this).apply {
            setTextColor(Color.RED)
            typeface = Typeface.MONOSPACE
            textSize = 16f
            setPadding(32, 32, 32, 32)
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true // keeps the content clear of the status and navigation bars
            setBackgroundColor(Color.BLACK)
            addView(startStop)
            addView(calibrate)
            addView(readout)
        })
        // Android 13+ hides the service's notification unless notifications are allowed.
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
    }

    override fun onResume() {
        super.onResume()
        handler.post(refresh)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refresh)
    }

    /// Starts the DSC service if it is stopped, stops it otherwise.
    private fun toggleService() {
        val intent = Intent(this, DscService::class.java)
        if (DscService.running == null) startForegroundService(intent) else stopService(intent)
    }

    /// Starts the calibration swing, or finishes it and keeps any problem to show.
    private fun toggleCalibration() {
        val tracker = DscService.running?.tracker ?: return
        if (tracker.swingDegrees == null) {
            calibrationProblem = null
            tracker.startCalibration()
        } else {
            calibrationProblem = tracker.finishCalibration()
        }
    }

    /// Shows the service state, the SkySafari settings, the tube's live angles and the calibration.
    private fun render() {
        val service = DscService.running
        val swing = service?.tracker?.swingDegrees
        startStop.text = if (service == null) "Start" else "Stop"
        calibrate.isEnabled = service != null
        calibrate.text = if (swing == null) "Calibrate" else "Done (%.0f° swung)".format(Locale.US, swing)
        readout.text = when {
            service == null -> "Stopped."
            service.problem != null -> service.problem
            else -> listOfNotNull(
                "SkySafari: Basic Encoder System",
                "Address  ${addresses()}",
                "Port     ${DscService.PORT}",
                "Steps    ${BBoxServer.STEPS} (both axes)",
                "Clients  ${service.server.clientCount}",
                "",
                "Altitude ${degrees(service.tracker.altitude)}",
                "Azimuth  ${degrees(service.tracker.azimuth)}",
                "",
                calibrationStatus(service.tracker),
                calibrationProblem,
            ).joinToString("\n")
        }
    }

    /**
     * @brief Describes the calibration swing in progress, or the stored calibration.
     * @param tracker the running orientation tracker.
     * @return one line of text for the read-out.
     */
    private fun calibrationStatus(tracker: OrientationTracker): String {
        if (tracker.swingDegrees != null) {
            return "Calibrating: swing the tube from near horizontal to about 45° and back, " +
                "keeping azimuth still, then tap Done."
        }
        val error = tracker.mountingError ?: return "Not calibrated: top edge assumed parallel to the tube."
        return "Calibrated: top edge turned %.2f° sideways from the tube.".format(Locale.US, error)
    }

    /// Formats an angle with two decimals, e.g. " 35.42°".
    private fun degrees(value: Double) = "%7.2f°".format(Locale.US, value)

    /// Lists this phone's IPv4 addresses; use 127.0.0.1 when SkySafari runs on this phone.
    private fun addresses() = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>()
        .joinToString { it.hostAddress ?: "?" }
}
