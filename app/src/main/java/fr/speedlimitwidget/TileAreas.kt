package fr.speedlimitwidget

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Emprise rectangulaire en degres. */
internal data class BBox(
    val minLon: Double,
    val minLat: Double,
    val maxLon: Double,
    val maxLat: Double
) {
    val width: Double get() = maxLon - minLon
    val height: Double get() = maxLat - minLat
}

/** Zone geographique deja telechargee (emprise interrogee et date de recuperation). */
internal data class TileArea(val bbox: BBox, val fetchedAtMs: Long) {
    fun contains(lat: Double, lon: Double): Boolean =
        lon >= bbox.minLon && lon <= bbox.maxLon && lat >= bbox.minLat && lat <= bbox.maxLat
}

/**
 * Logique des zones de tuiles telechargees : emprise d un disque, couverture du disque
 * de declenchement, peremption et stockage dans un fichier JSON.
 */
internal object TileAreas {

    const val DEFAULT_RADIUS_KM = 10.0
    const val TRIGGER_MARGIN_KM = 2.0
    const val STALE_AFTER_MS = 30L * 24 * 60 * 60 * 1000

    private const val FILE_NAME = "tile_areas.json"
    private const val MAX_AREAS = 200
    private const val COVERAGE_SAMPLES = 24
    private const val EARTH_KM_PER_DEG_LAT = 111.32

    fun file(filesDir: File): File = File(filesDir, FILE_NAME)

    /** Emprise rectangulaire englobant un disque de rayon donne autour du point. */
    fun bboxForDisk(lat: Double, lon: Double, radiusKm: Double): BBox {
        val dLat = radiusKm / EARTH_KM_PER_DEG_LAT
        val dLon = radiusKm / (EARTH_KM_PER_DEG_LAT * max(0.1, cos(lat * PI / 180.0)))
        return BBox(lon - dLon, lat - dLat, lon + dLon, lat + dLat)
    }

    fun isPointCovered(areas: List<TileArea>, lat: Double, lon: Double): Boolean =
        areas.any { it.contains(lat, lon) }

    /** Vrai si le disque de rayon donne autour du point est entierement couvert par les zones. */
    fun isDiskCovered(areas: List<TileArea>, lat: Double, lon: Double, radiusKm: Double): Boolean {
        if (areas.isEmpty()) return false
        if (!isPointCovered(areas, lat, lon)) return false
        val dLat = radiusKm / EARTH_KM_PER_DEG_LAT
        val dLon = radiusKm / (EARTH_KM_PER_DEG_LAT * max(0.1, cos(lat * PI / 180.0)))
        for (index in 0 until COVERAGE_SAMPLES) {
            val angle = 2.0 * PI * index / COVERAGE_SAMPLES
            val sampleLat = lat + dLat * sin(angle)
            val sampleLon = lon + dLon * cos(angle)
            if (!isPointCovered(areas, sampleLat, sampleLon)) return false
        }
        return true
    }

    /** Date de la recuperation la plus recente couvrant le point, ou 0 si aucune zone. */
    fun lastFetchAt(areas: List<TileArea>, lat: Double, lon: Double): Long =
        areas.filter { it.contains(lat, lon) }.maxOfOrNull { it.fetchedAtMs } ?: 0L

    /** Vrai si aucune zone ne couvre le point ou si la plus recente est perimee. */
    fun isStaleAt(areas: List<TileArea>, lat: Double, lon: Double, nowMs: Long): Boolean {
        val last = lastFetchAt(areas, lat, lon)
        return last == 0L || nowMs - last > STALE_AFTER_MS
    }

    /** Ajoute une zone en retirant celles qu elle englobe entierement, et borne la liste. */
    fun addArea(areas: List<TileArea>, area: TileArea): List<TileArea> {
        val kept = areas.filterNot { existing -> containsArea(area.bbox, existing.bbox) }
        val updated = (kept + area).sortedBy { it.fetchedAtMs }
        return if (updated.size > MAX_AREAS) updated.takeLast(MAX_AREAS) else updated
    }

    private fun containsArea(outer: BBox, inner: BBox): Boolean =
        outer.minLon <= inner.minLon && inner.maxLon <= outer.maxLon &&
            outer.minLat <= inner.minLat && inner.maxLat <= outer.maxLat

    fun load(file: File): List<TileArea> {
        if (!file.isFile) return emptyList()
        return try {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val array = root.optJSONArray("areas") ?: return emptyList()
            val areas = ArrayList<TileArea>(array.length())
            for (index in 0 until array.length()) {
                val obj = array.optJSONObject(index) ?: continue
                val bbox = obj.optJSONArray("bbox") ?: continue
                if (bbox.length() < 4) continue
                areas.add(
                    TileArea(
                        BBox(bbox.getDouble(0), bbox.getDouble(1), bbox.getDouble(2), bbox.getDouble(3)),
                        obj.optLong("fetchedAtMs", 0L)
                    )
                )
            }
            areas
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(file: File, areas: List<TileArea>) {
        val root = JSONObject()
        root.put("v", 1)
        val array = JSONArray()
        for (area in areas) {
            val obj = JSONObject()
            obj.put(
                "bbox",
                JSONArray().put(area.bbox.minLon).put(area.bbox.minLat).put(area.bbox.maxLon).put(area.bbox.maxLat)
            )
            obj.put("fetchedAtMs", area.fetchedAtMs)
            array.put(obj)
        }
        root.put("areas", array)
        val temp = File(file.parentFile, "${file.name}.tmp")
        try {
            file.parentFile?.mkdirs()
            temp.writeText(root.toString(), Charsets.UTF_8)
            if (file.exists()) file.delete()
            if (!temp.renameTo(file)) {
                temp.copyTo(file, overwrite = true)
                temp.delete()
            }
        } catch (_: Exception) {
            temp.delete()
        }
    }
}