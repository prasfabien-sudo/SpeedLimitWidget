package fr.speedlimitwidget

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import kotlin.math.max

/**
 * Client Overpass minimal : recupere les routes limitees d une emprise. Les miroirs sont
 * essayes successivement en cas d erreur ou de reponse inexploitable ; l emprise n est
 * decoupee que pour les depassements de delai ou de memoire, avec temporisation.
 */
internal object OverpassClient {

    val DEFAULT_ENDPOINTS = listOf(
        "https://overpass.openstreetmap.fr/api/interpreter",
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
        "https://maps.mail.ru/osm/tools/overpass/api/interpreter"
    )

    private const val MIN_CELL_DEG = 0.0125
    private const val MAX_DEPTH = 6
    private const val REQUEST_DELAY_MS = 1200L
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 120_000
    private const val USER_AGENT = "SpeedLimitWidget (Android; tuiles de limites OSM)"
    private const val MAX_REQUESTS_PER_FETCH = 64
    private const val MAX_RESPONSE_CHARS = 8 * 1024 * 1024
    private const val MAX_ERROR_CHARS = 64 * 1024

    /** Erreur Overpass ; [splittable] indique qu un decoupage de l emprise peut aider. */
    class OverpassException(message: String, val splittable: Boolean = false) : Exception(message)

    /** Miroirs a utiliser : surcharge eventuelle (tests) sinon liste par defaut. */
    fun endpoints(configured: String?): List<String> {
        val custom = configured
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        return custom.ifEmpty { DEFAULT_ENDPOINTS }
    }

    fun buildQuery(bbox: BBox): String {
        val raw = "${bbox.minLat},${bbox.minLon},${bbox.maxLat},${bbox.maxLon}"
        return "[out:json][timeout:180];\n(\n" +
            "  way[\"highway\"][\"maxspeed\"]($raw);\n" +
            "  way[\"highway\"][\"maxspeed:forward\"]($raw);\n" +
            "  way[\"highway\"][\"maxspeed:backward\"]($raw);\n" +
            "  way[\"highway\"][\"maxspeed:type\"]($raw);\n" +
            "  way[\"highway\"][\"source:maxspeed\"]($raw);\n" +
            "  way[\"highway\"][\"zone:maxspeed\"]($raw);\n" +
            "  way[\"highway\"][\"zone:traffic\"]($raw);\n" +
            "  way[\"highway\"=\"living_street\"]($raw);\n" +
            "  way[\"highway\"=\"residential\"]($raw);\n" +
            "  way[\"highway\"=\"unclassified\"]($raw);\n" +
            "  way[\"highway\"=\"motorway\"]($raw);\n" +
            ");\nout geom;"
    }

    /** Recupere les routes d une emprise, en decoupant recursivement si necessaire. */
    fun fetchRoads(bbox: BBox, endpoints: List<String>, progress: (String) -> Unit = {}): List<TileRoad> =
        fetchCell(bbox, endpoints, 0, progress, RequestBudget(MAX_REQUESTS_PER_FETCH))

    private fun fetchCell(
        bbox: BBox,
        endpoints: List<String>,
        depth: Int,
        progress: (String) -> Unit,
        budget: RequestBudget
    ): List<TileRoad> {
        try {
            return requestRoads(endpoints, buildQuery(bbox), budget)
        } catch (error: OverpassException) {
            val canSplit = error.splittable && max(bbox.width, bbox.height) > MIN_CELL_DEG * 1.05 && depth < MAX_DEPTH
            if (!canSplit) throw error
            progress("Zone trop grande pour Overpass : découpage")
            Thread.sleep(REQUEST_DELAY_MS)
            val midLon = (bbox.minLon + bbox.maxLon) / 2.0
            val midLat = (bbox.minLat + bbox.maxLat) / 2.0
            val halves = listOf(
                BBox(bbox.minLon, bbox.minLat, midLon, midLat),
                BBox(midLon, bbox.minLat, bbox.maxLon, midLat),
                BBox(bbox.minLon, midLat, midLon, bbox.maxLat),
                BBox(midLon, midLat, bbox.maxLon, bbox.maxLat)
            )
            val roads = ArrayList<TileRoad>()
            for ((index, half) in halves.withIndex()) {
                roads.addAll(fetchCell(half, endpoints, depth + 1, progress, budget))
                if (index < halves.size - 1) Thread.sleep(REQUEST_DELAY_MS)
            }
            return roads
        }
    }

    /** Essaie les miroirs l un apres l autre ; ne reussit que sur une reponse exploitable. */
    private fun requestRoads(endpoints: List<String>, query: String, budget: RequestBudget): List<TileRoad> {
        var lastError: OverpassException? = null
        var splittableSeen = false
        for (endpoint in endpoints) {
            try {
                return parseRoads(requestOne(endpoint, query, budget))
            } catch (error: OverpassException) {
                lastError = error
                if (error.splittable) splittableSeen = true
            }
        }
        if (splittableSeen) {
            throw OverpassException("Serveur Overpass saturé (délai dépassé).", splittable = true)
        }
        throw lastError ?: OverpassException("Serveurs Overpass momentanément indisponibles.")
    }

