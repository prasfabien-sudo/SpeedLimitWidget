package fr.speedlimitwidget

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TileRulesTest {

    @Test
    fun parseMaxspeedLitLesValeursUsuelles() {
        assertEquals(50, TileRules.parseMaxspeed("50"))
        assertEquals(30, TileRules.parseMaxspeed(" 30 "))
        assertEquals(70, TileRules.parseMaxspeed("70 km/h"))
        assertEquals(90, TileRules.parseMaxspeed("90 kmh"))
        assertEquals(48, TileRules.parseMaxspeed("30 mph"))
        assertEquals(50, TileRules.parseMaxspeed("FR:urban"))
        assertEquals(80, TileRules.parseMaxspeed("FR:rural"))
        assertEquals(130, TileRules.parseMaxspeed("FR:motorway"))
        assertEquals(30, TileRules.parseMaxspeed("FR:zone30"))
        assertEquals(20, TileRules.parseMaxspeed("FR:zone20"))
        assertEquals(30, TileRules.parseMaxspeed("zone30"))
        assertEquals(30, TileRules.parseMaxspeed("FR:30"))
        assertEquals(20, TileRules.parseMaxspeed("walk"))
    }

    @Test
    fun parseMaxspeedIgnoreLesValeursInexploitables() {
        assertNull(TileRules.parseMaxspeed(null))
        assertNull(TileRules.parseMaxspeed(""))
        assertNull(TileRules.parseMaxspeed("none"))
        assertNull(TileRules.parseMaxspeed("signals"))
        assertNull(TileRules.parseMaxspeed("variable"))
        assertNull(TileRules.parseMaxspeed("50; 30"))
        assertNull(TileRules.parseMaxspeed("30 mph @ (22:00-06:00)"))
        assertNull(TileRules.parseMaxspeed("0"))
    }

    @Test
    fun parseOnewayReconnaitLeSensInverse() {
        assertEquals(Pair(true, false), TileRules.parseOneway("yes"))
        assertEquals(Pair(true, false), TileRules.parseOneway("1"))
        assertEquals(Pair(true, true), TileRules.parseOneway("-1"))
        assertEquals(Pair(false, false), TileRules.parseOneway("no"))
        assertEquals(Pair(false, false), TileRules.parseOneway(null))
    }

    @Test
    fun roadFromTagsAppliqueLesReglesDeSelection() {
        val points = listOf(GeoPoint(48.8566, 2.3522), GeoPoint(48.8566, 2.3532))
        assertNull(TileRules.roadFromTags(mapOf("highway" to "footway", "maxspeed" to "20"), points))
        assertNull(TileRules.roadFromTags(mapOf("highway" to "service", "lit" to "yes"), points))
        assertNull(
            TileRules.roadFromTags(
                mapOf("highway" to "residential", "maxspeed" to "50", "area" to "yes"),
                points
            )
        )
        assertNull(TileRules.roadFromTags(mapOf("highway" to "residential", "maxspeed" to "50"), listOf(points[0])))

        val living = TileRules.roadFromTags(mapOf("highway" to "living_street"), points)!!
        assertEquals(20, living.limit)
        assertFalse(living.oneway)
        assertFalse(living.inferred)

        val primary = TileRules.roadFromTags(
            mapOf("highway" to "primary", "maxspeed" to "90", "oneway" to "yes"),
            points
        )!!
        assertEquals(90, primary.limit)
        assertTrue(primary.oneway)
        assertEquals(points, primary.pts)

        val reversed = TileRules.roadFromTags(
            mapOf("highway" to "primary", "maxspeed" to "50", "oneway" to "-1"),
            points
        )!!
        assertTrue(reversed.oneway)
        assertEquals(points.reversed(), reversed.pts)

        val roundabout = TileRules.roadFromTags(
            mapOf("highway" to "primary", "maxspeed" to "50", "junction" to "roundabout"),
            points
        )!!
        assertTrue(roundabout.oneway)
    }

    @Test
    fun limiteExpliciteLitLesTagsAlternatifsDansLOrdre() {
        assertEquals(70, TileRules.explicitLimit(mapOf("maxspeed" to "70", "maxspeed:type" to "FR:urban")))
        assertEquals(50, TileRules.explicitLimit(mapOf("maxspeed:type" to "FR:urban")))
        assertEquals(80, TileRules.explicitLimit(mapOf("source:maxspeed" to "FR:rural")))
        assertEquals(30, TileRules.explicitLimit(mapOf("zone:maxspeed" to "FR:30")))
        assertEquals(50, TileRules.explicitLimit(mapOf("zone:traffic" to "FR:urban")))
        assertNull(TileRules.explicitLimit(mapOf("maxspeed:type" to "sign")))
        assertNull(TileRules.explicitLimit(emptyMap()))
    }

    @Test
    fun defautsFrancaisDeduits() {
        val points = listOf(GeoPoint(48.8566, 2.3522), GeoPoint(48.8566, 2.3532))
        assertTrue(TileRules.looksUrban(mapOf("lit" to "yes")))
        assertTrue(TileRules.looksUrban(mapOf("sidewalk" to "both")))
        assertTrue(TileRules.looksUrban(mapOf("abutters" to "residential")))
        assertTrue(TileRules.looksUrban(mapOf("source:maxspeed" to "FR:urban")))
        assertFalse(TileRules.looksUrban(mapOf("source:maxspeed" to "FR:rural")))
        assertFalse(TileRules.looksUrban(mapOf("lit" to "no")))
        assertFalse(TileRules.looksUrban(emptyMap()))

        assertEquals(130, TileRules.inferLimit("motorway", emptyMap()))
        assertEquals(50, TileRules.inferLimit("residential", mapOf("lit" to "yes")))
        assertEquals(80, TileRules.inferLimit("residential", emptyMap()))
        assertEquals(50, TileRules.inferLimit("unclassified", mapOf("sidewalk" to "yes")))
        assertEquals(80, TileRules.inferLimit("unclassified", emptyMap()))
        assertNull(TileRules.inferLimit("primary", emptyMap()))
        assertNull(TileRules.inferLimit("service", mapOf("lit" to "yes")))
        assertNull(TileRules.inferLimit("motorway_link", emptyMap()))

        val urban = TileRules.roadFromTags(mapOf("highway" to "residential", "lit" to "yes"), points)!!
        assertEquals(50, urban.limit)
        assertTrue(urban.inferred)

        val rural = TileRules.roadFromTags(mapOf("highway" to "residential"), points)!!
        assertEquals(80, rural.limit)
        assertTrue(rural.inferred)

        val motorway = TileRules.roadFromTags(mapOf("highway" to "motorway"), points)!!
        assertEquals(130, motorway.limit)
        assertTrue(motorway.inferred)
    }

    @Test
    fun limitesParSensEtInversion() {
        val points = listOf(GeoPoint(48.8566, 2.3522), GeoPoint(48.8566, 2.3532))
        val directional = TileRules.roadFromTags(
            mapOf("highway" to "primary", "maxspeed:forward" to "30", "maxspeed:backward" to "50"),
            points
        )!!
        assertEquals(30, directional.limit)
        assertEquals(30, directional.forwardLimit)
        assertEquals(50, directional.backwardLimit)
        assertFalse(directional.inferred)

        val reversed = TileRules.roadFromTags(
            mapOf("highway" to "primary", "maxspeed:forward" to "30", "maxspeed:backward" to "50", "oneway" to "-1"),
            points
        )!!
        assertEquals(50, reversed.forwardLimit)
        assertEquals(30, reversed.backwardLimit)
        assertEquals(points.reversed(), reversed.pts)
    }

    @Test
    fun grilleDeTuilesIdentiqueAuPipeline() {
        assertEquals("47_977", TileRules.tileKeyFor(48.8566, 2.3522))
        assertEquals("0_0", TileRules.tileKeyFor(0.0, 0.0))
        assertEquals("-24_-24", TileRules.tileKeyFor(-1.2, -1.2))
        val tiles = TileRules.tilesForRoad(listOf(GeoPoint(48.8499, 2.3499), GeoPoint(48.8501, 2.3501)))
        assertTrue(tiles.contains("46_976"))
        assertTrue(tiles.contains("47_977"))
    }

    @Test
    fun buildTileJsonProduitLeFormatAttendu() {
        val road = TileRoad(50, false, listOf(GeoPoint(48.85, 2.35), GeoPoint(48.86, 2.35)))
        val root = JSONObject(TileRules.buildTileJson(listOf(road)))
        assertEquals(2, root.getInt("v"))
        val roads = root.getJSONArray("roads")
        assertEquals(1, roads.length())
        val first = roads.getJSONObject(0)
        assertEquals(50, first.getInt("limit"))
        assertFalse(first.getBoolean("oneway"))
        assertFalse(first.has("fwd"))
        assertFalse(first.has("bwd"))
        assertFalse(first.has("inferred"))
        val pts = first.getJSONArray("pts")
        assertEquals(2, pts.length())
        assertEquals(48.85, pts.getJSONArray(0).getDouble(0), 1e-9)
        assertEquals(2.35, pts.getJSONArray(0).getDouble(1), 1e-9)

        val directional = TileRoad(30, true, road.pts, forwardLimit = 30, backwardLimit = 50, inferred = true)
        val directionalJson = JSONObject(TileRules.buildTileJson(listOf(directional))).getJSONArray("roads").getJSONObject(0)
        assertEquals(30, directionalJson.getInt("fwd"))
        assertEquals(50, directionalJson.getInt("bwd"))
        assertTrue(directionalJson.getBoolean("inferred"))
    }
}