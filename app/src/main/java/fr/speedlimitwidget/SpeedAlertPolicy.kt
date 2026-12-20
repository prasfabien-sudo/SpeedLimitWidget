package fr.speedlimitwidget

import kotlin.math.roundToInt

/** Etat du controle de vitesse, affiche dans l'application, le widget et la notification. */
enum class AlertState { STOPPED, UNKNOWN_LIMIT, OK, OVERSPEED }

data class AlertDecision(
    val state: AlertState,
    val speedKmh: Int,
    val limitKmh: Int?,
    val overspeedKmh: Int,
    val alertNow: Boolean,
    val reminderNow: Boolean
)

/**
 * Machine a etats pure du controle de vitesse.
 *
 * - exces confirme quand la vitesse depasse limite + tolerance pendant confirmationMs ;
 * - rappel periodique tant que l'exces dure (reminderIntervalSec > 0) ;
 * - retour a OK sous limite + tolerance - hysteresis ;
 * - aucune alerte a l'arret ou quand la limite est inconnue.
 */
class SpeedAlertPolicy(
    private val confirmationMs: Long = 2000L,
    private val stopSpeedKmh: Double = 5.0,
    private val hysteresisKmh: Int = 3
) {
    private var state: AlertState = AlertState.STOPPED
    private var overspeedSinceMs: Long? = null
    private var lastAlertAtMs: Long? = null

    fun reset() {
        state = AlertState.STOPPED
        overspeedSinceMs = null
        lastAlertAtMs = null
    }

    fun evaluate(
        nowMs: Long,
        speedKmh: Double?,
        limitKmh: Int?,
        toleranceKmh: Int,
        reminderIntervalSec: Int
    ): AlertDecision {
        val speedInt = speedKmh?.roundToInt() ?: 0

        if (speedKmh == null || speedKmh < stopSpeedKmh) {
            state = AlertState.STOPPED
            overspeedSinceMs = null
            lastAlertAtMs = null
            return AlertDecision(state, speedInt, limitKmh, 0, false, false)
        }

        if (limitKmh == null) {
            state = AlertState.UNKNOWN_LIMIT
            overspeedSinceMs = null
            lastAlertAtMs = null
            return AlertDecision(state, speedInt, null, 0, false, false)
        }

        val effectiveLimit = limitKmh + toleranceKmh

        if (state == AlertState.OVERSPEED) {
            if (speedKmh < effectiveLimit - hysteresisKmh) {
                state = AlertState.OK
                overspeedSinceMs = null
                lastAlertAtMs = null
                return AlertDecision(state, speedInt, limitKmh, 0, false, false)
            }
            val overspeedInt = maxOf(0, speedInt - limitKmh)
            val intervalMs = reminderIntervalSec.coerceAtLeast(0) * 1000L
            val last = lastAlertAtMs
            val remind = intervalMs > 0 && last != null && nowMs - last >= intervalMs
            if (remind) {
                lastAlertAtMs = nowMs
            }
            return AlertDecision(state, speedInt, limitKmh, overspeedInt, false, remind)
        }

        if (speedKmh > effectiveLimit) {
            val since = overspeedSinceMs
            if (since == null) {
                overspeedSinceMs = nowMs
                state = AlertState.OK
                return AlertDecision(state, speedInt, limitKmh, 0, false, false)
            }
            if (nowMs - since >= confirmationMs) {
                state = AlertState.OVERSPEED
                lastAlertAtMs = nowMs
                return AlertDecision(state, speedInt, limitKmh, maxOf(0, speedInt - limitKmh), true, false)
            }
            state = AlertState.OK
            return AlertDecision(state, speedInt, limitKmh, 0, false, false)
        }

        state = AlertState.OK
        overspeedSinceMs = null
        lastAlertAtMs = null
        return AlertDecision(state, speedInt, limitKmh, 0, false, false)
    }
}
