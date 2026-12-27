package fr.speedlimitwidget

/** Etat affiche dans l'interface, derive de [RuntimeState] et de la fraicheur du dernier releve. */
enum class DisplayState { NOT_MONITORING, WAITING_GPS, STOPPED, UNKNOWN_LIMIT, OK, OVERSPEED }

/** Detail vitesse / limite affiche par la jauge de la bulle flottante. */
sealed interface SpeedDetail {
    data class SpeedOnly(val speedKmh: Int) : SpeedDetail
    data class SpeedAndLimit(
        val speedKmh: Int,
        val limitKmh: Int,
        val inferred: Boolean = false
    ) : SpeedDetail
}

/**
 * Logique de presentation pure, sans dependance Android, partagee par la bulle,
 * le widget et l'ecran principal.
 */
internal object RuntimePresentation {

    /** Age maximal du dernier releve avant de considerer le suivi en attente du signal GPS. */
    const val STALE_FIX_MS = 7000L

    fun isStale(runtime: RuntimeState, nowMs: Long): Boolean =
        runtime.monitoring &&
            (runtime.lastUpdateMs <= 0L || nowMs - runtime.lastUpdateMs > STALE_FIX_MS)

    fun displayState(runtime: RuntimeState, nowMs: Long): DisplayState {
        if (!runtime.monitoring) return DisplayState.NOT_MONITORING
        if (isStale(runtime, nowMs)) return DisplayState.WAITING_GPS
        return when (runtime.state) {
            AlertState.STOPPED -> DisplayState.STOPPED
            AlertState.UNKNOWN_LIMIT -> DisplayState.UNKNOWN_LIMIT
            AlertState.OK -> DisplayState.OK
            AlertState.OVERSPEED -> DisplayState.OVERSPEED
        }
    }

    fun detail(runtime: RuntimeState, nowMs: Long): SpeedDetail? {
        val state = displayState(runtime, nowMs)
        if (state == DisplayState.NOT_MONITORING || state == DisplayState.WAITING_GPS) return null
        val limit = runtime.limitKmh
        return if (limit != null) {
            SpeedDetail.SpeedAndLimit(runtime.speedKmh, limit, runtime.limitInferred)
        } else {
            SpeedDetail.SpeedOnly(runtime.speedKmh)
        }
    }
}
