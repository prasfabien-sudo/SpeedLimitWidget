package fr.speedlimitwidget

import android.content.Context

data class RuntimeState(
    val monitoring: Boolean = false,
    val state: AlertState = AlertState.STOPPED,
    val speedKmh: Int = 0,
    val limitKmh: Int? = null,
    val overspeedKmh: Int = 0,
    val lastUpdateMs: Long = 0L
)

/** Preferences partagees : reglages utilisateur et instantane de l'etat courant. */
class Prefs(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    var toleranceKmh: Int
        get() = prefs.getInt(KEY_TOLERANCE, DEFAULT_TOLERANCE)
        set(value) = prefs.edit().putInt(KEY_TOLERANCE, value).apply()

    var reminderIntervalSec: Int
        get() = prefs.getInt(KEY_REMINDER, DEFAULT_REMINDER)
        set(value) = prefs.edit().putInt(KEY_REMINDER, value).apply()

    var bubbleEnabled: Boolean
        get() = prefs.getBoolean(KEY_BUBBLE_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_BUBBLE_ENABLED, value).apply()

    var bubbleX: Int
        get() = prefs.getInt(KEY_BUBBLE_X, NO_BUBBLE_POSITION)
        set(value) = prefs.edit().putInt(KEY_BUBBLE_X, value).apply()

    var bubbleY: Int
        get() = prefs.getInt(KEY_BUBBLE_Y, NO_BUBBLE_POSITION)
        set(value) = prefs.edit().putInt(KEY_BUBBLE_Y, value).apply()

    fun widgetLayout(appWidgetId: Int): String =
        prefs.getString(widgetLayoutKey(appWidgetId), LAYOUT_COMPACT) ?: LAYOUT_COMPACT

    fun setWidgetLayout(appWidgetId: Int, layout: String) {
        prefs.edit().putString(widgetLayoutKey(appWidgetId), layout).apply()
    }

    fun removeWidget(appWidgetId: Int) {
        prefs.edit().remove(widgetLayoutKey(appWidgetId)).apply()
    }

    fun saveState(
        monitoring: Boolean,
        state: AlertState,
        speedKmh: Int,
        limitKmh: Int?,
        overspeedKmh: Int,
        lastUpdateMs: Long
    ) {
        prefs.edit()
            .putBoolean(KEY_MONITORING, monitoring)
            .putString(KEY_STATE, state.name)
            .putInt(KEY_SPEED, speedKmh)
            .putInt(KEY_LIMIT, limitKmh ?: NO_LIMIT)
            .putInt(KEY_OVERSPEED, overspeedKmh)
            .putLong(KEY_LAST_UPDATE, lastUpdateMs)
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
            lastUpdateMs = prefs.getLong(KEY_LAST_UPDATE, 0L)
        )
    }

    private fun widgetLayoutKey(appWidgetId: Int) = "$KEY_WIDGET_LAYOUT_PREFIX$appWidgetId"

    companion object {
        const val FILE_NAME = "speed_limit_widget"
        const val DEFAULT_TOLERANCE = 0
        const val DEFAULT_REMINDER = 15
        const val LAYOUT_COMPACT = "compact"
        const val LAYOUT_DETAILED = "detailed"
        const val NO_BUBBLE_POSITION = Int.MIN_VALUE

        private const val KEY_TOLERANCE = "tolerance_kmh"
        private const val KEY_REMINDER = "reminder_interval_sec"
        private const val KEY_BUBBLE_ENABLED = "bubble_enabled"
        private const val KEY_BUBBLE_X = "bubble_x"
        private const val KEY_BUBBLE_Y = "bubble_y"
        private const val KEY_WIDGET_LAYOUT_PREFIX = "widget_layout_"
        private const val KEY_MONITORING = "runtime_monitoring"
        private const val KEY_STATE = "runtime_state"
        private const val KEY_SPEED = "runtime_speed_kmh"
        private const val KEY_LIMIT = "runtime_limit_kmh"
        private const val KEY_OVERSPEED = "runtime_overspeed_kmh"
        private const val KEY_LAST_UPDATE = "runtime_last_update_ms"
        private const val NO_LIMIT = -1
    }
}
