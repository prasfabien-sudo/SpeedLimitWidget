package fr.speedlimitwidget

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class TileAreasTest {

    private val tempDir: File = Files.createTempDirectory("slw-areas").toFile()

    @After
    fun cleanup() {
        tempDir.deleteRecursively()
    }

    @Test
    fun empriseDunDisqueContientLeCentreEtLesBords() {
        val bbox = TileAreas.bboxForDisk(48.8566, 2.3522, 10.0)
        assertEquals(2.3522, (bbox.minLon + bbox.maxLon) / 2.0, 1e-9)
        assertEquals(48.8566, (bbox.minLat + bbox.maxLat) / 2.0, 1e-9)
        val halfLat = bbox.maxLat - 48.8566
        assertTrue(halfLat > 0.08 && halfLat < 0.1)
        assertTrue(bbox.maxLon - 2.3522 > 0.1)
    }

    @Test
    fun couvertureExigeQueToutLeDisqueDeDeclenchementSoitCouvert() {
        val area = TileArea(TileAreas.bboxForDisk(48.8566, 2.3522, 10.0), 1000L)
        assertTrue(TileAreas.isDiskCovered(listOf(area), 48.8566, 2.3522, 2.0))
        assertFalse(TileAreas.isDiskCovered(emptyList(), 48.8566, 2.3522, 2.0))

        // Position a environ 730 m du bord est : le disque de 2 km depasse de l emprise.
        val justInside = area.bbox.maxLon - 0.01
        assertFalse(TileAreas.isDiskCovered(listOf(area), 48.8566, justInside, 2.0))

        // Deux zones jointives couvrent un disque a cheval sur la limite.
        val west = TileArea(BBox(0.0, 48.0, 2.36, 49.0), 1000L)
        val east = TileArea(BBox(2.36, 48.0, 4.0, 49.0), 1000L)
        assertTrue(TileAreas.isDiskCovered(listOf(west, east), 48.5, 2.36, 2.0))
    }

    @Test
    fun peremptionEstBaseeSurLaZoneLaPlusRecente() {
        val now = 10_000_000_000L
        val recent = TileArea(BBox(0.0, 0.0, 1.0, 1.0), now - 1000L)
        val old = TileArea(BBox(0.0, 0.0, 1.0, 1.0), now - TileAreas.STALE_AFTER_MS - 1000L)
        assertFalse(TileAreas.isStaleAt(listOf(recent), 0.5, 0.5, now))
        assertTrue(TileAreas.isStaleAt(listOf(old), 0.5, 0.5, now))
        assertFalse(TileAreas.isStaleAt(listOf(old, recent), 0.5, 0.5, now))
        assertTrue(TileAreas.isStaleAt(emptyList(), 0.5, 0.5, now))
    }

    @Test
    fun ajoutDeZoneRetireLesZonesEnglobees() {
        val small = TileArea(BBox(0.0, 0.0, 0.1, 0.1), 1L)
        val big = TileArea(BBox(-1.0, -1.0, 1.0, 1.0), 2L)
        val updated = TileAreas.addArea(listOf(small), big)
        assertEquals(1, updated.size)
        assertEquals(big, updated[0])
        val appended = TileAreas.addArea(updated, TileArea(BBox(5.0, 5.0, 6.0, 6.0), 3L))
        assertEquals(2, appended.size)
    }

    @Test
    fun enregistrementEtLectureDesZones() {
        val file = TileAreas.file(tempDir)
        assertTrue(TileAreas.load(file).isEmpty())
        val areas = listOf(
            TileArea(BBox(1.0, 2.0, 3.0, 4.0), 1234L),
            TileArea(BBox(-1.0, -2.0, -0.5, -1.5), 5678L)
        )
        TileAreas.save(file, areas)
        assertEquals(areas, TileAreas.load(file))
    }
}