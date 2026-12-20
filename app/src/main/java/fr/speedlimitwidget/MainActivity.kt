package fr.speedlimitwidget

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.materialswitch.MaterialSwitch
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var statusText: TextView
    private lateinit var liveSpeedText: TextView
    private lateinit var liveLimitText: TextView
    private lateinit var liveOverspeedText: TextView
    private lateinit var startStopButton: Button
    private lateinit var startOsmandButton: Button
    private lateinit var permissionsText: TextView
    private lateinit var grantLocationButton: Button
    private lateinit var grantBackgroundButton: Button
    private lateinit var toleranceSpinner: Spinner
    private lateinit var reminderSpinner: Spinner
    private lateinit var bubbleSwitch: MaterialSwitch
    private lateinit var bubbleText: TextView
    private var bubbleTextDefaultColor = 0
    private var updatingBubbleSwitch = false
    private var pendingBubbleEnable = false
    private var openOsmAndAfterOverlay = false
    private lateinit var widgetText: TextView
    private lateinit var configureWidgetButton: Button
    private lateinit var diagnosticText: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshState()
            handler.postDelayed(this, REFRESH_INTERVAL_MS)
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshState()
    }

    private val overlayLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val resumeOsmAnd = openOsmAndAfterOverlay
        openOsmAndAfterOverlay = false
        if (pendingBubbleEnable) {
            pendingBubbleEnable = false
            if (Settings.canDrawOverlays(this)) {
                prefs.bubbleEnabled = true
                notifyServiceBubble()
            }
        }
        if (resumeOsmAnd && Settings.canDrawOverlays(this)) {
            startMonitoringAndOpenOsmAnd()
        }
        refreshState()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)

        bindViews()
        setupSpinners()

        startStopButton.setOnClickListener { onStartStopClicked() }
        startOsmandButton.setOnClickListener { startMonitoringAndOpenOsmAnd() }
        grantLocationButton.setOnClickListener { ensureStartPermissions() }
        grantBackgroundButton.setOnClickListener { requestBackgroundLocation() }
        bubbleSwitch.setOnCheckedChangeListener { _, checked -> onBubbleToggled(checked) }
        configureWidgetButton.setOnClickListener { onConfigureWidgetClicked() }

        findViewById<TextView>(R.id.versionText).text = getString(
            R.string.version_format,
            BuildConfig.VERSION_NAME,
            BuildConfig.VERSION_CODE
        )

        if (savedInstanceState == null) {
            handleStartIntent(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        handler.post(refreshRunnable)
    }

    override fun onPause() {
        handler.removeCallbacks(refreshRunnable)
        super.onPause()
    }

    private fun bindViews() {
        statusText = findViewById(R.id.statusText)
        liveSpeedText = findViewById(R.id.liveSpeedText)
        liveLimitText = findViewById(R.id.liveLimitText)
        liveOverspeedText = findViewById(R.id.liveOverspeedText)
        startStopButton = findViewById(R.id.startStopButton)
        startOsmandButton = findViewById(R.id.startOsmandButton)
        permissionsText = findViewById(R.id.permissionsText)
        grantLocationButton = findViewById(R.id.grantLocationButton)
        grantBackgroundButton = findViewById(R.id.grantBackgroundButton)
        toleranceSpinner = findViewById(R.id.toleranceSpinner)
        reminderSpinner = findViewById(R.id.reminderSpinner)
        bubbleSwitch = findViewById(R.id.bubbleSwitch)
        bubbleText = findViewById(R.id.bubbleText)
        bubbleTextDefaultColor = bubbleText.currentTextColor
        widgetText = findViewById(R.id.widgetText)
        configureWidgetButton = findViewById(R.id.configureWidgetButton)
        diagnosticText = findViewById(R.id.diagnosticText)
    }

    private fun setupSpinners() {
        val toleranceAdapter = ArrayAdapter.createFromResource(
            this,
            R.array.tolerance_options,
            android.R.layout.simple_spinner_item
        )
        toleranceAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        toleranceSpinner.adapter = toleranceAdapter
        toleranceSpinner.setSelection(TOLERANCE_VALUES.indexOf(prefs.toleranceKmh).coerceAtLeast(0))
        toleranceSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                prefs.toleranceKmh = TOLERANCE_VALUES[position]
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val reminderAdapter = ArrayAdapter.createFromResource(
            this,
            R.array.reminder_options,
            android.R.layout.simple_spinner_item
        )
        reminderAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        reminderSpinner.adapter = reminderAdapter
        reminderSpinner.setSelection(REMINDER_VALUES.indexOf(prefs.reminderIntervalSec).coerceAtLeast(0))
        reminderSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                prefs.reminderIntervalSec = REMINDER_VALUES[position]
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun onStartStopClicked() {
        if (prefs.readState().monitoring) {
            SpeedMonitorService.stop(this)
            refreshState()
            return
        }
        if (!hasFineLocation()) {
            ensureStartPermissions()
            return
        }
        // Les notifications sont demandees si besoin, sans bloquer le demarrage.
        ensureStartPermissions()
        SpeedMonitorService.start(this)
        refreshState()
    }

    /** Retourne vrai si la localisation precise et les notifications sont deja accordees. */
    private fun ensureStartPermissions(): Boolean {
        val missing = ArrayList<String>()
        if (!hasFineLocation()) {
            missing.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (!hasNotificationPermission()) {
            missing.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (missing.isEmpty()) return true
        permissionLauncher.launch(missing.toTypedArray())
        return false
    }

    /** Traite l'extra du raccourci lanceur « OsmAnd + bulle ». */
    private fun handleStartIntent(intent: Intent?) {
        if (intent == null) return
        val requested = intent.getBooleanExtra(EXTRA_START_AND_OPEN_OSMAND, false) ||
            intent.getStringExtra(EXTRA_START_AND_OPEN_OSMAND) == "true"
        if (!requested) return
        intent.removeExtra(EXTRA_START_AND_OPEN_OSMAND)
        startMonitoringAndOpenOsmAnd()
    }

    /** Active la bulle, demarre le suivi si besoin puis ouvre OsmAnd. */
    private fun startMonitoringAndOpenOsmAnd() {
        val launchIntent = osmAndLaunchIntent()
        if (launchIntent == null) {
            refreshState()
            return
        }
        if (!ensureBubbleReady()) return
        if (!ensureStartPermissions()) return
        if (!prefs.readState().monitoring) {
            SpeedMonitorService.start(this)
        }
        try {
            startActivity(launchIntent)
        } catch (_: RuntimeException) {
            refreshState()
            return
        }
        finish()
    }

    /** Retourne vrai si la bulle est operationnelle ; sinon declenche la demande d'autorisation. */
    private fun ensureBubbleReady(): Boolean {
        if (!Settings.canDrawOverlays(this)) {
            pendingBubbleEnable = true
            openOsmAndAfterOverlay = true
            requestOverlayPermission()
            return false
        }
        if (!prefs.bubbleEnabled) {
            prefs.bubbleEnabled = true
            notifyServiceBubble()
        }
        return true
    }

    private fun osmAndLaunchIntent(): Intent? =
        OSMAND_PACKAGES.firstNotNullOfOrNull { packageManager.getLaunchIntentForPackage(it) }

    private fun requestBackgroundLocation() {
        permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
    }

    private fun hasFineLocation(): Boolean =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    private fun hasBackgroundLocation(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

    private fun hasNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

    private fun refreshState() {
        val runtime = prefs.readState()
        statusText.setText(if (runtime.monitoring) R.string.status_running else R.string.status_stopped)
        statusText.setTextColor(ContextCompat.getColor(this, statusColor(runtime)))
        startStopButton.setText(
            if (runtime.monitoring) R.string.stop_monitoring else R.string.start_monitoring
        )

        val hasFreshFix = runtime.monitoring && runtime.lastUpdateMs > 0L &&
            !RuntimePresentation.isStale(runtime, System.currentTimeMillis())
        if (hasFreshFix) {
            liveSpeedText.text = getString(R.string.live_speed_format, runtime.speedKmh)
            liveLimitText.text = runtime.limitKmh?.let { getString(R.string.live_limit_format, it) }
                ?: getString(R.string.live_limit_unknown)
        } else {
            liveSpeedText.setText(R.string.live_speed_unknown)
            liveLimitText.setText(R.string.live_limit_unknown)
        }

        if (runtime.monitoring && runtime.state == AlertState.OVERSPEED) {
            liveOverspeedText.text = getString(R.string.live_overspeed_format, runtime.overspeedKmh)
            liveOverspeedText.visibility = View.VISIBLE
        } else {
            liveOverspeedText.visibility = View.GONE
        }

        refreshPermissions()
        refreshBubbleSection()
        refreshWidgetSection()
        refreshDiagnostic(runtime)
        refreshOsmAndAction()
    }

    /** Le bouton d'ouverture d'OsmAnd n'a de sens que si OsmAnd est installe. */
    private fun refreshOsmAndAction() {
        startOsmandButton.visibility = if (isOsmAndInstalled()) View.VISIBLE else View.GONE
    }

    /** Etat reel de la chaine : GPS, tuiles OSM locales, bulle et presence d'OsmAnd. */
    private fun refreshDiagnostic(runtime: RuntimeState) {
        val nowMs = System.currentTimeMillis()
        val lines = ArrayList<String>()

        lines.add(
            when {
                !runtime.monitoring -> getString(R.string.diag_gps_stopped)
                runtime.lastUpdateMs <= 0L || RuntimePresentation.isStale(runtime, nowMs) ->
                    getString(R.string.diag_gps_waiting)
                else -> {
                    val ageSec = ((nowMs - runtime.lastUpdateMs) / 1000L).coerceAtLeast(0L)
                    getString(R.string.diag_gps_age_format, ageSec)
                }
            }
        )

        val tileCount = countLocalTiles()
        lines.add(
            if (tileCount == 0) {
                getString(R.string.diag_tiles_none)
            } else {
                getString(R.string.diag_tiles_format, tileCount)
            }
        )

        lines.add(
            when {
                !Settings.canDrawOverlays(this) -> getString(R.string.diag_overlay_permission_missing)
                !prefs.bubbleEnabled -> getString(R.string.diag_overlay_disabled)
                !runtime.monitoring -> getString(R.string.diag_overlay_waiting)
                else -> getString(R.string.diag_overlay_active)
            }
        )

        lines.add(
            if (isOsmAndInstalled()) {
                getString(R.string.diag_osmand_installed)
            } else {
                getString(R.string.diag_osmand_missing)
            }
        )
        lines.add(getString(R.string.diag_link_none))

        diagnosticText.text = lines.joinToString("\n")
    }

    private fun countLocalTiles(): Int {
        val dir = File(filesDir, "tiles")
        val files = dir.listFiles { file ->
            file.isFile && file.name.startsWith("tile_") && file.name.endsWith(".json")
        }
        return files?.size ?: 0
    }

    private fun isOsmAndInstalled(): Boolean = OSMAND_PACKAGES.any { isPackageInstalled(it) }

    private fun isPackageInstalled(packageName: String): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0)
        }
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun refreshBubbleSection() {
        val overlays = Settings.canDrawOverlays(this)
        val checked = (prefs.bubbleEnabled || pendingBubbleEnable) && overlays
        updatingBubbleSwitch = true
        bubbleSwitch.isChecked = checked
        updatingBubbleSwitch = false
        if (overlays) {
            bubbleText.setText(R.string.bubble_description)
            bubbleText.setTextColor(bubbleTextDefaultColor)
        } else {
            bubbleText.setText(R.string.bubble_permission_missing)
            bubbleText.setTextColor(ContextCompat.getColor(this, R.color.state_unknown))
        }
    }

    private fun onBubbleToggled(checked: Boolean) {
        if (updatingBubbleSwitch) return
        if (!checked) {
            pendingBubbleEnable = false
            prefs.bubbleEnabled = false
            notifyServiceBubble()
            refreshState()
            return
        }
        if (Settings.canDrawOverlays(this)) {
            prefs.bubbleEnabled = true
            notifyServiceBubble()
            refreshState()
        } else {
            pendingBubbleEnable = true
            requestOverlayPermission()
        }
    }

    private fun requestOverlayPermission() {
        val packageUri = Uri.parse("package:$packageName")
        val launched = try {
            overlayLauncher.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri))
            true
        } catch (_: RuntimeException) {
            false
        }
        if (launched) return
        try {
            overlayLauncher.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
        } catch (_: RuntimeException) {
            pendingBubbleEnable = false
            refreshState()
        }
    }

    private fun notifyServiceBubble() {
        if (prefs.readState().monitoring) {
            SpeedMonitorService.refreshBubble(this)
        }
    }

    private fun statusColor(runtime: RuntimeState): Int {
        if (!runtime.monitoring) return R.color.state_stopped
        return when (runtime.state) {
            AlertState.OK -> R.color.state_ok
            AlertState.OVERSPEED -> R.color.state_overspeed
            AlertState.UNKNOWN_LIMIT -> R.color.state_unknown
            AlertState.STOPPED -> R.color.state_stopped
        }
    }

    private fun refreshPermissions() {
        val fine = hasFineLocation()
        val background = hasBackgroundLocation()
        when {
            !fine -> {
                permissionsText.setText(R.string.permissions_missing)
                grantLocationButton.visibility = View.VISIBLE
                grantBackgroundButton.visibility = View.GONE
            }
            !background -> {
                permissionsText.setText(R.string.permissions_background_missing)
                grantLocationButton.visibility = View.GONE
                grantBackgroundButton.visibility = View.VISIBLE
            }
            else -> {
                permissionsText.setText(R.string.permissions_granted)
                grantLocationButton.visibility = View.GONE
                grantBackgroundButton.visibility = View.GONE
            }
        }
        val colorRes = if (fine && background) R.color.state_ok else R.color.state_unknown
        permissionsText.setTextColor(ContextCompat.getColor(this, colorRes))
    }

    private fun widgetIds(): IntArray =
        AppWidgetManager.getInstance(this)
            .getAppWidgetIds(ComponentName(this, SpeedWidgetProvider::class.java))

    private fun refreshWidgetSection() {
        val hasWidgets = widgetIds().isNotEmpty()
        widgetText.visibility = if (hasWidgets) View.GONE else View.VISIBLE
        configureWidgetButton.isEnabled = hasWidgets
    }

    private fun onConfigureWidgetClicked() {
        val ids = widgetIds()
        if (ids.isEmpty()) {
            refreshWidgetSection()
            return
        }
        if (ids.size == 1) {
            openWidgetConfig(ids[0])
            return
        }
        val labels = ids.mapIndexed { index, _ ->
            getString(R.string.widget_entry_format, index + 1)
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.widget_config_title)
            .setItems(labels) { _, which -> openWidgetConfig(ids[which]) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun openWidgetConfig(appWidgetId: Int) {
        val intent = Intent(this, WidgetConfigActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        startActivity(intent)
    }

    companion object {
        private const val REFRESH_INTERVAL_MS = 1000L
        private val TOLERANCE_VALUES = intArrayOf(0, 5, 10)
        private val REMINDER_VALUES = intArrayOf(2, 5, 10, 15, 20, 30, 60, 0)
        private val OSMAND_PACKAGES = listOf("net.osmand.plus", "net.osmand")
        private const val EXTRA_START_AND_OPEN_OSMAND = "fr.speedlimitwidget.extra.START_AND_OPEN_OSMAND"
    }
}
