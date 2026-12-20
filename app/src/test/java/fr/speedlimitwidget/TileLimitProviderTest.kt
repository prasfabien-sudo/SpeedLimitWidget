package fr.speedlimitwidget

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

class TileLimitProviderTest {

    private val tilesDir: File = Files.createTempDirectory("slw-provider").toFile()

    @After
    fun cleanup() {
        tilesDir.deleteRecursively()
    }

    private fun writeTile(lat: Double, lon: Double, limit: Int, oneway: Boolean = false) {
        val tileX = Math.floor(lon / TileLimitProvider.TILE_SIZE_DEG).toInt()
        val tileY = Math.floor(lat / TileLimitProvider.TILE_SIZE_DEG).toInt()
        val json = "{\"v\":1,\"roads\":[{\"limit\":$limit,\"oneway\":$oneway,\"pts\":[[$lat,$lon],[$lat,${lon + 0.001}]]}]}"
        File(tilesDir, "tile_${tileX}_$tileY.json").writeText(json)
    }

    @Test
    fun trouveLaLimiteDuSegmentLePlusProche() {
        writeTile(48.8566, 2.3522, 50)
        val provider = TileLimitProvider(tilesDir)
        // Environ 5 m au nord du segment : dans la tolerance de 25 m.
        assertEquals(50, provider.limitFor(48.85665, 2.3524, null))
        // Environ 150 m au nord : hors tolerance.
        assertNull(provider.limitFor(48.8580, 2.3524, null))
    }

    @Test
    fun respecteLeSensUnique() {
        writeTile(48.8566, 2.3522, 50, oneway = true)
        val provider = TileLimitProvider(tilesDir)
        assertEquals(50, provider.limitFor(48.85665, 2.3524, 90.0))
        assertNull(provider.limitFor(48.85665, 2.3524, 270.0))
    }

    @Test
    fun invalideLeCacheApresInstallation() {
        val provider = TileLimitProvider(tilesDir)
        assertNull(provider.limitFor(48.85665, 2.3524, null))
        writeTile(48.8566, 2.3522, 70)
        // Le resultat negatif reste en cache tant que le cache n est pas invalide.
        assertNull(provider.limitFor(48.85665, 2.3524, null))
        TileLimitProvider.invalidateCache()
        assertEquals(70, provider.limitFor(48.85665, 2.3524, null))
    }

    @Test
    fun dossierAbsentDonneNull() {
        val provider = TileLimitProvider(File(tilesDir, "absent"))
        assertNull(provider.limitFor(48.8566, 2.3522, null))
    }
}