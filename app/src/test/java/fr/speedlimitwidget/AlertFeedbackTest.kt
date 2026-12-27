package fr.speedlimitwidget

import org.junit.Assert.assertEquals
import org.junit.Test

class AlertFeedbackTest {

    @Test
    fun valeurMemoriseeReconnue() {
        assertEquals(AlertFeedback.SOUND, AlertFeedback.fromStored("SOUND"))
        assertEquals(AlertFeedback.VIBRATION, AlertFeedback.fromStored("VIBRATION"))
        assertEquals(AlertFeedback.BOTH, AlertFeedback.fromStored("BOTH"))
    }

    @Test
    fun valeurAbsenteOuInconnueRetombeSurSonEtVibreur() {
        assertEquals(AlertFeedback.BOTH, AlertFeedback.fromStored(null))
        assertEquals(AlertFeedback.BOTH, AlertFeedback.fromStored(""))
        assertEquals(AlertFeedback.BOTH, AlertFeedback.fromStored("INCONNU"))
    }

    @Test
    fun ordreDesModesAligneSurLeMenu() {
        assertEquals(
            listOf(AlertFeedback.SOUND, AlertFeedback.VIBRATION, AlertFeedback.BOTH),
            Prefs.FEEDBACK_VALUES.toList()
        )
    }
}
