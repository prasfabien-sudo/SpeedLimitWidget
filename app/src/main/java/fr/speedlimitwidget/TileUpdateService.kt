package fr.speedlimitwidget

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Service de premier plan pour la mise a jour manuelle des tuiles (bouton de l ecran
 * principal ou action du widget). Le declenchement automatique par le suivi GPS
 * s execute dans SpeedMonitorService, deja au premier plan.
 */
class TileUpdateService : Service() {

    private var worker: Thread? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val lat = intent?.getDoubleExtra(EXTRA_LAT, Double.NaN) ?: Double.NaN
        val lon = intent?.getDoubleExtra(EXTRA_LON, Double.NaN) ?: Double.NaN
        val force = intent?.getBooleanExtra(EXTRA_FORCE, true) ?: true

        startInForeground(getString(R.string.tiles_update_notification_title))

        if (worker?.isAlive == true) {
            return START_NOT_STICKY
        }
        val positionLat = if (lat.isNaN() || lon.isNaN()) null else lat
        val positionLon = if (lat.isNaN() || lon.isNaN()) null else lon
        worker = Thread {
            try {
                val outcome = TileUpdateRunner.run(applicationContext, positionLat, positionLon, force) { text ->
                    updateNotification(text)
                }
                Log.d(TAG, "Mise a jour des tuiles : ${outcome.status} ${outcome.message}")
            } catch (error: Throwable) {
                Log.d(TAG, "Erreur inattendue pendant la mise a jour : $error")
            } finally {
                Handler(Looper.getMainLooper()).post { stopSelf() }
            }
        }.also { it.start() }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        worker?.interrupt()
        worker = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun startInForeground(text: String) {
        val notification = buildNotification(text)
        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, foregroundType)
        } catch (error: RuntimeException) {
            Log.d(TAG, "Service de premier plan refuse par le systeme : $error")
            stopSelf()
        }
    }

    private fun updateNotification(text: String) {
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification(text))
        } catch (_: SecurityException) {
            // Notification refusee : la mise a jour continue.
        }
    }

    private fun buildNotification(text: String): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_tiles)
            .setContentTitle(getString(R.string.tiles_update_notification_title))
            .setContentText(text)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.tiles_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        channel.description = getString(R.string.tiles_notification_channel_description)
        channel.setShowBadge(false)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val TAG = "TileUpdateService"
        private const val CHANNEL_ID = "tile_updates"
        private const val NOTIFICATION_ID = 1002
        private const val ACTION_UPDATE = "fr.speedlimitwidget.action.UPDATE_TILES"
        private const val EXTRA_LAT = "lat"
        private const val EXTRA_LON = "lon"
        private const val EXTRA_FORCE = "force"

        /** Intent de mise a jour manuelle (bouton de l ecran principal ou widget). */
        fun updateIntent(
            context: Context,
            lat: Double? = null,
            lon: Double? = null,
            force: Boolean = true
        ): Intent {
            val intent = Intent(context, TileUpdateService::class.java).apply {
                action = ACTION_UPDATE
                if (lat != null && lon != null) {
                    putExtra(EXTRA_LAT, lat)
                    putExtra(EXTRA_LON, lon)
                }
                putExtra(EXTRA_FORCE, force)
            }
            return intent
        }

        /** Demarre la mise a jour manuelle ; a appeler depuis une action utilisateur. */
        fun start(context: Context, lat: Double? = null, lon: Double? = null, force: Boolean = true) {
            ContextCompat.startForegroundService(context, updateIntent(context, lat, lon, force))
        }
    }
}