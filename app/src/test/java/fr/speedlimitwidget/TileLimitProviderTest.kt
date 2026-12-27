package fr.speedlimitwidget

import org.json.JSONArray
import org.json.JSONObject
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

    /** Ajoute une route (trace de 0,001 degre vers l est) a la tuile qui la contient. */
    private fun writeRoad(
        lat: Double,
        lon: Double,
        limit: Int,
        oneway: Boolean = false,
        fwd: Int? = null,
        bwd: Int? = null,
        inferred: Boolean = false
    ) {
        val tileX = Math.floor(lon / TileLimitProvider.TILE_SIZE_DEG).toInt()
        val tileY = Math.floor(lat / TileLimitProvider.TILE_SIZE_DEG).toInt()
        val file = File(tilesDir, "tile_${tileX}_$tileY.json")
        val roads = if (file.isFile) {
            JSONObject(file.readText(Charsets.UTF_8)).getJSONArray("roads")
        } else {
            JSONArray()
        }
        val road = JSONObject()
        road.put("limit", limit)
        road.put("oneway", oneway)
        fwd?.let { road.put("fwd", it) }
        bwd?.let { road.put("bwd", it) }
        if (inferred) road.put("inferred", true)
        road.put(
            "pts",
            JSONArray()
                .put(JSONArray().put(lat).put(lon))
                .put(JSONArray().put(lat).put(lon + 0.001))
        )
        roads.put(road)
        val root = JSONObject()
        root.put("v", 2)
        root.put("roads", roads)
        file.writeText(root.toString())
    }

    @Test
    fun trouveLaLimiteDuSegmentLePlusProche() {
        writeRoad(48.8566, 2.3522, 50)
        val provider = TileLimitProvider(tilesDir)
        // Environ 5 m au nord du segment : dans la tolerance de 25 m.
        assertEquals(LimitResult(50), provider.limitFor(48.85665, 2.3524, null))
        // Environ 150 m au nord : hors tolerance.
        assertNull(provider.limitFor(48.8580, 2.3524, null))
    }

    @Test
    fun repliSansContrainteDeSensQuandLeCapEstInverse() {
        writeRoad(48.8566, 2.3522, 50, oneway = true)
        val provider = TileLimitProvider(tilesDir)
        assertEquals(LimitResult(50), provider.limitFor(48.85665, 2.3524, 90.0))
        // Cap oppose (tag oneway errone ou cap GPS bruite) : la route reste trouvee.
        assertEquals(LimitResult(50), provider.limitFor(48.85665, 2.3524, 270.0))
    }

    @Test
    fun repliJusqua50MetresQuandLeGpsDerive() {
        writeRoad(48.8566, 2.3522, 50)
        val provider = TileLimitProvider(tilesDir)
        // Environ 33 m au nord : hors de 25 m, dans les 50 m.
        assertEquals(LimitResult(50), provider.limitFor(48.8569, 2.3524, null))
        // Environ 67 m au nord : hors des 50 m.
        assertNull(provider.limitFor(48.8572, 2.3524, null))
    }

    @Test
    fun litLesLimitesParSens() {
        writeRoad(48.8566, 2.3522, 30, fwd = 30, bwd = 50)
        val provider = TileLimitProvider(tilesDir)
        assertEquals(LimitResult(30), provider.limitFor(48.85665, 2.3524, 90.0))
        assertEquals(LimitResult(50), provider.limitFor(48.85665, 2.3524, 270.0))
    }

    @Test
    fun respecteLeReglageDesLimitesDeduites() {
        writeRoad(48.8566, 2.3522, 50, inferred = true)
        val refuse = TileLimitProvider(tilesDir, allowInferred = { false })
        assertNull(refuse.limitFor(48.85665, 2.3524, null))
        val accepte = TileLimitProvider(tilesDir, allowInferred = { true })
        assertEquals(LimitResult(50, true), accepte.limitFor(48.85665, 2.3524, null))
    }

    @Test
    fun prefereUneLimiteExpliciteMemePlusLoin() {
        writeRoad(48.8566, 2.3522, 30, inferred = true)
        writeRoad(48.8568, 2.3522, 50)
        val provider = TileLimitProvider(tilesDir)
        assertEquals(LimitResult(50, false), provider.limitFor(48.85665, 2.3524, null))
    }

    @Test
    fun invalideLeCacheApresInstallation() {
        val provider = TileLimitProvider(tilesDir)
        assertNull(provider.limitFor(48.85665, 2.3524, null))
        writeRoad(48.8566, 2.3522, 70)
        // Le resultat negatif reste en cache tant que le cache n est pas invalide.
        assertNull(provider.limitFor(48.85665, 2.3524, null))
        TileLimitProvider.invalidateCache()
        assertEquals(LimitResult(70), provider.limitFor(48.85665, 2.3524, null))
    }

    @Test
    fun dossierAbsentDonneNull() {
        val provider = TileLimitProvider(File(tilesDir, "absent"))
        assertNull(provider.limitFor(48.8566, 2.3522, null))
    }
}