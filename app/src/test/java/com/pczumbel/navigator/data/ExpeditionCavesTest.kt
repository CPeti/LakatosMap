package com.pczumbel.navigator.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpeditionCavesTest {

    private fun feature(cave: Int, entrance: Int, name: String, entranceName: String, code: String, primary: Boolean, more: String = "") =
        """{"type": "Feature", "id": $cave, "geometry": {"type": "Point", "coordinates": [18.84, 42.41]},
            "properties": {"id": $cave, "name": "$name", "cave_code": "$code", "entrance_id": $entrance,
            "entrance_name": "$entranceName", "is_primary": $primary, "depth": null, "elevation": 1208 $more}}""".replace("\n", " ")

    private val map = "<script>\n const cavesData = {\"type\": \"FeatureCollection\", \"features\": [" + listOf(
        feature(7, 71, "Nagy-rendszer", "2. bej\\u00e1rat", "L-8", false),
        feature(7, 70, "Nagy-rendszer", "F\\u0151bej\\u00e1rat", "L-8", true, """, "length": 5390.0, "attributes": [{"name": "T\u00f3", "color": "#fff"}]"""),
        feature(9, 90, "Kis-barlang", "Bej\\u00e1rat", "", true),
        """{"type": "Feature", "id": 5, "geometry": null, "properties": {"id": 5, "name": "x", "entrance_id": 1}}""",
    ).joinToString(", ") + "]};\n if (cavesData) {}\n</script>"

    private val caves = ExpeditionCaves.asCaves(ExpeditionCaves.parseMap(map), 0)

    @Test fun entrancesOfOneCaveShareItsKeyAndTheMainOneHasItsName() {
        assertEquals(listOf("Nagy-rendszer", "Nagy-rendszer – 2. bejárat", "Kis-barlang"), caves.map { it.name })
        assertEquals(listOf("hse:7", "hse:7", "hse:9"), caves.map { it.key })
        assertEquals(3, caves.map { it.id }.distinct().size)
    }

    @Test fun expeditionCodesAreNotCadastralNumbers() {
        val c = caves.first()
        assertEquals("L-8", c.number)
        assertNull(c.registerRef)
        assertEquals("hse:7", c.pageRef)
        assertNull(caves.last().number)
    }

    @Test fun idsStayApartFromOtherKindsOfCave() {
        val c = caves.first()
        assertTrue(c.isExpedition && !c.isCustomPosition && !c.isEventLocation)
        val custom = c.copy(id = Cave.customPositionId("9999-9999999"))
        assertTrue(custom.isCustomPosition && !custom.isExpedition && !custom.isEventLocation)
        val point = c.copy(id = -5)
        assertTrue(point.isEventLocation && !point.isExpedition && !point.isCustomPosition)
        assertFalse(c.copy(id = 5).run { isExpedition || isCustomPosition || isEventLocation })
    }

    @Test fun catalogueShowsOneCavePerExpeditionCave() {
        val list = buildCatalogue(emptyList(), caves, emptyList())
        val big = list.single { it.key == "hse:7" }
        assertEquals(2, list.size)
        assertEquals(5390.0, big.lengthM!!, 0.0)
        assertEquals("L-8", big.ref)
        assertEquals("hse:7", big.pageRef)
        assertEquals("Nagy-rendszer", big.mainEntrance?.name)
        assertEquals(listOf("Nagy-rendszer"), CaveSearchIndex(caves).search("l-8", 42.4, 18.8, 1).map { it.cave.name })
    }

    @Test fun aChangedMapPageFailsInsteadOfGivingNothing() {
        listOf("<html></html>", "const cavesData = {\"features\": []};\n", "const cavesData = {\"features\": [{\"prop\n").forEach {
            assertTrue(it, runCatching { ExpeditionCaves.parseMap(it) }.isFailure)
        }
    }

    @Test fun page() {
        val html = """<main><h3><i class="fas fa-camera"></i> Fotók</h3>
            <img src="https://x.org/caves/maps/1/plan.JPG"><img src="https://x.org/caves/maps/1/plan.svg">
            <img src="https://x.org/caves/photos/1/a.jpg"><img src="https://x.org/caves/photos/1/a.jpg">
            <!-- Leírás --><div><h3><i class="fas fa-info"></i> Leírás</h3><div class="card"><p><p>Egy <b>nagy</b> akna.</p><p>Mély &amp; szűk.</p></p></div></div>
            <h5>Alapadatok</h5><dl><dt class="c">Típus:</dt><dd class="d"></dd><dt>Felfedezés éve:</dt> <dd> 1916 </dd></dl></main>"""
        val e = ExpeditionCaves.parsePage(html, "hse:7", 0)!!
        assertEquals(listOf(CadastreField("Leírás", "Egy nagy akna.\n\nMély & szűk.")), e.sections)
        assertEquals(listOf(CadastreField("Felfedezés éve", "1916")), e.fields)
        assertEquals(listOf("https://x.org/caves/photos/1/a.jpg", "https://x.org/caves/maps/1/plan.JPG"), e.images)
        assertEquals("https://www.hse-montenegro.org/caves/7/", e.url)
        assertNull(ExpeditionCaves.parsePage("<html>Not Found</html>", "hse:7", 0))
    }
}
