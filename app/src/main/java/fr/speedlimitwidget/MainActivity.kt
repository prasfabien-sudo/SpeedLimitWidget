package fr.speedlimitwidget

import android.Manifest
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
import java.text.DateFormat
import java.util.Date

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
    private lateinit var feedbackSpinner: Spinner
    private var feedbackPlayer: AlertFeedbackPlayer? = null
    private lateinit var bubbleSwitch: MaterialSwitch
    private lateinit var bubbleText: TextView
    private var bubbleTextDefaultColor = 0
    private var updatingBubbleSwitch = false
    private var pendingBubbleEnable = false
    private var openOsmAndAfterOverlay = false
    private lateinit var diagnosticText: TextView
    private lateinit var tilesStatusText: TextView
    private lateinit var removeTilesButton: Button
    private lateinit var updateTilesButton: Button
    private lateinit var tilesUpdateProgress: View
    private lateinit var tilesUpdateProgressText: TextView
    private lateinit var tilesAutoSwitch: MaterialSwitch
    private lateinit var tilesWifiOnlySwitch: MaterialSwitch
    private lateinit var tilesStoppedLookupSwitch: MaterialSwitch
    private lateinit var tilesInferDefaultsSwitch: MaterialSwitch
    private var updatingTileSwitches = false
    private var areasCache: List<TileArea> = emptyList()
    private var areasCacheStamp = -1L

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
        findViewById<Button>(R.id.testAlertButton).setOnClickListener { onTestAlertClicked() }
        grantLocationButton.setOnClickListener { ensureStartPermissions() }
        grantBackgroundButton.setOnClickListener { requestBackgroundLocation() }
        bubbleSwitch.setOnCheckedChangeListener { _, checked -> onBubbleToggled(checked) }
        removeTilesButton.setOnClickListener { onRemoveTilesClicked() }
        updateTilesButton.setOnClickListener { onUpdateTilesClicked() }
        tilesAutoSwitch.setOnCheckedChangeListener { _, checked -> onTileAutoToggled(checked) }
        tilesWifiOnlySwitch.setOnCheckedChangeListener { _, checked -> onTileWifiOnlyToggled(checked) }
        tilesStoppedLookupSwitch.setOnCheckedChangeListener { _, checked -> onTileStoppedLookupToggled(checked) }
        tilesInferDefaultsSwitch.setOnCheckedChangeListener { _, checked ->
            onTileInferDefaultsToggled(checked)
        }
        if (prefs.autoTileUpdate) {
            TileUpdateScheduler.schedule(this)
        }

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
        feedbackSpinner = findViewById(R.id.feedbackSpinner)
        bubbleSwitch = findViewById(R.id.bubbleSwitch)
        bubbleText = findViewById(R.id.bubbleText)
        bubbleTextDefaultColor = bubbleText.currentTextColor
        diagnosticText = findViewById(R.id.diagnosticText)
        tilesStatusText = findViewById(R.id.tilesStatusText)
        removeTilesButton = findViewById(R.id.removeTilesButton)
        updateTilesButton = findViewById(R.id.updateTilesButton)
        tilesUpdateProgress = findViewById(R.id.tilesUpdateProgress)
        tilesUpdateProgressText = findViewById(R.id.tilesUpdateProgressText)
        tilesAutoSwitch = findViewById(R.id.tilesAutoSwitch)
        tilesWifiOnlySwitch = findViewById(R.id.tilesWifiOnlySwitch)
        tilesStoppedLookupSwitch = findViewById(R.id.tilesStoppedLookupSwitch)
        tilesInferDefaultsSwitch = findViewById(R.id.tilesInferDefaultsSwitch)
    }

    private fun setupSpinners() {
        val toleranceAdapter = ArrayAdapter.createFromResource(
            this,
            R.array.tolerance_options,
            android.R.layout.simple_spinner_item
        )
        toleranceAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        toleranceSpinner.adapter = toleranceAdapter
        toleranceSpinner.setSelection(
            Prefs.TOLERANCE_VALUES.indexOf(prefs.toleranceKmh).coerceAtLeast(0)
        )
        toleranceSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                prefs.toleranceKmh = Prefs.TOLERANCE_VALUES[position]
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

        val feedbackAdapter = ArrayAdapter.createFromResource(
            this,
            R.array.feedback_options,
            android.R.layout.simple_spinner_item
        )
        feedbackAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        feedbackSpinner.adapter = feedbackAdapter
        feedbackSpinner.setSelection(
            Prefs.FEEDBACK_VALUES.indexOf(prefs.feedbackMode).coerceAtLeast(0)
        )
        feedbackSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                prefs.feedbackMode = Prefs.FEEDBACK_VALUES[position]
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    /** Joue le retour d'alerte choisi pour verifier qu'il est perceptible sur l'appareil. */
    private fun onTestAlertClicked() {
        val player = feedbackPlayer ?: AlertFeedbackPlayer(this).also { feedbackPlayer = it }
        player.play(prefs.feedbackMode)
    }

    override fun onDestroy() {
        feedbackPlayer?.release()
        feedbackPlayer = null
        super.onDestroy()
    }

    private fun onStartStopClicked() {
        if (isMonitoringActive()) {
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
        val runtime = normalizedState()
        statusText.setText(if (runtime.monitoring) R.string.status_running else R.string.status_stopped)
        statusText.setTextColor(ContextCompat.getColor(this, statusColor(runtime)))
        startStopButton.setText(
            if (runtime.monitoring) R.string.stop_monitoring else R.string.start_monitoring
        )

        val hasFreshFix = runtime.monitoring && runtime.lastUpdateMs > 0L &&
            !RuntimePresentation.isStale(runtime, System.currentTimeMillis())
        if (hasFreshFix) {
            liveSpeedText.text = getString(R.string.live_speed_format, runtime.speedKmh)
            liveLimitText.text = runtime.limitKmh?.let { limit ->
                if (runtime.limitInferred) {
                    getString(R.string.live_limit_default_format, limit)
                } else {
                    getString(R.string.live_limit_format, limit)
                }
            } ?: getString(R.string.live_limit_unknown)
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
        refreshTilesSection()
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

        val tileCount = TileStore.countTiles(this)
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

    private fun onRemoveTilesClicked() {
        if (TileUpdateRunner.isRunning() || TileStore.countTiles(this) == 0) return
        AlertDialog.Builder(this)
            .setTitle(R.string.tiles_remove_confirm_title)
            .setMessage(R.string.tiles_remove_confirm_message)
            .setPositiveButton(R.string.tiles_remove_confirm_action) { _, _ ->
                TileStore.clear(this)
                prefs.tilesLastMessage = getString(R.string.tiles_remove_done)
                prefs.tilesLastError = ""
                refreshState()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun onUpdateTilesClicked() {
        if (TileUpdateRunner.isRunning()) return
        if (prefs.hasLastPosition()) {
            TileUpdateService.start(this, prefs.lastLat, prefs.lastLon, force = true)
        } else {
            TileUpdateService.start(this, force = true)
        }
    }

    private fun onTileAutoToggled(checked: Boolean) {
        if (updatingTileSwitches) return
        prefs.autoTileUpdate = checked
        if (checked) TileUpdateScheduler.schedule(this) else TileUpdateScheduler.cancel(this)
        refreshState()
    }

    private fun onTileWifiOnlyToggled(checked: Boolean) {
        if (updatingTileSwitches) return
        prefs.tileUpdateWifiOnly = checked
        refreshState()
    }

    private fun onTileStoppedLookupToggled(checked: Boolean) {
        if (updatingTileSwitches) return
        prefs.lookupLimitWhileStopped = checked
        refreshState()
    }

    private fun onTileInferDefaultsToggled(checked: Boolean) {
        if (updatingTileSwitches) return
        prefs.inferDefaultLimits = checked
        refreshState()
    }

    /** Affiche l etat des tuiles installees, la couverture de la zone et les actions disponibles. */
    private fun refreshTilesSection() {
        val count = TileStore.countTiles(this)
        val lines = ArrayList<String>()
        lines.add(
            if (count == 0) {
                getString(R.string.tiles_status_none)
            } else {
                getString(R.string.tiles_status_count_format, count)
            }
        )
        if (prefs.hasLastPosition()) {
            val covered = TileAreas.isDiskCovered(
                loadAreas(),
                prefs.lastLat,
                prefs.lastLon,
                TileAreas.TRIGGER_MARGIN_KM
            )
            lines.add(
                getString(
                    if (covered) R.string.tiles_status_coverage_yes else R.string.tiles_status_coverage_no
                )
            )
        } else {
            lines.add(getString(R.string.tiles_status_coverage_unknown))
        }
        val lastSuccess = prefs.tilesLastSuccessMs
        lines.add(
            if (lastSuccess > 0L) {
                val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(lastSuccess))
                getString(R.string.tiles_last_update_format, time)
            } else {
                getString(R.string.tiles_last_update_never)
            }
        )
        val lastMessage = prefs.tilesLastMessage
        if (lastMessage.isNotBlank()) lines.add(lastMessage)
        val lastError = prefs.tilesLastError
        if (lastError.isNotBlank()) lines.add(getString(R.string.tiles_last_error_format, lastError))
        lines.add(getString(R.string.tiles_attribution))
        tilesStatusText.text = lines.joinToString("\n")

        val running = TileUpdateRunner.isRunning()
        removeTilesButton.isEnabled = !running && count > 0
        updateTilesButton.isEnabled = !running
        if (running) {
            updateTilesButton.visibility = View.INVISIBLE
            tilesUpdateProgress.visibility = View.VISIBLE
            val progressText = TileUpdateRunner.currentProgress()
            tilesUpdateProgressText.text = progressText.ifBlank { getString(R.string.tiles_update_running) }
        } else {
            updateTilesButton.visibility = View.VISIBLE
            tilesUpdateProgress.visibility = View.GONE
        }
        updatingTileSwitches = true
        tilesAutoSwitch.isChecked = prefs.autoTileUpdate
        tilesWifiOnlySwitch.isChecked = prefs.tileUpdateWifiOnly
        tilesWifiOnlySwitch.isEnabled = prefs.autoTileUpdate
        tilesStoppedLookupSwitch.isChecked = prefs.lookupLimitWhileStopped
        tilesInferDefaultsSwitch.isChecked = prefs.inferDefaultLimits
        updatingTileSwitches = false
    }

    private fun loadAreas(): List<TileArea> {
        val file = TileAreas.file(filesDir)
        val stamp = file.lastModified()
        if (stamp != areasCacheStamp) {
            areasCache = TileAreas.load(file)
            areasCacheStamp = stamp
        }
        return areasCache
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

    /** Vrai si le service de suivi tourne reellement dans ce processus. */
    private fun isMonitoringActive(): Boolean =
        prefs.readState().monitoring && SpeedMonitorService.isRunning()

    /**
     * Etat courant, en corrigeant un etat memorise perime : si le processus a ete interrompu
     * sans arreter le service, le drapeau persiste resterait a « suivi actif » alors qu'aucun
     * service ne tourne.
     */
    private fun normalizedState(): RuntimeState {
        val stored = prefs.readState()
        if (!stored.monitoring || SpeedMonitorService.isRunning()) return stored
        prefs.saveState(false, AlertState.STOPPED, 0, null, 0, 0L)
        return stored.copy(
            monitoring = false,
            state = AlertState.STOPPED,
            speedKmh = 0,
            limitKmh = null,
            overspeedKmh = 0,
            lastUpdateMs = 0L,
            limitInferred = false
        )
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
        if (isMonitoringActive()) {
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

    companion object {
        private const val REFRESH_INTERVAL_MS = 1000L
        private val REMINDER_VALUES = intArrayOf(2, 5, 10, 15, 20, 30, 60, 0)
        private val OSMAND_PACKAGES = listOf("net.osmand.plus", "net.osmand")
        private const val EXTRA_START_AND_OPEN_OSMAND = "fr.speedlimitwidget.extra.START_AND_OPEN_OSMAND"
    }
}
