package fr.speedlimitwidget

import java.io.File

/**
 * Ecriture des tuiles OSM locales dans un dossier donne, sans dependance Android
 * afin d etre testable sur JVM. Format : tile_<x>_<y>.json
 */
internal object TileArchive {

    private val TILE_NAME = Regex("""tile_-?\d+_-?\d+\.json""")

    fun countTiles(tilesDir: File): Int = tileFiles(tilesDir).size

    fun clearTiles(tilesDir: File) {
        tileFiles(tilesDir).forEach { it.delete() }
    }

    /**
     * Fusionne des tuiles deja construites (nom de fichier vers contenu JSON) sans effacer
     * les autres tuiles deja installees. Chaque fichier est ecrit via un temporaire.
     */
    fun writeTiles(tilesDir: File, tiles: Map<String, String>): Int {
        if (tiles.isEmpty()) return 0
        if (!tilesDir.isDirectory && !tilesDir.mkdirs()) return 0
        var written = 0
        for ((name, content) in tiles) {
            if (!TILE_NAME.matches(name)) continue
            val data = content.toByteArray(Charsets.UTF_8)
            if (!looksLikeTile(data)) continue
            val target = File(tilesDir, name)
            val temp = File(tilesDir, "$name.tmp")
            try {
                temp.writeBytes(data)
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                written++
            } catch (_: Exception) {
                temp.delete()
            }
        }
        return written
    }

    private fun tileFiles(tilesDir: File): List<File> =
        tilesDir.listFiles { file -> file.isFile && TILE_NAME.matches(file.name) }?.toList() ?: emptyList()

    private fun looksLikeTile(data: ByteArray): Boolean {
        if (data.isEmpty()) return false
        val text = String(data, Charsets.UTF_8)
        return text.trimStart().startsWith("{") && text.contains("\"roads\"")
    }
}