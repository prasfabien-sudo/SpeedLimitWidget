package fr.speedlimitwidget

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max

/** Fournit la limite legale (km/h) pour une position, ou null si elle est inconnue. */
interface LimitProvider {
    fun limitFor(lat: Double, lon: Double, bearingDeg: Double?): Int?
}

/**
 * Recherche la limite dans des tuiles JSON locales (grille de 0,05 degre).
 *
 * Format : <tilesDir>/tile_<x>_<y>.json
 * { "v": 1, "roads": [ { "limit": 50, "oneway": false, "pts": [[lat, lon], ...] } ] }
 */
class TileLimitProvider(
    private val tilesDir: File,
    private val maxDistanceMeters: Double = 25.0
) : LimitProvider {

    private data class LatLon(val lat: Double, val lon: Double)
    private data class Road(val limit: Int, val oneway: Boolean, val points: List<LatLon>)
    private data class SegmentMatch(val distance: Double, val limit: Int)

    private val cache = HashMap<String, List<Road>>()
    private var cacheGeneration = generation

    override fun limitFor(lat: Double, lon: Double, bearingDeg: Double?): Int? {
        if (cacheGeneration != generation) {
            cache.clear()
            cacheGeneration = generation
        }
        if (!tilesDir.isDirectory) return null
        val tileX = floor(lon / TILE_SIZE_DEG).toInt()
        val tileY = floor(lat / TILE_SIZE_DEG).toInt()

        var best: SegmentMatch? = null
        for (dx in -1..1) {
            for (dy in -1..1) {
                val roads = loadTile(tileX + dx, tileY + dy)
                for (road in roads) {
                    for (index in 0 until road.points.size - 1) {
                        val match = matchSegment(lat, lon, bearingDeg, road.points[index], road.points[index + 1], road)
                        if (match != null && (best == null || match.distance < best.distance)) {
                            best = match
                        }
                    }
                }
            }
        }
        return best?.limit
    }

    private fun matchSegment(
        lat: Double,
        lon: Double,
        bearingDeg: Double?,
        from: LatLon,
        to: LatLon,
        road: Road
    ): SegmentMatch? {
        val metersPerDegLat = 111_320.0
        val meanLat = Math.toRadians((lat + from.lat + to.lat) / 3.0)
        val metersPerDegLon = metersPerDegLat * cos(meanLat)

        val x1 = (from.lon - lon) * metersPerDegLon
        val y1 = (from.lat - lat) * metersPerDegLat
        val x2 = (to.lon - lon) * metersPerDegLon
        val y2 = (to.lat - lat) * metersPerDegLat

        val segDx = x2 - x1
        val segDy = y2 - y1
        val segLenSq = segDx * segDx + segDy * segDy
        if (segLenSq < 1e-6) return null

        val t = max(0.0, kotlin.math.min(1.0, -(x1 * segDx + y1 * segDy) / segLenSq))
        val distance = hypot(x1 + t * segDx, y1 + t * segDy)
        if (distance > maxDistanceMeters) return null

        if (bearingDeg != null && road.oneway) {
            val segmentBearing = Math.toDegrees(atan2(segDx, segDy))
            if (angleDiff(bearingDeg, segmentBearing) > 90.0) return null
        }
        return SegmentMatch(distance, road.limit)
    }

    private fun angleDiff(a: Double, b: Double): Double {
        var diff = (a - b) % 360.0
        if (diff > 180.0) diff -= 360.0
        if (diff < -180.0) diff += 360.0
        return abs(diff)
    }

    private fun loadTile(tileX: Int, tileY: Int): List<Road> {
        val key = "${tileX}_$tileY"
        cache[key]?.let { return it }
        if (cache.size > MAX_CACHED_TILES) cache.clear()

        val file = File(tilesDir, "tile_${tileX}_${tileY}.json")
        val roads: List<Road> = if (file.isFile) parseTile(file) else emptyList()
        cache[key] = roads
        return roads
    }

    private fun parseTile(file: File): List<Road> {
        return try {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val array = root.optJSONArray("roads") ?: JSONArray()
            val result = ArrayList<Road>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val limit = obj.optInt("limit", 0)
                if (limit <= 0) continue
                val oneway = obj.optBoolean("oneway", false)
                val pts = obj.optJSONArray("pts") ?: continue
                val points = ArrayList<LatLon>(pts.length())
                for (j in 0 until pts.length()) {
                    val pt = pts.optJSONArray(j) ?: continue
                    if (pt.length() >= 2) {
                        points.add(LatLon(pt.getDouble(0), pt.getDouble(1)))
                    }
                }
                if (points.size >= 2) {
                    result.add(Road(limit, oneway, points))
                }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        const val TILE_SIZE_DEG = 0.05
        private const val MAX_CACHED_TILES = 64

        @Volatile
        private var generation = 0L

        /** Vide le cache de toutes les instances apres une installation ou un retrait de tuiles. */
        fun invalidateCache() {
            generation++
        }
    }
}
