package fr.speedlimitwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverpassClientTest {

    @Test
    fun requeteContientEmpriseEtFiltres() {
        val query = OverpassClient.buildQuery(BBox(2.2, 48.8, 2.4, 48.9))
        assertTrue(query.contains("way[" + "\"" + "highway" + "\"" + "][" + "\"" + "maxspeed" + "\"" + "](48.8,2.2,48.9,2.4)"))
        assertTrue(query.contains("(48.8,2.2,48.9,2.4)"))
        assertTrue(query.contains("maxspeed:forward"))
        assertTrue(query.contains("maxspeed:backward"))
        assertTrue(query.contains("maxspeed:type"))
        assertTrue(query.contains("source:maxspeed"))
        assertTrue(query.contains("zone:maxspeed"))
        assertTrue(query.contains("zone:traffic"))
        assertTrue(query.contains("living_street"))
        assertTrue(query.contains("way[\"highway\"=\"residential\"]"))
        assertTrue(query.contains("way[\"highway\"=\"unclassified\"]"))
        assertTrue(query.contains("way[\"highway\"=\"motorway\"]"))
        assertTrue(query.contains("out geom"))
    }

    @Test
    fun pointsDePassageParDefautEtSurcharge() {
        assertEquals(OverpassClient.DEFAULT_ENDPOINTS, OverpassClient.endpoints(null))
        assertEquals(OverpassClient.DEFAULT_ENDPOINTS, OverpassClient.endpoints("  "))
        assertEquals(listOf("http://10.0.2.2:8080/api"), OverpassClient.endpoints("http://10.0.2.2:8080/api"))
        assertEquals(listOf("http://a", "http://b"), OverpassClient.endpoints("http://a, http://b"))
    }

    @Test
    fun analyseUneReponseOverpass() {
        val json = """
            {"version":0.6,"elements":[
              {"type":"way","id":1,"geometry":[{"lat":48.8566,"lon":2.3522},{"lat":48.8566,"lon":2.3532}],"tags":{"highway":"primary","maxspeed":"70"}},
              {"type":"way","id":2,"geometry":[{"lat":48.857,"lon":2.354},{"lat":48.857,"lon":2.355}],"tags":{"highway":"residential"}},
              {"type":"way","id":3,"geometry":[{"lat":48.858,"lon":2.356},{"lat":48.858,"lon":2.357}],"tags":{"highway":"living_street"}},
              {"type":"node","id":4,"lat":48.8566,"lon":2.3522}
            ]}
        """.trimIndent()
        val roads = OverpassClient.parseRoads(json)
        assertEquals(3, roads.size)
        assertEquals(listOf(20, 70, 80), roads.map { it.limit }.sorted())
        val primary = roads.first { it.limit == 70 }
        assertEquals(2, primary.pts.size)
        assertFalse(primary.oneway)
        assertFalse(primary.inferred)
        val inferred = roads.first { it.limit == 80 }
        assertTrue(inferred.inferred)
    }

    @Test(expected = OverpassClient.OverpassException::class)
    fun reponseIllisibleLeveUneException() {
        OverpassClient.parseRoads("<html>erreur</html>")
    }

    @Test(expected = OverpassClient.OverpassException::class)
    fun remarqueOverpassEnErreurLeveUneException() {
        OverpassClient.parseRoads("{\"version\":0.6,\"elements\":[],\"remark\":\"runtime error: Query timed out\"}")
    }
}