    private fun requestOne(endpoint: String, query: String, budget: RequestBudget): String {
        if (!budget.tryUse()) {
            throw OverpassException("Serveurs Overpass trop sollicités, réessayez plus tard.")
        }
        val connection = try {
            URL(endpoint).openConnection() as HttpURLConnection
        } catch (_: Exception) {
            throw OverpassException("Adresse de serveur Overpass invalide.")
        }
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", USER_AGENT)
            val body = ("data=" + URLEncoder.encode(query, "UTF-8")).toByteArray(Charsets.UTF_8)
            connection.outputStream.use { it.write(body) }
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                val errorText = connection.errorStream
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { readLimited(it, MAX_ERROR_CHARS) }
                    .orEmpty()
                throw classifyHttpError(code, errorText)
            }
            val text = connection.inputStream
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { readLimited(it, MAX_RESPONSE_CHARS) }
            if (text == null) {
                throw OverpassException("Réponse Overpass trop volumineuse.", splittable = true)
            }
            if (!text.trimStart().startsWith("{")) throw classifyHtmlResponse(text)
            return text
        } catch (error: OverpassException) {
            throw error
        } catch (_: SocketTimeoutException) {
            throw OverpassException("Serveur Overpass trop lent (délai dépassé).")
        } catch (_: IOException) {
            throw OverpassException("Serveur Overpass injoignable.")
        } finally {
            connection.disconnect()
        }
    }

    private fun classifyHttpError(code: Int, body: String): OverpassException {
        val lowered = body.lowercase()
        val splittable = lowered.contains("timed out") || lowered.contains("out of memory")
        return when {
            splittable -> OverpassException("Serveur Overpass saturé (délai dépassé).", splittable = true)
            code == 429 -> OverpassException("Serveur Overpass saturé (réessayez plus tard).")
            code == 502 || code == 503 || code == 504 ->
                OverpassException("Serveur Overpass momentanément indisponible (HTTP $code).")
            else -> OverpassException("Serveur Overpass en erreur (HTTP $code).")
        }
    }

    /** Page d erreur OSM3S ou portail renvoyee a la place du JSON. */
    private fun classifyHtmlResponse(body: String): OverpassException {
        val lowered = body.lowercase()
        if (lowered.contains("timed out") || lowered.contains("out of memory")) {
            return OverpassException("Serveur Overpass saturé (délai dépassé).", splittable = true)
        }
        return OverpassException("Serveur Overpass momentanément indisponible.")
    }

    /** Budget de requetes pour eviter une recursion incontrolable en cas de serveurs en panne. */
    private class RequestBudget(private var remaining: Int) {
        fun tryUse(): Boolean {
            if (remaining <= 0) return false
            remaining--
            return true
        }
    }

    /** Lit au plus [limit] caracteres ; retourne null si la reponse depasse la limite. */
    private fun readLimited(reader: java.io.Reader, limit: Int): String? {
        val builder = StringBuilder(8192)
        val buffer = CharArray(8192)
        var total = 0
        while (true) {
            val read = reader.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) return null
            builder.append(buffer, 0, read)
        }
        return builder.toString()
    }

    /** Analyse une reponse Overpass (out geom) en routes de tuiles. */
    fun parseRoads(json: String): List<TileRoad> {
        val root = try {
            JSONObject(json)
        } catch (_: Exception) {
            throw OverpassException("Réponse Overpass illisible.")
        }
        val remark = root.optString("remark")
        if (remark.isNotBlank()) {
            val lowered = remark.lowercase()
            if (lowered.contains("timed out") || lowered.contains("out of memory")) {
                throw OverpassException("Serveur Overpass saturé (délai dépassé).", splittable = true)
            }
            if (lowered.contains("error")) {
                throw OverpassException("Serveur Overpass en erreur.")
            }
        }
        val elements = root.optJSONArray("elements") ?: return emptyList()
        val roads = ArrayList<TileRoad>()
        for (index in 0 until elements.length()) {
            val element = elements.optJSONObject(index) ?: continue
            if (element.optString("type") != "way") continue
            val geometry = element.optJSONArray("geometry") ?: continue
            val points = ArrayList<GeoPoint>(geometry.length())
            for (pointIndex in 0 until geometry.length()) {
                val point = geometry.optJSONObject(pointIndex) ?: continue
                if (point.has("lat") && point.has("lon")) {
                    points.add(GeoPoint(point.getDouble("lat"), point.getDouble("lon")))
                }
            }
            val tags = HashMap<String, String>()
            element.optJSONObject("tags")?.let { tagsObject ->
                for (key in tagsObject.keys()) tags[key] = tagsObject.optString(key)
            }
            TileRules.roadFromTags(tags, points)?.let { roads.add(it) }
        }
        return roads
    }
}