package astro.phonedsc

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.TypefaceSpan
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Locale

/**
 * The app's only screen: server, pointing and calibration cards, night mode, help and about.
 *
 * The screen only displays and forwards taps; the work happens in DscService,
 * which keeps running after you switch to SkySafari. While the screen is
 * visible it refreshes five times per second; hidden, it does nothing.
 */
class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("ui", MODE_PRIVATE) }
    private lateinit var ui: Ui
    private var panel = Panel.NONE
    private var backCaught = false // whether closePanel is registered (Android 13+)
    private var calibrationProblem: String? = null
    private var shownRunning: Boolean? = null // service state the start/stop button shows
    private var wifiAddresses = ""
    private var addressesReadAt = 0L

    // Views that render() updates
    private lateinit var statusDot: View
    private lateinit var statusTitle: TextView
    private lateinit var statusDetail: TextView
    private lateinit var startStop: Button
    private lateinit var wifi: TextView
    private lateinit var altitude: TextView
    private lateinit var azimuth: TextView
    private lateinit var calibrationChip: TextView
    private lateinit var calibrationText: TextView
    private lateinit var progress: View
    private lateinit var progressFill: View
    private lateinit var progressLabel: TextView
    private lateinit var progressHint: TextView
    private lateinit var calibrateRow: View
    private lateinit var calibrate: Button
    private lateinit var finishRow: View
    private lateinit var done: Button
    private lateinit var panelLayer: View // dimmed layer holding the help and about panels ("overlay" would clash with View.overlay)
    private lateinit var helpCard: View
    private lateinit var aboutCard: View

    /** Which panel covers the screen. */
    private enum class Panel { NONE, HELP, ABOUT }

    /** Android 13+: closes the open panel on back. Created only there, so older Androids never load the class. */
    private val closePanel by lazy { OnBackInvokedCallback { show(Panel.NONE) } }

    /** Refreshes the screen five times per second while it is visible. */
    private val refresh = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 200)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        panel = savedInstanceState?.getString("panel")?.let(Panel::valueOf) ?: Panel.NONE
        buildScreen()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("panel", panel.name) // survives the rebuild when the system theme changes
    }

    override fun onResume() {
        super.onResume()
        handler.post(refresh)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refresh)
    }

    /**
     * Before Android 13, back arrives as a key: it closes an open panel before leaving the app.
     * @param keyCode the key released.
     * @param event   the key event.
     * @return true if the key was handled here.
     */
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (Build.VERSION.SDK_INT < 33 && keyCode == KeyEvent.KEYCODE_BACK && panel != Panel.NONE) {
            show(Panel.NONE)
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    /** Builds the whole screen in the current theme: red night mode, or the phone's light or dark theme. */
    private fun buildScreen() {
        val night = prefs.getBoolean("night", false)
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        ui = Ui(this, if (night) Palette.NIGHT else if (systemDark) Palette.DARK else Palette.LIGHT)
        val p = ui.p
        shownRunning = null

        val header = ui.stack(false, 4,
            ui.text(22f, p.text, ui.medium, "Phone DSC").grow(),
            ui.iconButton(R.drawable.ic_moon, "Night mode", night) { toggleNight() },
            ui.iconButton(R.drawable.ic_help, "Help", null) { show(Panel.HELP) },
        ).apply { setPadding(ui.dp(4), 0, 0, 0) }

        statusDot = ui.dot(p.accent)
        statusTitle = ui.text(17f, p.text, ui.medium)
        statusDetail = ui.text(14f, p.text2).apply { minLines = 2 } // the card keeps its size as the status changes
        startStop = ui.button("Start", ButtonStyle.FILLED) { toggleService() }
        wifi = ui.text(12f, p.text2)
        val serverCard = ui.card(14,
            ui.stack(false, 12,
                ui.stack(true, 2, ui.stack(false, 8, statusDot, statusTitle), statusDetail).grow(),
                startStop),
            ui.divider(),
            ui.columns(16,
                ui.stack(true, 3, ui.label("Address"), ui.text(15f, p.text, Typeface.MONOSPACE, "127.0.0.1"), wifi),
                ui.field("Port", DscService.PORT.toString())),
            ui.columns(16,
                ui.field("SkySafari mode", "Basic Encoder", mono = false),
                ui.field("Steps per turn", BBoxServer.STEPS.toString())),
        )

        altitude = ui.readout()
        azimuth = ui.readout()
        val pointingCard = ui.card(0, ui.columns(16,
            ui.stack(true, 4, ui.label("Altitude"), altitude, ui.text(12f, p.text2, value = "above the horizon")),
            ui.stack(true, 4, ui.label("Azimuth"), azimuth, ui.text(12f, p.text2, value = "relative, arbitrary zero")),
        ))

        calibrationChip = ui.chip("")
        calibrationText = ui.text(14f, p.text2).apply { setLineSpacing(0f, 1.3f) }
        progressFill = View(this).apply { background = ui.shape(p.accent, 4) }
        val track = LinearLayout(this).apply {
            background = ui.shape(p.track, 4)
            weightSum = 1f // the fill's weight is then the fraction of the bar it covers
            addView(progressFill, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0f))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(8))
        }
        progressLabel = ui.text(13f, p.text, Typeface.MONOSPACE)
        progressHint = ui.text(13f, p.text2, ui.medium)
        progress = ui.stack(true, 8, track, ui.stack(false, 8, progressLabel.grow(), progressHint))
        calibrate = ui.button("Calibrate", ButtonStyle.FILLED) {
            calibrationProblem = null
            DscService.running?.tracker?.startCalibration()
            render()
        }
        done = ui.button("Done", ButtonStyle.FILLED) {
            calibrationProblem = DscService.running?.tracker?.finishCalibration()
            render()
        }
        val cancel = ui.button("Cancel", ButtonStyle.TEXT) {
            DscService.running?.tracker?.cancelCalibration()
            render()
        }
        calibrateRow = ui.stack(false, 8, calibrate)
        finishRow = ui.stack(false, 8, cancel, done).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        val calibrationCard = ui.card(12,
            ui.stack(false, 12, ui.text(17f, p.text, ui.medium, "Calibration").grow(), calibrationChip),
            calibrationText, progress, calibrateRow, finishRow,
        )

        helpCard = panelCard(
            ui.text(20f, p.text, ui.medium, "How to use"),
            helpStep(1, "Mount.", "Fix the phone on the telescope tube, screen up, with its top edge toward the sky end."),
            helpStep(2, "Start.", "Tap Start. A notification shows while the app runs, so you can switch to SkySafari."),
            helpStep(3, "Calibrate.", "Once per mounting: tap Calibrate, swing the telescope from near horizontal up to " +
                "45° or more and back, keeping azimuth still, then tap Done."),
            helpStep(4, "Connect SkySafari.", "Choose Basic Encoder System, Alt-Az Push-To, Wi-Fi address 127.0.0.1, " +
                "port ${DscService.PORT}. Turn off automatic encoder steps and enter ${BBoxServer.STEPS} for both axes. " +
                "Save this as a SkySafari preset to reuse it next time."),
            helpStep(5, "Align.", "Point the telescope at a known star and align on it in SkySafari; one star is enough. " +
                "Azimuth drifts slowly, so before each new target, restart the alignment on a star near it."),
            paragraph("The moon button turns the red night colors on and off."),
            buttonRow(ui.button("About", ButtonStyle.TEXT) { show(Panel.ABOUT) }, ui.button("Got it", ButtonStyle.TEXT) { show(Panel.NONE) }),
        )
        aboutCard = panelCard(
            ui.text(20f, p.text, ui.medium, "About Phone DSC"),
            paragraph("Phone DSC turns your phone into digital setting circles (DSC) for SkySafari. DSCs are angle sensors " +
                "on a telescope's two axes that tell a planetarium app where the telescope points, so you can push it to " +
                "any object. Here the phone itself is the sensor: its gyroscope and accelerometer measure the telescope's " +
                "altitude and azimuth, and the app reports them to SkySafari as a basic encoder system. It doesn't use " +
                "the compass, which metal and motors disturb; the price is a slow drift in azimuth, which re-aligning on " +
                "a star near each target removes."),
            ui.text(14f, p.text2, value = "Version ${BuildConfig.VERSION_NAME}"),
            buttonRow(ui.button("GitHub page", ButtonStyle.TEXT) { openRepo() }, ui.button("Got it", ButtonStyle.TEXT) { show(Panel.NONE) }),
        )
        panelLayer = FrameLayout(this).apply {
            setBackgroundColor(p.scrim)
            setOnClickListener { show(Panel.NONE) } // tapping outside the panel closes it
            val margin = ui.dp(20)
            // Each panel fits a portrait screen without scrolling; the scroll view only matters in landscape.
            addView(ScrollView(this@MainActivity).apply { addView(ui.stack(true, 0, helpCard, aboutCard)) },
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
                    .apply { setMargins(margin, margin, margin, margin) })
        }

        val content = ui.stack(true, 12, header, serverCard, pointingCard, calibrationCard).apply {
            setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(24))
        }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(p.bg)
            fitsSystemWindows = true // keeps the content clear of the status and navigation bars
            addView(ScrollView(this@MainActivity).apply { addView(content) })
            addView(panelLayer)
        })
        show(panel)
        styleSystemBars(p)
        render()
    }

    /** Updates the live parts of the screen from the service. */
    private fun render() {
        val p = ui.p
        val service = DscService.running
        val tracker = service?.tracker

        // Server card
        (statusDot.background as GradientDrawable).setColor(if (service == null) p.outlineStrong else p.accent)
        statusTitle.text = if (service == null) "Stopped" else "Running"
        val sinceQuery = service?.server?.lastQueryNanos?.let { (System.nanoTime() - it) / 1_000_000_000 } // seconds
        statusDetail.text = when {
            service == null -> "Tap Start, then connect SkySafari"
            service.problem != null -> service.problem
            sinceQuery == null -> "Waiting for SkySafari"
            sinceQuery < 3 -> "SkySafari connected" // a reading in the last 3 s counts as connected
            sinceQuery < 60 -> "Last SkySafari reading $sinceQuery s ago"
            else -> "Last SkySafari reading ${sinceQuery / 60} min ago"
        }
        if (shownRunning != (service != null)) { // restyle only on change: it creates new drawables
            shownRunning = service != null
            startStop.text = if (service == null) "Start" else "Stop"
            ui.restyle(startStop, if (service == null) ButtonStyle.FILLED else ButtonStyle.OUTLINED)
        }
        val now = SystemClock.elapsedRealtime()
        if (now - addressesReadAt > 5000) { // addresses rarely change: read them every 5 s, not 5 times a second
            wifiAddresses = wifiAddresses()
            addressesReadAt = now
        }
        wifi.text = "Wi-Fi $wifiAddresses"
        wifi.visibility = visibleIf(wifiAddresses.isNotEmpty())

        // Pointing card
        altitude.text = degrees(tracker?.altitude)
        azimuth.text = degrees(tracker?.azimuth)

        // Calibration card
        val swing = tracker?.swingDegrees
        val mounting = tracker?.mountingError
        val chip = when {
            swing != null -> "In progress"
            mounting != null -> "Calibrated"
            else -> "Not calibrated"
        }
        if (calibrationChip.text.toString() != chip) { // the icon is loaded only on change
            calibrationChip.text = chip
            calibrationChip.setCompoundDrawablesRelativeWithIntrinsicBounds(if (chip == "Calibrated") R.drawable.ic_check else 0, 0, 0, 0)
        }
        calibrationChip.visibility = visibleIf(tracker != null)
        calibrationText.text = when {
            tracker == null -> "Start the server to calibrate."
            swing != null -> "Swing the telescope from near horizontal up to 45° or more and back. Keep azimuth still."
            else -> calibrationProblem
                ?: mounting?.let { "Top edge turned %.2f° sideways from the telescope tube. Calibrate again after remounting the phone.".format(Locale.US, it) }
                ?: "The top edge is assumed parallel to the telescope tube. Calibrate to measure it."
        }
        progress.visibility = visibleIf(swing != null)
        finishRow.visibility = visibleIf(swing != null)
        calibrateRow.visibility = visibleIf(swing == null)
        calibrate.isEnabled = tracker != null
        calibrate.alpha = if (tracker != null) 1f else 0.4f
        if (swing != null) {
            val enough = swing >= OrientationTracker.MIN_SWING
            (progressFill.layoutParams as LinearLayout.LayoutParams).weight =
                (swing / OrientationTracker.MIN_SWING).coerceAtMost(1.0).toFloat()
            progressFill.requestLayout()
            progressLabel.text = "${swing.toInt()}° swung" // rounded down, so it never shows 90° before Done unlocks
            progressHint.text = if (enough) "Enough – tap Done" else "${OrientationTracker.MIN_SWING.toInt()}° needed"
            progressHint.setTextColor(if (enough) p.accent else p.text2)
            done.isEnabled = enough
            done.alpha = if (enough) 1f else 0.4f
        }
    }

    /** Starts the DSC service if it is stopped, stops it otherwise. */
    private fun toggleService() {
        when {
            DscService.running != null -> stopService(Intent(this, DscService::class.java))
            // Android 13+ hides the service's notification unless notifications are allowed: ask first.
            Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED ->
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
            else -> startDsc()
        }
    }

    /** Starts the DSC once the notification permission is answered: it works either way, only the notification needs it. */
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) =
        startDsc()

    /** Starts the DSC service. */
    private fun startDsc() {
        startForegroundService(Intent(this, DscService::class.java))
    }

    /** Switches the red night colors on or off and rebuilds the screen in the new theme. */
    private fun toggleNight() {
        prefs.edit().putBoolean("night", !prefs.getBoolean("night", false)).apply()
        buildScreen()
    }

    /** Shows one panel over the screen, or none. */
    private fun show(shown: Panel) {
        // Android 13+: catch back only while a panel is open; otherwise the system leaves the app, with its back animation.
        if (Build.VERSION.SDK_INT >= 33 && (shown != Panel.NONE) != backCaught) {
            backCaught = shown != Panel.NONE
            if (backCaught) onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, closePanel)
            else onBackInvokedDispatcher.unregisterOnBackInvokedCallback(closePanel)
        }
        panel = shown
        panelLayer.visibility = visibleIf(shown != Panel.NONE)
        helpCard.visibility = visibleIf(shown == Panel.HELP)
        aboutCard.visibility = visibleIf(shown == Panel.ABOUT)
    }

    /** Opens the project's GitHub page in the browser; without a browser, nothing happens. */
    private fun openRepo() {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(REPO_URL))) }
    }

    /**
     * Colors the status and navigation bars to match the theme.
     * @param p theme colors.
     */
    @Suppress("DEPRECATION") // the only way before Android 11; Android 15+ ignores the bar colors and draws the app behind them
    private fun styleSystemBars(p: Palette) {
        window.statusBarColor = p.bg
        window.navigationBarColor = p.bg
        if (Build.VERSION.SDK_INT >= 30) {
            val lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (p.light) lightBars else 0, lightBars)
        } else {
            window.decorView.systemUiVisibility =
                if (p.light) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
        }
    }

    /**
     * One numbered help step: the first words in the main text color, the rest dimmer.
     * @param number step number.
     * @param lead   first words, highlighted.
     * @param body   rest of the step.
     * @return the text view.
     */
    private fun helpStep(number: Int, lead: String, body: String): TextView {
        val highlighted = SpannableString(lead).apply {
            setSpan(ForegroundColorSpan(ui.p.text), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(TypefaceSpan("sans-serif-medium"), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return ui.text(14f, ui.p.text2, value = TextUtils.concat("$number.  ", highlighted, " $body"))
            .apply { setLineSpacing(0f, 1.3f) }
    }

    /**
     * Rounded card for the help or about panel; taps on it don't close the panel.
     * @param children the views, top to bottom.
     * @return the card.
     */
    private fun panelCard(vararg children: View) = ui.card(14, *children).apply {
        background = ui.shape(ui.p.surface, 24, ui.p.outline)
        isClickable = true
    }

    /** Body text of a panel. */
    private fun paragraph(value: String) = ui.text(14f, ui.p.text2, value = value).apply { setLineSpacing(0f, 1.3f) }

    /** Row with one button at each end. */
    private fun buttonRow(left: View, right: View) = ui.stack(false, 0, left, View(this).grow(), right)

    /** VISIBLE or GONE. */
    private fun visibleIf(shown: Boolean) = if (shown) View.VISIBLE else View.GONE

    /** Formats an angle with two decimals, or a dash when there is no reading. */
    private fun degrees(value: Double?) = if (value == null || value.isNaN()) "–" else "%.2f°".format(Locale.US, value)

    /** Lists this phone's Wi-Fi and hotspot IPv4 addresses, for SkySafari running on another device. */
    private fun wifiAddresses() = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        .filter { it.name.startsWith("wlan") || it.name.startsWith("swlan") || it.name.startsWith("ap") }
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>()
        .joinToString { it.hostAddress ?: "?" }

    companion object {
        private const val REPO_URL = "https://github.com/joaovz/phone-dsc"
    }
}
