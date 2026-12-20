package fr.speedlimitwidget

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log

/**
 * Orchestration de la mise a jour des tuiles : verification de la couverture de la zone
 * autour de la position, telechargement Overpass si besoin et fusion dans le stockage.
 */
internal object TileUpdateRunner {

    private const val TAG = "TileUpdate"
    private const val FAILURE_COOLDOWN_MS = 120_000L

    enum class Status { UPDATED, UP_TO_DATE, OFFLINE, NO_POSITION, BUSY, ERROR }

    data class Outcome(val status: Status, val message: String)

    private val lock = Any()
    private var running = false

    @Volatile
    private var progressMessage: String = ""

    fun isRunning(): Boolean = synchronized(lock) { running }

    /** Message de progression de la mise a jour en cours, vide si aucune. */
    fun currentProgress(): String = progressMessage

    /**
     * Met a jour les tuiles. Sans position explicite, la derniere position connue est utilisee.
     * Avec force, la zone courante est re-telechargee meme si elle est deja couverte.
     */
    fun run(
        context: Context,
        lat: Double? = null,
        lon: Double? = null,
        force: Boolean = false,
        progress: (String) -> Unit = {}
    ): Outcome {
        val app = context.applicationContext
        val prefs = Prefs(app)
        synchronized(lock) {
            if (running) return Outcome(Status.BUSY, "")
            running = true
        }
        try {
            val report: (String) -> Unit = { text ->
                progressMessage = text
                progress(text)
            }
            val explicit = if (lat != null && lon != null) Pair(lat, lon) else null
            val position = explicit ?: resolvePosition(app, prefs, report)
            prefs.tilesLastAttemptMs = System.currentTimeMillis()
            if (position == null) {
                return finish(prefs, Status.NO_POSITION, app.getString(R.string.tiles_error_no_position))
            }
            val positionLat = position.first
            val positionLon = position.second
            if (!networkAllowed(app, prefs)) {
                return finish(prefs, Status.OFFLINE, app.getString(R.string.tiles_error_offline))
            }
            val nowMs = System.currentTimeMillis()
            if (!force && prefs.tilesLastFailureMs > 0L &&
                nowMs - prefs.tilesLastFailureMs < FAILURE_COOLDOWN_MS
            ) {
                return Outcome(Status.ERROR, prefs.tilesLastMessage)
            }
            val areas = TileAreas.load(TileAreas.file(app.filesDir))
            if (!force) {
                val covered = TileAreas.isDiskCovered(areas, positionLat, positionLon, TileAreas.TRIGGER_MARGIN_KM)
                val fresh = !TileAreas.isStaleAt(areas, positionLat, positionLon, nowMs)
                if (covered && fresh) {
                    return finish(prefs, Status.UP_TO_DATE, app.getString(R.string.tiles_already_up_to_date))
                }
            }
            report(app.getString(R.string.tiles_update_running))
            val outcome = TileZoneFetcher.fetchZone(
                app,
                positionLat,
                positionLon,
                TileAreas.DEFAULT_RADIUS_KM,
                report
            )
            prefs.tilesLastSuccessMs = System.currentTimeMillis()
            prefs.tilesLastFailureMs = 0L
            val message = app.getString(R.string.tiles_update_ok_format, outcome.tileCount, outcome.roadCount)
            Log.d(TAG, "Mise a jour terminee : $message")
            return finish(prefs, Status.UPDATED, message)
        } catch (_: OutOfMemoryError) {
            prefs.tilesLastFailureMs = System.currentTimeMillis()
            val memoryMessage = app.getString(R.string.tiles_error_memory)
            Log.d(TAG, "Echec de la mise a jour : $memoryMessage")
            return finish(prefs, Status.ERROR, memoryMessage)
        } catch (error: Exception) {
            prefs.tilesLastFailureMs = System.currentTimeMillis()
            val detail = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
            val message = app.getString(R.string.tiles_error_format, detail)
            Log.d(TAG, "Echec de la mise a jour : $message")
            return finish(prefs, Status.ERROR, message)
        } finally {
            progressMessage = ""
            synchronized(lock) { running = false }
        }
    }

    private fun finish(prefs: Prefs, status: Status, message: String): Outcome {
        prefs.tilesLastMessage = message
        prefs.tilesLastError = if (status == Status.ERROR) message else ""
        return Outcome(status, message)
    }

    /**
     * Position : celle du suivi si connue, sinon la derniere position du systeme,
     * sinon une acquisition ponctuelle (GPS puis reseau, 15 s maximum).
     */
    private fun resolvePosition(context: Context, prefs: Prefs, progress: (String) -> Unit): Pair<Double, Double>? {
        if (prefs.hasLastPosition()) return Pair(prefs.lastLat, prefs.lastLon)
        val known = lastKnownLocation(context) ?: requestCurrentLocation(context, progress) ?: return null
        prefs.saveLastPosition(known.latitude, known.longitude)
        return Pair(known.latitude, known.longitude)
    }

    private fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun lastKnownLocation(context: Context): android.location.Location? {
        if (!hasLocationPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        var best: android.location.Location? = null
        for (provider in manager.getProviders(true)) {
            val candidate = try {
                manager.getLastKnownLocation(provider)
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            } ?: continue
            if (best == null || candidate.time > best.time) best = candidate
        }
        return best
    }

    private fun requestCurrentLocation(context: Context, progress: (String) -> Unit): android.location.Location? {
        if (!hasLocationPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val provider = when {
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> return null
        }
        progress(context.getString(R.string.tiles_locating))
        val latch = CountDownLatch(1)
        var result: android.location.Location? = null
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                manager.getCurrentLocation(provider, null, Executor { it.run() }) { location ->
                    result = location
                    latch.countDown()
                }
            } else {
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: android.location.Location) {
                        result = location
                        latch.countDown()
                    }

                    @Deprecated("obsolete")
                    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}

                    override fun onProviderEnabled(provider: String) {}

                    override fun onProviderDisabled(provider: String) {}
                }
                @Suppress("DEPRECATION")
                manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            }
        } catch (_: SecurityException) {
            return null
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (!latch.await(CURRENT_LOCATION_TIMEOUT_S, TimeUnit.SECONDS)) return null
        return result
    }

    private const val CURRENT_LOCATION_TIMEOUT_S = 15L
    /** Verifie la presence d une connexion Internet et la contrainte Wi-Fi eventuelle. */
    private fun networkAllowed(context: Context, prefs: Prefs): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        if (prefs.tileUpdateWifiOnly) return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        return true
    }
}