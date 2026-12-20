package fr.speedlimitwidget

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class TileArchiveTest {

    private val tempDir: File = Files.createTempDirectory("slw-tiles").toFile()
    private val tilesDir = File(tempDir, "tiles")

    @After
    fun cleanup() {
        tempDir.deleteRecursively()
    }

    private fun tileJson(limit: Int) =
        "{\"v\":1,\"roads\":[{\"limit\":$limit,\"oneway\":false,\"pts\":[[48.85,2.35],[48.86,2.35]]}]}"

    @Test
    fun ecritLesTuilesEtLesCompte() {
        val written = TileArchive.writeTiles(
            tilesDir,
            mapOf("tile_47_977.json" to tileJson(50), "tile_48_977.json" to tileJson(30))
        )
        assertEquals(2, written)
        assertEquals(2, TileArchive.countTiles(tilesDir))
        assertTrue(File(tilesDir, "tile_47_977.json").isFile)
        assertTrue(File(tilesDir, "tile_48_977.json").isFile)
    }

    @Test
    fun ignoreNomsEtContenusInvalides() {
        val written = TileArchive.writeTiles(
            tilesDir,
            mapOf(
                "../evil_tile.json" to tileJson(50),
                "notes.txt" to "bonjour",
                "tile_abc.json" to tileJson(30),
                "tile_47_977.json" to "pas du json",
                "tile_47_978.json" to tileJson(70)
            )
        )
        assertEquals(1, written)
        assertEquals(1, TileArchive.countTiles(tilesDir))
        assertTrue(File(tilesDir, "tile_47_978.json").isFile)
        assertFalse(File(tilesDir, "notes.txt").exists())
        assertFalse(File(tempDir, "evil_tile.json").exists())
        assertFalse(File(tilesDir, "tile_47_977.json").exists())
    }

    @Test
    fun remplaceUneTuileExistanteSansEffacerLesAutres() {
        TileArchive.writeTiles(
            tilesDir,
            mapOf("tile_1_1.json" to tileJson(50), "tile_2_2.json" to tileJson(30))
        )
        val written = TileArchive.writeTiles(tilesDir, mapOf("tile_1_1.json" to tileJson(70)))
        assertEquals(1, written)
        assertEquals(2, TileArchive.countTiles(tilesDir))
        assertTrue(File(tilesDir, "tile_1_1.json").readText().contains("\"limit\":70"))
        assertTrue(File(tilesDir, "tile_2_2.json").isFile)
        val leftovers = tilesDir.listFiles()?.filter { it.name.endsWith(".tmp") }.orEmpty()
        assertTrue(leftovers.isEmpty())
    }

    @Test
    fun effaceLesTuilesSansToucherAuxAutresFichiers() {
        TileArchive.writeTiles(tilesDir, mapOf("tile_1_1.json" to tileJson(50)))
        File(tilesDir, "autre.txt").writeText("x")
        TileArchive.clearTiles(tilesDir)
        assertEquals(0, TileArchive.countTiles(tilesDir))
        assertTrue(File(tilesDir, "autre.txt").isFile)
    }
}