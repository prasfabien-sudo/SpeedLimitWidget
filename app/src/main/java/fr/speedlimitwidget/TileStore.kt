package fr.speedlimitwidget

import android.content.Context
import java.io.File

/** Acces Android au dossier prive des tuiles installees. */
object TileStore {

    const val DIR_NAME = "tiles"

    fun tilesDir(context: Context): File = File(context.filesDir, DIR_NAME)

    fun countTiles(context: Context): Int = TileArchive.countTiles(tilesDir(context))

    /** Retire toutes les tuiles installees et les zones telechargees associees. */
    fun clear(context: Context) {
        TileArchive.clearTiles(tilesDir(context))
        TileAreas.file(context.filesDir).delete()
        TileLimitProvider.invalidateCache()
    }
}