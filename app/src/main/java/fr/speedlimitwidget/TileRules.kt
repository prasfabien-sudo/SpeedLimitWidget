package fr.speedlimitwidget

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** Point geographique d un trace de route. */
internal data class GeoPoint(val lat: Double, val lon: Double)

/** Route au format stocke dans les tuiles. */
internal data class TileRoad(
    val limit: Int,
    val oneway: Boolean,
    val pts: List<GeoPoint>,
    val forwardLimit: Int? = null,
    val backwardLimit: Int? = null,
    val inferred: Boolean = false
)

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
        "fr:zone20" to 20,
        "zone30" to 30,
        "zone20" to 20
    )

    /** Tags OSM portant une limite explicite, essayes dans cet ordre. */
    private val LIMIT_TAGS = listOf(
        "maxspeed",
        "maxspeed:type",
        "source:maxspeed",
        "zone:maxspeed",
        "zone:traffic"
    )

    /** Tags de contexte essayes pour reconnaitre une zone urbaine. */
    private val CONTEXT_TAGS = listOf("zone:traffic", "source:maxspeed", "maxspeed:type", "zone:maxspeed")

    private val SIDEWALKS = setOf("yes", "both", "left", "right", "separate")
    private val URBAN_ABUTTERS = setOf("residential", "retail", "commercial")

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

    /** Limite explicite lue dans les tags OSM, ou null si aucun tag ne la donne. */
    fun explicitLimit(tags: Map<String, String>): Int? {
        for (key in LIMIT_TAGS) {
            parseMaxspeed(tags[key])?.let { return it }
        }
        return null
    }

    /** Vrai si les tags indiquent une zone urbaine (agglomeration) sans valeur de limite. */
    fun looksUrban(tags: Map<String, String>): Boolean {
        if (tags["lit"]?.trim()?.lowercase() == "yes") return true
        if (SIDEWALKS.contains(tags["sidewalk"]?.trim()?.lowercase() ?: "")) return true
        if (URBAN_ABUTTERS.contains(tags["abutters"]?.trim()?.lowercase() ?: "")) return true
        for (key in CONTEXT_TAGS) {
            val value = tags[key]?.trim()?.lowercase() ?: continue
            if (value.contains("urban") || value.contains("agglomeration")) return true
        }
        return false
    }

    /**
     * Limite deduite du code de la route francais quand aucun tag ne la donne : autoroute 130,
     * voirie locale urbaine 50 (indices urbains) ou rurale 80. Les autres classes restent
     * inconnues (sections a 90, voies privees, bretelles).
     */
    fun inferLimit(highway: String, tags: Map<String, String>): Int? = when (highway) {
        "motorway" -> 130
        "residential", "unclassified" -> if (looksUrban(tags)) 50 else 80
        else -> null
    }

    /** Construit une route de tuile a partir des tags OSM et d un trace ; null si inexploitable. */
    fun roadFromTags(tags: Map<String, String>, points: List<GeoPoint>): TileRoad? {
        if (points.size < 2) return null
        if (tags["area"]?.trim()?.lowercase() == "yes") return null
        val highway = tags["highway"]?.trim()?.lowercase() ?: return null
        if (!isDrivableHighway(highway)) return null

        val general = explicitLimit(tags) ?: if (highway == "living_street") 20 else null
        val forward = parseMaxspeed(tags["maxspeed:forward"])
        val backward = parseMaxspeed(tags["maxspeed:backward"])
        var inferred = false
        var limit = general ?: forward ?: backward
        if (limit == null) {
            limit = inferLimit(highway, tags) ?: return null
            inferred = true
        }

        val parsed = parseOneway(tags["oneway"])
        var oneway = parsed.first
        val reverse = parsed.second
        if (!oneway && tags["junction"]?.trim()?.lowercase() == "roundabout") {
            oneway = true
        }

        val ordered = if (reverse) points.reversed() else points
        val rounded = ordered.map { point -> GeoPoint(round6(point.lat), round6(point.lon)) }
        val forwardLimit = if (reverse) backward else forward
        val backwardLimit = if (reverse) forward else backward
        return TileRoad(limit, oneway, rounded, forwardLimit, backwardLimit, inferred)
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

    /** Contenu JSON d une tuile au format attendu par TileLimitProvider (version 2). */
    fun buildTileJson(roads: List<TileRoad>): String {
        val root = JSONObject()
        root.put("v", 2)
        val roadsArray = JSONArray()
        for (road in roads) {
            val obj = JSONObject()
            obj.put("limit", road.limit)
            obj.put("oneway", road.oneway)
            road.forwardLimit?.let { obj.put("fwd", it) }
            road.backwardLimit?.let { obj.put("bwd", it) }
            if (road.inferred) obj.put("inferred", true)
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