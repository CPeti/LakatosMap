package com.pczumbel.navigator.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogueTest {

    private val page = javaClass.getResource("/register_list.html")!!.readText()

    private fun entrance(id: Long, name: String?, caveRef: String? = null, lat: Double = 47.5, lon: Double = 19.0) = Cave(
        id = id, name = name, lat = lat, lon = lon, ref = null, elevationM = null, entranceType = null,
        length = null, depth = null, description = null, fetchedAtEpochMs = 0, caveRef = caveRef,
    )

    private val caves = buildCatalogue(
        register = listOf(
            RegisterCave("4840-1", "Ariadne-barlangrendszer", 20301.0, 206.1, settlement = "Esztergom", access = listOf("lezárt")),
            RegisterCave("4762-1", "Pál-völgyi-barlang", 31000.0, 123.0, settlement = "Budapest"),
            RegisterCave("4120-9", "Zsebkendő-barlang", 4.0),
        ),
        entrances = listOf(
            entrance(1, "Déli bejárat", "4762-1"),
            entrance(2, "Pál-völgyi-barlang", "Kataszteri szám: 4762-1", lat = 47.6),
            entrance(3, null),
        ),
        positions = listOf(CavePosition("4120-9", "Zsebkendő-barlang", 46.1, 18.2)),
    )

    private fun names(filter: CaveFilter, visited: Set<String> = emptySet(), wished: Set<String> = emptySet()) =
        filterCaves(caves, filter, visited, wished, 47.5, 19.0).map { it.name }

    @Test fun parsesTheRegistersList() {
        val list = CaveRegister.parseList(page)
        assertEquals(11, list.size)
        val ariadne = list.first()
        assertEquals("4840-1", ariadne.ref)
        assertEquals("Ariadne-barlangrendszer", ariadne.name)
        assertEquals(20301.0, ariadne.lengthM!!, 0.0)
        assertEquals("Esztergom", ariadne.settlement)
        assertEquals("fokozottan védett", ariadne.protection)
        assertEquals(3, ariadne.access.size)
    }

    @Test fun refusesACutOffList() {
        val cut = page.substring(0, page.lastIndexOf("<tr class='item'>"))
        assertThrows(IllegalStateException::class.java) { CaveRegister.parseList(cut) }
        assertThrows(IllegalStateException::class.java) { CaveRegister.parseList("<html>maintenance</html>") }
    }

    @Test fun joinsEntrancesToTheirRegisterCave() {
        assertEquals(4, caves.size)
        val pal = caves.single { it.ref == "4762-1" }
        assertEquals(listOf(1L, 2L), pal.entrances.map { it.id })
        assertEquals(2L, pal.mainEntrance?.id)
        assertNull(caves.single { it.ref == "4840-1" }.mainEntrance)
        assertTrue(caves.single { it.ref == "4120-9" }.mainEntrance!!.isCustomPosition)
        assertFalse(caves.single { !it.inRegister }.named)
    }

    @Test fun searchFoldsAccentsAndCoversSettlementAndEntrances() {
        assertEquals(listOf("Pál-völgyi-barlang"), names(CaveFilter("palvolgy")))
        assertEquals(listOf("Ariadne-barlangrendszer"), names(CaveFilter("esztergom")))
        assertEquals(listOf("Pál-völgyi-barlang"), names(CaveFilter("deli bejarat")))
        assertEquals(listOf("Ariadne-barlangrendszer"), names(CaveFilter("4840-1")))
    }

    @Test fun exactNumberComesFirst() {
        val list = buildCatalogue(
            listOf(RegisterCave("4840-10", "Aaa"), RegisterCave("4840-1", "Zzz")), emptyList(), emptyList(),
        )
        assertEquals("Zzz", filterCaves(list, CaveFilter("4840-1"), emptySet(), emptySet(), 0.0, 0.0).first().name)
    }

    @Test fun filtersAndSorts() {
        assertEquals(listOf("Pál-völgyi-barlang", "Ariadne-barlangrendszer"), names(CaveFilter(minLengthM = 1000, sort = CaveSort.LENGTH)))
        assertEquals(listOf("Ariadne-barlangrendszer", "Pál-völgyi-barlang"), names(CaveFilter(minVerticalM = 100, sort = CaveSort.DEPTH)))
        assertEquals(listOf("Ariadne-barlangrendszer"), names(CaveFilter(access = "lezárt")))
        assertEquals(3, names(CaveFilter(onMap = true)).size)
        // No position sorts last by distance; unnamed sorts last by name.
        assertEquals("Ariadne-barlangrendszer", names(CaveFilter(sort = CaveSort.DISTANCE)).last())
        assertEquals(caves.single { !it.named }.name, names(CaveFilter()).last())
    }

    @Test fun visitLoggedFromOneEntranceCountsForTheWholeCave() {
        val visit = Visit(caveKey = "osm:1", osmId = 1, caveName = "x", epochDay = 0)
        assertEquals(listOf("Pál-völgyi-barlang"), names(CaveFilter(visited = true), visited = visit.caveKeys.toSet()))
        assertEquals(3, names(CaveFilter(visited = false), visited = visit.caveKeys.toSet()).size)
    }

    @Test fun customPositionIdsAreDistinctFromEverythingElse() {
        val ids = listOf("4120-9", "4120-10", "4121-9").map(Cave::customPositionId)
        assertEquals(3, ids.toSet().size)
        assertTrue(entrance(ids[0], "x").isCustomPosition)
        assertTrue(entrance(-5, "x").isEventLocation)
        assertFalse(entrance(5, "x").isEventLocation)
    }
}
