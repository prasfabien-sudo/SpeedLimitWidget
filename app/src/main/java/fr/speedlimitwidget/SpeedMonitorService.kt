package fr.speedlimitwidget

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

/** Service de premier plan : GPS continu, controle de limite, alertes et mise a jour du widget. */
class SpeedMonitorService : Service(), LocationListener {

    private lateinit var prefs: Prefs
    private lateinit var locationManager: LocationManager
    private lateinit var limitProvider: LimitProvider
    private var policy = SpeedAlertPolicy()
    private var toneGenerator: ToneGenerator? = null
    private var lastLocation: Location? = null
    private var currentIntervalMs = 0L
    private var stoppedSinceMs: Long? = null
    private var lastFixElapsedMs = 0L
    private var bubble: BubbleOverlay? = null
    private val zoneExecutor = Executors.newSingleThreadExecutor()
    @Volatile
    private var zoneCheckRunning = false
    private var lastZoneCheckElapsedMs = 0L
    private var lastZoneCheckLat = Double.NaN
    private var lastZoneCheckLon = Double.NaN
    private val handler = Handler(Looper.getMainLooper())

    /** Surveille l'arrivee des releves GPS et remet l'etat en attente s'ils s'arretent. */
    private val watchdogRunnable = object : Runnable {
        override fun run() {
            checkStaleFix()
            handler.postDelayed(this, WATCHDOG_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        limitProvider = TileLimitProvider(TileStore.tilesDir(this))
        bubble = BubbleOverlay(this)
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "Commande recue : ${intent?.action ?: "demarrage"}")
        when (intent?.action) {
            ACTION_STOP -> {
                stopMonitoring()
                return START_NOT_STICKY
            }
            ACTION_REFRESH_BUBBLE -> {
                bubble?.refresh()
                return START_STICKY
            }
        }
        startMonitoring()
        return START_STICKY
    }

    private fun startMonitoring() {
        val notification = buildNotification(
            getString(R.string.notification_title_running),
            getString(R.string.notification_text_no_speed)
        )
        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, foregroundType)
        } catch (error: RuntimeException) {
            // Demarrage en arriere-plan refuse par le systeme (Android 12+) : arret propre.
            Log.d(TAG, "Service de premier plan refuse par le systeme : $error")
            stopSelf()
            return
        }
        if (!hasLocationPermission()) {
            stopMonitoring()
            return
        }

