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
        assertNull(TileRules.roadFromTags(mapOf("highway" to "residential"), points))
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
        assertEquals(1, root.getInt("v"))
        val roads = root.getJSONArray("roads")
        assertEquals(1, roads.length())
        val first = roads.getJSONObject(0)
        assertEquals(50, first.getInt("limit"))
        assertFalse(first.getBoolean("oneway"))
        val pts = first.getJSONArray("pts")
        assertEquals(2, pts.length())
        assertEquals(48.85, pts.getJSONArray(0).getDouble(0), 1e-9)
        assertEquals(2.35, pts.getJSONArray(0).getDouble(1), 1e-9)
    }
}