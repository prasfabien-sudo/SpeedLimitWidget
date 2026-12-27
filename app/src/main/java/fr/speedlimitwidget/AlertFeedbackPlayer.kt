package fr.speedlimitwidget

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Joue le retour d'alerte d'exces : son, vibration ou les deux selon le mode choisi.
 *
 * Le son reprend la sequence de trois bips courts sur le canal alarme (canal musique si le
 * volume alarme est nul), avec repli sur la sonnerie d'alarme systeme quand le generateur
 * de tonalites est indisponible. En mode « son » seul, la vibration prend le relais quand
 * aucun canal audible n'a de volume, pour ne pas laisser passer l'exces.
 */
class AlertFeedbackPlayer(private val context: Context) {

    private val handler = Handler(Looper.getMainLooper())
    private var toneGenerator: ToneGenerator? = null
    private var toneGeneratorStream = 0
    private var alarmRingtone: Ringtone? = null
    private var beepsLeft = 0

    /** Sequence de bips courts : alerte nettement perceptible au-dessus du bruit de la route. */
    private val beepRunnable = object : Runnable {
        override fun run() {
            if (beepsLeft <= 0) return
            if (!beep()) {
                beepsLeft = 0
                playDefaultAlarm()
                return
            }
            beepsLeft--
            if (beepsLeft > 0) {
                handler.postDelayed(this, BEEP_SPACING_MS)
            }
        }
    }

    /** Arrete la sonnerie de repli pour ne pas la laisser jouer indefiniment. */
    private val ringtoneStopRunnable = Runnable {
        alarmRingtone?.stop()
        alarmRingtone = null
    }

    /** Declenche le retour correspondant au mode choisi. */
    fun play(mode: AlertFeedback) {
        when (mode) {
            AlertFeedback.SOUND -> if (canPlaySound()) alertSound() else vibrate()
            AlertFeedback.VIBRATION -> vibrate()
            AlertFeedback.BOTH -> {
                alertSound()
                vibrate()
            }
        }
    }

    /** Interrompt le son en cours sans liberer les ressources. */
    fun stop() {
        handler.removeCallbacks(beepRunnable)
        handler.removeCallbacks(ringtoneStopRunnable)
        beepsLeft = 0
        alarmRingtone?.stop()
        alarmRingtone = null
    }

    /** Libere le generateur de tonalites et la sonnerie de repli. */
    fun release() {
        stop()
        toneGenerator?.release()
        toneGenerator = null
        toneGeneratorStream = 0
    }

    /** Vrai si au moins un canal audible (alarme ou musique) a un volume non nul. */
    private fun canPlaySound(): Boolean {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return true
        return audioManager.getStreamVolume(AudioManager.STREAM_ALARM) > 0 ||
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) > 0
    }

    /** Lance la sequence de bips de l'alerte d'exces. */
    private fun alertSound() {
        handler.removeCallbacks(beepRunnable)
        beepsLeft = BEEP_COUNT
        handler.post(beepRunnable)
    }

    /** Joue un bip court ; retourne faux si le generateur de tonalites est indisponible. */
    private fun beep(): Boolean {
        val stream = alertStream()
        return try {
            val generator = toneGenerator?.takeIf { toneGeneratorStream == stream }
                ?: ToneGenerator(stream, BEEP_VOLUME).also { created ->
                    toneGenerator?.release()
                    toneGenerator = created
                    toneGeneratorStream = stream
                }
            generator.startTone(ToneGenerator.TONE_PROP_BEEP2, BEEP_DURATION_MS)
        } catch (_: RuntimeException) {
            // Retour sonore indisponible sur cet appareil : repli sur la sonnerie d'alarme.
            toneGenerator?.release()
            toneGenerator = null
            toneGeneratorStream = 0
            false
        }
    }

    /** Canal d'alerte : alarme, sauf si son volume est nul sur l'appareil. */
    private fun alertStream(): Int {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return AudioManager.STREAM_ALARM
        return if (audioManager.getStreamVolume(AudioManager.STREAM_ALARM) > 0) {
            AudioManager.STREAM_ALARM
        } else {
            AudioManager.STREAM_MUSIC
        }
    }

    /** Repli quand le generateur de tonalites est indisponible : sonnerie d'alarme par defaut. */
    private fun playDefaultAlarm() {
        try {
            handler.removeCallbacks(ringtoneStopRunnable)
            alarmRingtone?.stop()
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: return
            val ringtone = RingtoneManager.getRingtone(context.applicationContext, uri) ?: return
            ringtone.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            alarmRingtone = ringtone
            ringtone.play()
            handler.postDelayed(ringtoneStopRunnable, RINGTONE_PLAY_MS)
        } catch (_: RuntimeException) {
            // Sonnerie indisponible sur cet appareil.
        }
    }

    private fun vibrate() {
        val vibrator = currentVibrator() ?: return
        if (!vibrator.hasVibrator()) return
        vibrator.vibrate(VibrationEffect.createWaveform(VIBRATION_PATTERN_MS, -1))
    }

    private fun currentVibrator(): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE)
            (manager as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

    companion object {
        private const val BEEP_DURATION_MS = 250
        private const val BEEP_SPACING_MS = 300L
        private const val BEEP_COUNT = 3
        private const val BEEP_VOLUME = 100
        private const val RINGTONE_PLAY_MS = 3000L
        private val VIBRATION_PATTERN_MS = longArrayOf(0L, 400L, 200L, 400L)
    }
}
