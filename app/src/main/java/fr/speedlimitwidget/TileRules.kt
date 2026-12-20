package fr.speedlimitwidget

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** Point geographique d un trace de route. */
internal data class GeoPoint(val lat: Double, val lon: Double)

/** Route au format stocke dans les tuiles. */
internal data class TileRoad(val limit: Int, val oneway: Boolean, val pts: List<GeoPoint>)

/**
 * Regles de transformation OSM vers tuiles, alignees sur le pipeline (pipeline/lib).
 * Les memes valeurs et la meme grille de 0,05 degre sont utilisees des deux cotes.
 */
internal object TileRules {

    const val TILE_SIZE_DEG = 0.05

    private val DRIVABLE_HIGHWAYS = setOf(
        "motorway", "motorway_link", "trunk", "trunk_link", "primary", "primary_link",
        "secondary", "secondary_link", "tertiary", "tertiary_link",
        "unclassified", "residential", "living_street", "service", "road"
    )

    private val MAXSPEED_CODES = mapOf(
        "walk" to 20,
        "fr:urban" to 50,
        "fr:agglomeration" to 50,
        "fr:rural" to 80,
        "fr:hors_agglomeration" to 80,
        "fr:motorway" to 130,
        "fr:zone30" to 30,
        "zone30" to 30
    )

    private val SPACES = Regex("""\s+""")
    private val MPH = Regex("""^(\d{1,3}(?:\.\d+)?) mph$""")
    private val KMH = Regex("""^(\d{1,3}(?:\.\d+)?)(?: km/h| kmh| kph)?$""")
    private val CODED = Regex("""^(?:[a-z]{2}:)?(?:zone[:_]?)?(\d{1,3})$""")

    /** Convertit une valeur OSM de maxspeed en km/h, ou null si elle est inexploitable. */
    fun parseMaxspeed(value: String?): Int? {
        val raw = value?.trim()?.lowercase()?.replace(SPACES, " ") ?: return null
        if (raw.isEmpty()) return null
        MAXSPEED_CODES[raw]?.let { return it }
        MPH.matchEntire(raw)?.let { match -> return validLimit(match.groupValues[1].toDouble() * 1.609344) }
        KMH.matchEntire(raw)?.let { match -> return validLimit(match.groupValues[1].toDouble()) }
        CODED.matchEntire(raw)?.let { match -> return validLimit(match.groupValues[1].toDouble()) }
        return null
    }

    private fun validLimit(value: Double): Int? {
        if (!value.isFinite() || value < 5.0 || value > 200.0) return null
        return Math.round(value).toInt()
    }

    /** Sens unique : retourne (oneway, trace inverse). */
    fun parseOneway(value: String?): Pair<Boolean, Boolean> {
        val raw = value?.trim()?.lowercase() ?: return Pair(false, false)
        if (raw == "-1" || raw == "reverse") return Pair(true, true)
        if (raw == "yes" || raw == "true" || raw == "1") return Pair(true, false)
        return Pair(false, false)
    }

    fun isDrivableHighway(highway: String?): Boolean =
        DRIVABLE_HIGHWAYS.contains(highway?.trim()?.lowercase() ?: "")

    /** Construit une route de tuile a partir des tags OSM et d un trace ; null si inexploitable. */
    fun roadFromTags(tags: Map<String, String>, points: List<GeoPoint>): TileRoad? {
        if (points.size < 2) return null
        if (tags["area"]?.trim()?.lowercase() == "yes") return null
        val highway = tags["highway"]?.trim()?.lowercase() ?: return null
        if (!isDrivableHighway(highway)) return null

        var limit = parseMaxspeed(tags["maxspeed"])
        if (limit == null && highway == "living_street") limit = 20
        if (limit == null) return null

        val parsed = parseOneway(tags["oneway"])
        var oneway = parsed.first
        val reverse = parsed.second
        if (!oneway && tags["junction"]?.trim()?.lowercase() == "roundabout") {
            oneway = true
        }

        val ordered = if (reverse) points.reversed() else points
        val rounded = ordered.map { point -> GeoPoint(round6(point.lat), round6(point.lon)) }
        return TileRoad(limit, oneway, rounded)
    }

    private fun round6(value: Double): Double = Math.round(value * 1_000_000.0) / 1_000_000.0

    /** Cle de la tuile contenant le point, avec la meme formule que TileLimitProvider. */
    fun tileKeyFor(lat: Double, lon: Double): String {
        val tileX = floor(lon / TILE_SIZE_DEG).toInt()
        val tileY = floor(lat / TILE_SIZE_DEG).toInt()
        return "${tileX}_$tileY"
    }

    fun tileFileName(key: String): String = "tile_$key.json"

    /**
     * Tuiles touchees par une route : tuiles des sommets et echantillonnage des segments
     * pour couvrir les tuiles traversees sans sommet interieur.
     */
    fun tilesForRoad(points: List<GeoPoint>): Set<String> {
        val keys = LinkedHashSet<String>()
        for (index in points.indices) {
            val point = points[index]
            keys.add(tileKeyFor(point.lat, point.lon))
            if (index == 0) continue
            val previous = points[index - 1]
            val span = max(Math.abs(point.lat - previous.lat), Math.abs(point.lon - previous.lon))
            val steps = max(1, ceil(span / TILE_SIZE_DEG).toInt())
            for (step in 1 until steps) {
                val ratio = step.toDouble() / steps
                keys.add(
                    tileKeyFor(
                        previous.lat + (point.lat - previous.lat) * ratio,
                        previous.lon + (point.lon - previous.lon) * ratio
                    )
                )
            }
        }
        return keys
    }

    /** Regroupe les routes par tuile (cle de tuile vers routes). */
    fun groupByTile(roads: List<TileRoad>): Map<String, List<TileRoad>> {
        val grouped = LinkedHashMap<String, MutableList<TileRoad>>()
        for (road in roads) {
            for (key in tilesForRoad(road.pts)) {
                grouped.getOrPut(key) { ArrayList() }.add(road)
            }
        }
        return grouped
    }

    /** Contenu JSON d une tuile au format attendu par TileLimitProvider. */
    fun buildTileJson(roads: List<TileRoad>): String {
        val root = JSONObject()
        root.put("v", 1)
        val roadsArray = JSONArray()
        for (road in roads) {
            val obj = JSONObject()
            obj.put("limit", road.limit)
            obj.put("oneway", road.oneway)
            val ptsArray = JSONArray()
            for (point in road.pts) {
                ptsArray.put(JSONArray().put(point.lat).put(point.lon))
            }
            obj.put("pts", ptsArray)
            roadsArray.put(obj)
        }
        root.put("roads", roadsArray)
        return root.toString()
    }
}