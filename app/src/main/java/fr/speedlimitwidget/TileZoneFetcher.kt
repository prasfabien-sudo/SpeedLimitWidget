package fr.speedlimitwidget

import android.content.Context
import android.util.Log

/** Recupere une zone de tuiles autour d une position et fusionne le resultat dans le stockage prive. */
internal object TileZoneFetcher {

    private const val TAG = "TileZone"

    data class Outcome(val roadCount: Int, val tileCount: Int, val area: TileArea)

    fun fetchZone(
        context: Context,
        lat: Double,
        lon: Double,
        radiusKm: Double = TileAreas.DEFAULT_RADIUS_KM,
        progress: (String) -> Unit = {}
    ): Outcome {
        val app = context.applicationContext
        val bbox = TileAreas.bboxForDisk(lat, lon, radiusKm)
        val endpoints = OverpassClient.endpoints(Prefs(app).overpassEndpoints)
        val roads = OverpassClient.fetchRoads(bbox, endpoints, progress)

        val contents = LinkedHashMap<String, String>()
        for ((key, tileRoads) in TileRules.groupByTile(roads)) {
            contents[TileRules.tileFileName(key)] = TileRules.buildTileJson(tileRoads)
        }
        val written = TileArchive.writeTiles(TileStore.tilesDir(app), contents)
        TileLimitProvider.invalidateCache()

        val area = TileArea(bbox, System.currentTimeMillis())
        val areasFile = TileAreas.file(app.filesDir)
        TileAreas.save(areasFile, TileAreas.addArea(TileAreas.load(areasFile), area))

        Log.d(TAG, "Zone ${bbox.minLat},${bbox.minLon} : ${roads.size} routes, ${contents.size} tuiles ($written ecrites)")
        return Outcome(roads.size, written, area)
    }
}