package fr.speedlimitwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimePresentationTest {

    private fun runtime(
        monitoring: Boolean = true,
        state: AlertState = AlertState.OK,
        speedKmh: Int = 48,
        limitKmh: Int? = 50,
        overspeedKmh: Int = 0,
        lastUpdateMs: Long = NOW - 1000L,
        limitInferred: Boolean = false
    ) = RuntimeState(monitoring, state, speedKmh, limitKmh, overspeedKmh, lastUpdateMs, limitInferred)

    @Test
    fun suiviArreteToujoursNonSuivi() {
        val r = runtime(monitoring = false, state = AlertState.OVERSPEED, overspeedKmh = 10, lastUpdateMs = 0L)
        assertEquals(DisplayState.NOT_MONITORING, RuntimePresentation.displayState(r, NOW))
        assertNull(RuntimePresentation.detail(r, NOW))
    }

    @Test
    fun aucunReleveEnSuiviDonneEnAttenteGps() {
        val r = runtime(lastUpdateMs = 0L)
        assertTrue(RuntimePresentation.isStale(r, NOW))
        assertEquals(DisplayState.WAITING_GPS, RuntimePresentation.displayState(r, NOW))
        assertNull(RuntimePresentation.detail(r, NOW))
    }

    @Test
    fun releveFraisDonneLetatCourant() {
        assertEquals(
            DisplayState.STOPPED,
            RuntimePresentation.displayState(runtime(state = AlertState.STOPPED, speedKmh = 0, limitKmh = null), NOW)
        )
        assertEquals(
            DisplayState.UNKNOWN_LIMIT,
            RuntimePresentation.displayState(runtime(state = AlertState.UNKNOWN_LIMIT, limitKmh = null), NOW)
        )
        assertEquals(
            DisplayState.OK,
            RuntimePresentation.displayState(runtime(state = AlertState.OK), NOW)
        )
        assertEquals(
            DisplayState.OVERSPEED,
            RuntimePresentation.displayState(runtime(state = AlertState.OVERSPEED, overspeedKmh = 10), NOW)
        )
    }

    @Test
    fun seuilDePeremptionInclusifA7000Ms() {
        val limite = RuntimePresentation.STALE_FIX_MS
        val aLaLimite = runtime(lastUpdateMs = NOW - limite)
        val justeApres = runtime(lastUpdateMs = NOW - limite - 1L)

        assertFalse(RuntimePresentation.isStale(aLaLimite, NOW))
        assertEquals(DisplayState.OK, RuntimePresentation.displayState(aLaLimite, NOW))

        assertTrue(RuntimePresentation.isStale(justeApres, NOW))
        assertEquals(DisplayState.WAITING_GPS, RuntimePresentation.displayState(justeApres, NOW))
        assertNull(RuntimePresentation.detail(justeApres, NOW))
    }

    @Test
    fun detailVitesseEtLimiteQuandLimiteConnue() {
        val r = runtime(speedKmh = 48, limitKmh = 50)
        assertEquals(SpeedDetail.SpeedAndLimit(48, 50), RuntimePresentation.detail(r, NOW))
    }

    @Test
    fun detailSignaleUneLimiteDeduite() {
        val r = runtime(speedKmh = 48, limitKmh = 50, limitInferred = true)
        assertEquals(SpeedDetail.SpeedAndLimit(48, 50, true), RuntimePresentation.detail(r, NOW))
    }

    @Test
    fun detailVitesseSeuleQuandLimiteInconnue() {
        val r = runtime(state = AlertState.UNKNOWN_LIMIT, speedKmh = 48, limitKmh = null)
        assertEquals(SpeedDetail.SpeedOnly(48), RuntimePresentation.detail(r, NOW))
    }

    @Test
    fun detailVitesseZeroALArretAvecReleveFrais() {
        val r = runtime(state = AlertState.STOPPED, speedKmh = 0, limitKmh = null)
        assertEquals(SpeedDetail.SpeedOnly(0), RuntimePresentation.detail(r, NOW))
    }

    companion object {
        private const val NOW = 100_000L
    }
}
