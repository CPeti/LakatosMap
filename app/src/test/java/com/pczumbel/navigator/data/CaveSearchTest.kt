package com.pczumbel.navigator.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaveSearchTest {

    private fun entrance(id: Long, name: String?, ref: String? = null, lat: Double = 47.5) = Cave(
        id = id, name = name, lat = lat, lon = 19.0, ref = null, elevationM = null, entranceType = null,
        length = null, depth = null, description = null, fetchedAtEpochMs = 0, caveRef = ref,
    )

    private fun search(query: String, vararg caves: Cave) = CaveSearchIndex(caves.toList()).search(query, 47.5, 19.0)

    @Test fun ignoresAccentsAndPunctuation() {
        assertEquals(1, search("palvolgy", entrance(1, "Pál-völgyi-barlang")).size)
        assertTrue(search(" - ", entrance(1, "Pál-völgyi-barlang")).isEmpty())
    }

    @Test fun prefixBeatsNearerMention() {
        val hits = search("bar", entrance(1, "Kis-barlang"), entrance(2, "Baradla", lat = 48.5))
        assertEquals(listOf(2L, 1L), hits.map { it.cave.id })
    }

    @Test fun findsByNumber() {
        assertEquals(7L, search("4840-1", entrance(7, "Ariadne", "4840-1")).single().cave.id)
    }

    @Test fun findsEntrancesByTheirCavesRegisterName() {
        val index = CaveSearchIndex(listOf(entrance(1, "Indikációs-barlang", "4840-1")), mapOf(1L to "Ariadne-barlangrendszer"))
        assertEquals("Ariadne-barlangrendszer", index.search("ariadne", 47.5, 19.0).single().partOf)
    }

    @Test fun mergesSameNamedEntrancesOfOneCave() {
        val hit = search(
            "var", entrance(1, "Vár-barlang"), entrance(2, "Vár-barlang", "4762-1", 47.501), entrance(3, "Vár-barlang", lat = 47.502),
        ).single()
        assertEquals(3, hit.entrances)
        assertEquals("the one linked to the register", 2L, hit.cave.id)
    }

    @Test fun keepsDifferentCavesApart() {
        val hits = search(
            "var", entrance(1, "Vár-barlang", "1000-1"), entrance(2, "Vár-barlang", "1000-2"),
            entrance(3, "Vár-barlang", lat = 48.0), entrance(4, "Vár-barlang felső bejárat", "1000-1"),
        )
        assertEquals(setOf(1L, 2L, 3L, 4L), hits.map { it.cave.id }.toSet())
    }
}
