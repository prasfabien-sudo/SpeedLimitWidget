package fr.speedlimitwidget

import android.content.Context

data class RuntimeState(
    val monitoring: Boolean = false,
    val state: AlertState = AlertState.STOPPED,
    val speedKmh: Int = 0,
    val limitKmh: Int? = null,
    val overspeedKmh: Int = 0,
    val lastUpdateMs: Long = 0L,
    /** Vrai quand la limite affichee est deduite du code de la route (defaut legal). */
    val limitInferred: Boolean = false
)

/** Retour declenche en cas d'exces de vitesse : son, vibration ou les deux. */
enum class AlertFeedback {
    SOUND, VIBRATION, BOTH;

    companion object {
        /** Relit la valeur memorisee ; une valeur absente ou inconnue retombe sur [BOTH]. */
        fun fromStored(stored: String?): AlertFeedback =
            entries.firstOrNull { it.name == stored } ?: BOTH
    }
}

/** Preferences partagees : reglages utilisateur et instantane de l etat courant. */
class Prefs(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    /** Tolerance appliquee au seuil d'exces ; une valeur hors liste retombe sur le defaut. */
    var toleranceKmh: Int
        get() = prefs.getInt(KEY_TOLERANCE, DEFAULT_TOLERANCE).let { stored ->
            if (stored in TOLERANCE_VALUES) stored else DEFAULT_TOLERANCE
        }
        set(value) = prefs.edit().putInt(KEY_TOLERANCE, value).apply()

    var reminderIntervalSec: Int
        get() = prefs.getInt(KEY_REMINDER, DEFAULT_REMINDER)
        set(value) = prefs.edit().putInt(KEY_REMINDER, value).apply()

    /** Retour declenche a chaque exces : son, vibreur ou les deux. */
    var feedbackMode: AlertFeedback
        get() = AlertFeedback.fromStored(prefs.getString(KEY_FEEDBACK, null))
        set(value) = prefs.edit().putString(KEY_FEEDBACK, value.name).apply()

    /** Interroge les tuiles de limite meme a l arret (sous 5 km/h). */
    var lookupLimitWhileStopped: Boolean
        get() = prefs.getBoolean(KEY_LOOKUP_WHILE_STOPPED, true)
        set(value) = prefs.edit().putBoolean(KEY_LOOKUP_WHILE_STOPPED, value).apply()

    /** Complete les limites inconnues par les limites legales par defaut (France). */
    var inferDefaultLimits: Boolean
        get() = prefs.getBoolean(KEY_INFER_DEFAULT_LIMITS, true)
        set(value) = prefs.edit().putBoolean(KEY_INFER_DEFAULT_LIMITS, value).apply()

    var bubbleEnabled: Boolean
        get() = prefs.getBoolean(KEY_BUBBLE_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_BUBBLE_ENABLED, value).apply()

    var bubbleX: Int
        get() = prefs.getInt(KEY_BUBBLE_X, NO_BUBBLE_POSITION)
        set(value) = prefs.edit().putInt(KEY_BUBBLE_X, value).apply()

    var bubbleY: Int
        get() = prefs.getInt(KEY_BUBBLE_Y, NO_BUBBLE_POSITION)
        set(value) = prefs.edit().putInt(KEY_BUBBLE_Y, value).apply()

    var autoTileUpdate: Boolean
        get() = prefs.getBoolean(KEY_TILE_AUTO_UPDATE, true)
        set(value) = prefs.edit().putBoolean(KEY_TILE_AUTO_UPDATE, value).apply()

    var tileUpdateWifiOnly: Boolean
        get() = prefs.getBoolean(KEY_TILE_WIFI_ONLY, false)
        set(value) = prefs.edit().putBoolean(KEY_TILE_WIFI_ONLY, value).apply()

    /** Surcharge des serveurs Overpass (tests) ; vide = liste par defaut. */
    var overpassEndpoints: String
        get() = prefs.getString(KEY_OVERPASS_ENDPOINTS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_OVERPASS_ENDPOINTS, value).apply()

    var tilesLastAttemptMs: Long
        get() = prefs.getLong(KEY_TILE_LAST_ATTEMPT, 0L)
        set(value) = prefs.edit().putLong(KEY_TILE_LAST_ATTEMPT, value).apply()

    var tilesLastSuccessMs: Long
        get() = prefs.getLong(KEY_TILE_LAST_SUCCESS, 0L)
        set(value) = prefs.edit().putLong(KEY_TILE_LAST_SUCCESS, value).apply()

    var tilesLastMessage: String
        get() = prefs.getString(KEY_TILE_LAST_MESSAGE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_TILE_LAST_MESSAGE, value).apply()

    var tilesLastError: String
        get() = prefs.getString(KEY_TILE_LAST_ERROR, "") ?: ""
        set(value) = prefs.edit().putString(KEY_TILE_LAST_ERROR, value).apply()

    var tilesLastFailureMs: Long
        get() = prefs.getLong(KEY_TILE_LAST_FAILURE, 0L)
        set(value) = prefs.edit().putLong(KEY_TILE_LAST_FAILURE, value).apply()

    var lastLat: Double
        get() = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LAST_LAT, NO_POSITION_BITS))
        set(value) = prefs.edit().putLong(KEY_LAST_LAT, java.lang.Double.doubleToRawLongBits(value)).apply()

    var lastLon: Double
        get() = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LAST_LON, NO_POSITION_BITS))
        set(value) = prefs.edit().putLong(KEY_LAST_LON, java.lang.Double.doubleToRawLongBits(value)).apply()

    fun hasLastPosition(): Boolean = !lastLat.isNaN() && !lastLon.isNaN()

    /** Memorise la derniere position connue (releve GPS) pour les mises a jour manuelles. */
    fun saveLastPosition(lat: Double, lon: Double) {
        prefs.edit()
            .putLong(KEY_LAST_LAT, java.lang.Double.doubleToRawLongBits(lat))
            .putLong(KEY_LAST_LON, java.lang.Double.doubleToRawLongBits(lon))
            .apply()
    }

    fun saveState(
        monitoring: Boolean,
        state: AlertState,
        speedKmh: Int,
        limitKmh: Int?,
        overspeedKmh: Int,
        lastUpdateMs: Long,
        limitInferred: Boolean = false
    ) {
        prefs.edit()
            .putBoolean(KEY_MONITORING, monitoring)
            .putString(KEY_STATE, state.name)
            .putInt(KEY_SPEED, speedKmh)
            .putInt(KEY_LIMIT, limitKmh ?: NO_LIMIT)
            .putInt(KEY_OVERSPEED, overspeedKmh)
            .putLong(KEY_LAST_UPDATE, lastUpdateMs)
            .putBoolean(KEY_LIMIT_INFERRED, limitInferred)
            .apply()
    }

    fun readState(): RuntimeState {
        val storedState = prefs.getString(KEY_STATE, AlertState.STOPPED.name)
        val state = AlertState.entries.firstOrNull { it.name == storedState } ?: AlertState.STOPPED
        val limit = prefs.getInt(KEY_LIMIT, NO_LIMIT)
        return RuntimeState(
            monitoring = prefs.getBoolean(KEY_MONITORING, false),
            state = state,
            speedKmh = prefs.getInt(KEY_SPEED, 0),
            limitKmh = if (limit == NO_LIMIT) null else limit,
            overspeedKmh = prefs.getInt(KEY_OVERSPEED, 0),
            lastUpdateMs = prefs.getLong(KEY_LAST_UPDATE, 0L),
            limitInferred = prefs.getBoolean(KEY_LIMIT_INFERRED, false)
        )
    }

    companion object {
        const val FILE_NAME = "speed_limit_widget"
        const val DEFAULT_TOLERANCE = 0
        const val DEFAULT_REMINDER = 15

        /** Valeurs de tolerance proposees dans l'ecran principal, dans l'ordre du menu. */
        val TOLERANCE_VALUES = intArrayOf(0, 1, 2, 5)

        /** Modes de retour d'alerte proposes dans l'ecran principal, dans l'ordre du menu. */
        val FEEDBACK_VALUES = arrayOf(AlertFeedback.SOUND, AlertFeedback.VIBRATION, AlertFeedback.BOTH)
        const val NO_BUBBLE_POSITION = Int.MIN_VALUE

        private const val KEY_TOLERANCE = "tolerance_kmh"
        private const val KEY_REMINDER = "reminder_interval_sec"
        private const val KEY_FEEDBACK = "alert_feedback"
        private const val KEY_LOOKUP_WHILE_STOPPED = "lookup_while_stopped"
        private const val KEY_INFER_DEFAULT_LIMITS = "infer_default_limits"
        private const val KEY_BUBBLE_ENABLED = "bubble_enabled"
        private const val KEY_BUBBLE_X = "bubble_x"
        private const val KEY_BUBBLE_Y = "bubble_y"
        private const val KEY_MONITORING = "runtime_monitoring"
        private const val KEY_STATE = "runtime_state"
        private const val KEY_SPEED = "runtime_speed_kmh"
        private const val KEY_LIMIT = "runtime_limit_kmh"
        private const val KEY_OVERSPEED = "runtime_overspeed_kmh"
        private const val KEY_LAST_UPDATE = "runtime_last_update_ms"
        private const val KEY_LIMIT_INFERRED = "runtime_limit_inferred"
        private const val KEY_TILE_AUTO_UPDATE = "tile_auto_update"
        private const val KEY_TILE_WIFI_ONLY = "tile_wifi_only"
        private const val KEY_OVERPASS_ENDPOINTS = "overpass_endpoints"
        private const val KEY_TILE_LAST_ATTEMPT = "tile_last_attempt_ms"
        private const val KEY_TILE_LAST_SUCCESS = "tile_last_success_ms"
        private const val KEY_TILE_LAST_MESSAGE = "tile_last_message"
        private const val KEY_TILE_LAST_ERROR = "tile_last_error"
        private const val KEY_TILE_LAST_FAILURE = "tile_last_failure_ms"
        private const val KEY_LAST_LAT = "last_lat"
        private const val KEY_LAST_LON = "last_lon"
        private val NO_POSITION_BITS = java.lang.Double.doubleToRawLongBits(Double.NaN)
        private const val NO_LIMIT = -1
    }
}