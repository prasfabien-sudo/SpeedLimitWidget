package fr.speedlimitwidget

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

/**
 * Point d'entree du raccourci lanceur : affiche directement la bulle flottante.
 *
 * Aucune interface n'est dessinee : la bulle est activee et le suivi demarre si besoin,
 * puis l'activite se termine. L'ecran de reglages ([MainActivity]) n'est ouvert que
 * lorsque les autorisations manquent ; un appui sur la bulle ou sur la notification
 * y donne acces ensuite.
 */
class LauncherActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!canShowBubble()) {
            openSettings()
            return
        }
        Prefs(this).bubbleEnabled = true
        if (SpeedMonitorService.isRunning()) {
            SpeedMonitorService.refreshBubble(this)
        } else {
            SpeedMonitorService.start(this)
        }
        finish()
    }

    /** La bulle exige l'autorisation de superposition et la localisation precise. */
    private fun canShowBubble(): Boolean =
        Settings.canDrawOverlays(this) && hasFineLocation()

    private fun hasFineLocation(): Boolean =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    /** Ouvre l'ecran de reglages pour accorder les autorisations manquantes. */
    private fun openSettings() {
        try {
            startActivity(Intent(this, MainActivity::class.java))
        } catch (_: RuntimeException) {
            // Application indisponible : rien a afficher.
        }
        finish()
    }
}
