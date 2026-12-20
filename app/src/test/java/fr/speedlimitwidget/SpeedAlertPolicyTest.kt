package fr.speedlimitwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedAlertPolicyTest {

    @Test
    fun arretSansLimiteEtVitesseNulleRestentSansAlerte() {
        val policy = SpeedAlertPolicy()

        val arret = policy.evaluate(0L, 0.0, 50, 0, 15)
        assertEquals(AlertState.STOPPED, arret.state)
        assertEquals(0, arret.speedKmh)
        assertFalse(arret.alertNow)

        val presqueArret = policy.evaluate(1000L, 4.9, 50, 0, 15)
        assertEquals(AlertState.STOPPED, presqueArret.state)
        assertFalse(presqueArret.alertNow)

        val sansVitesse = policy.evaluate(2000L, null, 50, 0, 15)
        assertEquals(AlertState.STOPPED, sansVitesse.state)
        assertFalse(sansVitesse.alertNow)
    }

    @Test
    fun limiteInconnueDonneEtatInconnuSansAlerte() {
        val policy = SpeedAlertPolicy()
        val decision = policy.evaluate(0L, 50.0, null, 0, 15)
        assertEquals(AlertState.UNKNOWN_LIMIT, decision.state)
        assertNull(decision.limitKmh)
        assertEquals(0, decision.overspeedKmh)
        assertFalse(decision.alertNow)
    }

    @Test
    fun excesConfirmeApresDelaiDeConfirmation() {
        val policy = SpeedAlertPolicy()

        val debut = policy.evaluate(0L, 60.0, 50, 0, 15)
        assertEquals(AlertState.OK, debut.state)
        assertFalse(debut.alertNow)

        val avant = policy.evaluate(1999L, 60.0, 50, 0, 15)
        assertEquals(AlertState.OK, avant.state)
        assertFalse(avant.alertNow)

        val confirme = policy.evaluate(2000L, 60.0, 50, 0, 15)
        assertEquals(AlertState.OVERSPEED, confirme.state)
        assertTrue(confirme.alertNow)
        assertFalse(confirme.reminderNow)
        assertEquals(10, confirme.overspeedKmh)
    }

    @Test
    fun rappelPeriodiqueSelonLaCadence() {
        val policy = SpeedAlertPolicy()
        policy.evaluate(0L, 60.0, 50, 0, 15)
        val confirme = policy.evaluate(2000L, 60.0, 50, 0, 15)
        assertTrue(confirme.alertNow)

        val avantRappel = policy.evaluate(16_999L, 60.0, 50, 0, 15)
        assertFalse(avantRappel.alertNow)
        assertFalse(avantRappel.reminderNow)

        val rappel = policy.evaluate(17_000L, 60.0, 50, 0, 15)
        assertEquals(AlertState.OVERSPEED, rappel.state)
        assertFalse(rappel.alertNow)
        assertTrue(rappel.reminderNow)
    }

    @Test
    fun alerteUniqueSansRappel() {
        val policy = SpeedAlertPolicy()
        policy.evaluate(0L, 60.0, 50, 0, 0)
        val confirme = policy.evaluate(2000L, 60.0, 50, 0, 0)
        assertTrue(confirme.alertNow)

        val plusTard = policy.evaluate(60_000L, 60.0, 50, 0, 0)
        assertEquals(AlertState.OVERSPEED, plusTard.state)
        assertFalse(plusTard.alertNow)
        assertFalse(plusTard.reminderNow)
    }

    @Test
    fun retourAOkSousLaLimiteMoinsHysteresis() {
        val policy = SpeedAlertPolicy()
        policy.evaluate(0L, 60.0, 50, 0, 15)
        policy.evaluate(2000L, 60.0, 50, 0, 15)

        val dansHysteresis = policy.evaluate(3000L, 47.0, 50, 0, 15)
        assertEquals(AlertState.OVERSPEED, dansHysteresis.state)

        val retour = policy.evaluate(4000L, 46.0, 50, 0, 15)
        assertEquals(AlertState.OK, retour.state)
        assertEquals(0, retour.overspeedKmh)
        assertFalse(retour.alertNow)
        assertFalse(retour.reminderNow)
    }

    @Test
    fun toleranceDecaleLeSeuilDeDepassement() {
        val policy = SpeedAlertPolicy()

        val sousTolerance = policy.evaluate(0L, 54.0, 50, 5, 15)
        assertEquals(AlertState.OK, sousTolerance.state)

        val premierDepassement = policy.evaluate(3000L, 56.0, 50, 5, 15)
        assertEquals(AlertState.OK, premierDepassement.state)
        assertFalse(premierDepassement.alertNow)

        val confirme = policy.evaluate(5000L, 56.0, 50, 5, 15)
        assertEquals(AlertState.OVERSPEED, confirme.state)
        assertTrue(confirme.alertNow)
        assertEquals(6, confirme.overspeedKmh)
    }
}