        policy.reset()
        lastLocation = null
        stoppedSinceMs = null
        currentIntervalMs = 0L
        lastFixElapsedMs = 0L
        prefs.saveState(true, AlertState.STOPPED, 0, null, 0, 0L)
        bubble?.refresh()
        requestUpdates(MOVING_INTERVAL_MS)
        handler.removeCallbacks(watchdogRunnable)
        handler.postDelayed(watchdogRunnable, WATCHDOG_INTERVAL_MS)
    }

    @Suppress("MissingPermission")
    private fun requestUpdates(intervalMs: Long) {
        if (!hasLocationPermission()) return
        try {
            locationManager.removeUpdates(this)
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, intervalMs, 0f, this)
            currentIntervalMs = intervalMs
        } catch (_: SecurityException) {
            // Permission retiree entre-temps.
        } catch (_: IllegalArgumentException) {
            // Fournisseur GPS indisponible.
        }
    }

    private fun stopMonitoring() {
        Log.d(TAG, "Arret du suivi")
        handler.removeCallbacks(watchdogRunnable)
        try {
            locationManager.removeUpdates(this)
        } catch (_: SecurityException) {
            // Rien a faire.
        }
        policy.reset()
        lastFixElapsedMs = 0L
        prefs.saveState(false, AlertState.STOPPED, 0, null, 0, 0L)
        bubble?.hide()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onLocationChanged(location: Location) {
        val previous = lastLocation
        val nowMs = SystemClock.elapsedRealtime()
        lastFixElapsedMs = nowMs
        val speedKmh = speedFrom(location, previous)
        val bearing = if (location.hasBearing()) location.bearing.toDouble() else null
        val moving = speedKmh != null && speedKmh >= STOP_SPEED_KMH
        val limitKmh = if (moving || prefs.lookupLimitWhileStopped) {
            limitProvider.limitFor(location.latitude, location.longitude, if (moving) bearing else null)
        } else {
            null
        }

        val decision = policy.evaluate(
            nowMs,
            speedKmh,
            limitKmh,
            prefs.toleranceKmh,
            prefs.reminderIntervalSec
        )
        lastLocation = location
        prefs.saveState(
            true,
            decision.state,
            decision.speedKmh,
            decision.limitKmh,
            decision.overspeedKmh,
            System.currentTimeMillis()
        )
        prefs.saveLastPosition(location.latitude, location.longitude)
        maybeUpdateZone(location.latitude, location.longitude)
        updateNotification(decision)
        bubble?.update()
        Log.d(TAG, "Releve : vitesse=${decision.speedKmh} km/h, limite=${decision.limitKmh}, etat=${decision.state}")
        if (decision.alertNow || decision.reminderNow) {
            feedback()
        }
        adjustInterval(nowMs, decision.state)
    }

    /** Remet l'etat en attente quand plus aucun releve GPS n'arrive (suivi en arriere-plan). */
    private fun checkStaleFix() {
        val lastFix = lastFixElapsedMs
        if (lastFix == 0L) return
        val elapsed = SystemClock.elapsedRealtime() - lastFix
        if (elapsed <= RuntimePresentation.STALE_FIX_MS) return
        lastFixElapsedMs = 0L
        lastLocation = null
        stoppedSinceMs = null
        policy.reset()
        prefs.saveState(true, AlertState.STOPPED, 0, null, 0, 0L)
        updateNotification(null)
        bubble?.update()
        Log.d(TAG, "Aucun releve GPS depuis $elapsed ms : etat remis en attente")
    }

    override fun onProviderEnabled(provider: String) {
        requestUpdates(MOVING_INTERVAL_MS)
    }

    override fun onProviderDisabled(provider: String) {
        policy.reset()
        lastLocation = null
        lastFixElapsedMs = 0L
        prefs.saveState(true, AlertState.STOPPED, 0, null, 0, 0L)
        updateNotification(null)
        bubble?.update()
        Log.d(TAG, "Fournisseur GPS desactive : etat remis en attente")
    }

    override fun onDestroy() {
        handler.removeCallbacks(watchdogRunnable)
        zoneExecutor.shutdownNow()
        policy.reset()
        lastFixElapsedMs = 0L
        prefs.saveState(false, AlertState.STOPPED, 0, null, 0, 0L)
        bubble?.hide()
        bubble = null
        toneGenerator?.release()
        toneGenerator = null
        super.onDestroy()
    }

    /** Declenche le telechargement d une zone quand la position approche de la limite couverte. */
    private fun maybeUpdateZone(lat: Double, lon: Double) {
        if (!prefs.autoTileUpdate || zoneCheckRunning) return
        val nowElapsed = SystemClock.elapsedRealtime()
        val moved = if (lastZoneCheckLat.isNaN()) {
            Double.MAX_VALUE
        } else {
            distanceMeters(lastZoneCheckLat, lastZoneCheckLon, lat, lon)
        }
        if (nowElapsed - lastZoneCheckElapsedMs < ZONE_CHECK_INTERVAL_MS && moved < ZONE_CHECK_DISTANCE_M) return
        lastZoneCheckElapsedMs = nowElapsed
        lastZoneCheckLat = lat
        lastZoneCheckLon = lon
        zoneCheckRunning = true
        zoneExecutor.execute {
            try {
                val areas = TileAreas.load(TileAreas.file(filesDir))
                val nowMs = System.currentTimeMillis()
                val covered = TileAreas.isDiskCovered(areas, lat, lon, TileAreas.TRIGGER_MARGIN_KM)
                val fresh = !TileAreas.isStaleAt(areas, lat, lon, nowMs)
                if (covered && fresh) return@execute
                val outcome = TileUpdateRunner.run(applicationContext, lat, lon, false) { }
                Log.d(TAG, "Verification de zone : ${outcome.status} ${outcome.message}")
            } catch (_: Throwable) {
                // Echec ignore : nouvel essai au prochain releve.
            } finally {
                zoneCheckRunning = false
            }
        }
    }

    private fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val earthRadiusM = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
            Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
            Math.sin(dLon / 2) * Math.sin(dLon / 2)
        return 2 * earthRadiusM * Math.asin(Math.min(1.0, Math.sqrt(a)))
    }
    private fun speedFrom(location: Location, previous: Location?): Double? {
        if (location.hasSpeed()) return location.speed * 3.6
        if (previous == null) return null
        val dtSec = (location.time - previous.time) / 1000.0
        if (dtSec <= 0.0 || dtSec > MAX_SPEED_DERIVATION_SEC) return null
        return previous.distanceTo(location) / dtSec * 3.6
    }

    private fun adjustInterval(nowMs: Long, state: AlertState) {
        if (state == AlertState.STOPPED) {
            val since = stoppedSinceMs
            if (since == null) {
                stoppedSinceMs = nowMs
            } else if (nowMs - since >= STOPPED_DELAY_MS && currentIntervalMs != STOPPED_INTERVAL_MS) {
                requestUpdates(STOPPED_INTERVAL_MS)
            }
        } else {
            stoppedSinceMs = null
            if (currentIntervalMs != MOVING_INTERVAL_MS) {
                requestUpdates(MOVING_INTERVAL_MS)
            }
        }
    }

    private fun feedback() {
        beep()
        vibrate()
    }

    private fun beep() {
        try {
            val generator = toneGenerator ?: ToneGenerator(AudioManager.STREAM_ALARM, BEEP_VOLUME).also {
                toneGenerator = it
            }
            generator.startTone(ToneGenerator.TONE_PROP_BEEP2, BEEP_DURATION_MS)
        } catch (_: RuntimeException) {
            // Retour sonore indisponible sur cet appareil.
        }
    }

    private fun vibrate() {
        val vibrator = currentVibrator() ?: return
        if (!vibrator.hasVibrator()) return
        vibrator.vibrate(VibrationEffect.createWaveform(VIBRATION_PATTERN_MS, -1))
    }

    private fun currentVibrator(): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

    private fun updateNotification(decision: AlertDecision?) {
        val title: String
        val text: String
        if (decision == null) {
            title = getString(R.string.notification_title_running)
            text = getString(R.string.notification_text_no_speed)
        } else {
            when (decision.state) {
                AlertState.OVERSPEED -> {
                    title = getString(R.string.notification_title_overspeed)
                    text = getString(
                        R.string.notification_text_format,
                        decision.speedKmh.toString(),
                        decision.limitKmh ?: 0,
                        decision.overspeedKmh
                    )
                }
                AlertState.OK -> {
                    title = getString(R.string.notification_title_running)
                    text = getString(
                        R.string.notification_text_ok_format,
                        decision.speedKmh,
                        decision.limitKmh ?: 0
                    )
                }
                AlertState.UNKNOWN_LIMIT -> {
                    title = getString(R.string.notification_title_unknown)
                    text = getString(R.string.notification_text_unknown_format, decision.speedKmh)
                }
                AlertState.STOPPED -> {
                    title = getString(R.string.notification_title_stopped)
                    text = getString(R.string.notification_text_stopped)
                }
            }
        }
        NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification(title, text))
    }

    private fun buildNotification(title: String, text: String): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, SpeedMonitorService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_monitor)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.stop_monitoring), stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        channel.description = getString(R.string.notification_channel_description)
        channel.setShowBadge(false)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    companion object {
        const val ACTION_STOP = "fr.speedlimitwidget.action.STOP"
        const val ACTION_REFRESH_BUBBLE = "fr.speedlimitwidget.action.REFRESH_BUBBLE"

        private const val CHANNEL_ID = "speed_monitor"
        private const val NOTIFICATION_ID = 1001
        private const val TAG = "SpeedMonitor"
        private const val WATCHDOG_INTERVAL_MS = 2000L
        private const val MOVING_INTERVAL_MS = 1000L
        private const val STOPPED_INTERVAL_MS = 5000L
        private const val STOPPED_DELAY_MS = 30_000L
        private const val STOP_SPEED_KMH = 5.0
        private const val MAX_SPEED_DERIVATION_SEC = 10.0
        private const val ZONE_CHECK_INTERVAL_MS = 30_000L
        private const val ZONE_CHECK_DISTANCE_M = 500.0
        private const val BEEP_DURATION_MS = 400
        private const val BEEP_VOLUME = 90
        private val VIBRATION_PATTERN_MS = longArrayOf(0L, 400L, 200L, 400L)

        /** Demarre le suivi si la localisation precise est deja accordee. */
        fun start(context: Context) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
            ContextCompat.startForegroundService(
                context,
                Intent(context, SpeedMonitorService::class.java)
            )
        }

        /** Arrete le suivi et remet l'etat affiche a l'arret. */
        fun stop(context: Context) {
            context.stopService(Intent(context, SpeedMonitorService::class.java))
            Prefs(context).saveState(false, AlertState.STOPPED, 0, null, 0, 0L)
        }

        /** Met a jour l'affichage de la bulle flottante quand le suivi est deja actif. */
        fun refreshBubble(context: Context) {
            try {
                context.startService(
                    Intent(context, SpeedMonitorService::class.java).setAction(ACTION_REFRESH_BUBBLE)
                )
            } catch (_: IllegalStateException) {
                // Service indisponible : la bulle sera prise en compte au prochain demarrage.
            }
        }
    }
}
