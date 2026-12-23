package com.pczumbel.navigator.data

import com.pczumbel.navigator.Strings
import java.text.Normalizer
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Normalises a name for searching: strips accents, case, and all punctuation/whitespace.
 *
 * Both halves matter for Hungarian cave names. Accents, because nobody types á/ö/ő into a
 * search box with cold hands — NFD decomposition splits those into combining marks that the
 * first regex drops. And punctuation, because the names are relentlessly hyphenated:
 * "Pál-völgyi-barlang" folds to "palvolgyibarlang", so typing "palvolgy" finds it. Without
 * that the hyphen defeats the substring match and the search looks broken.
 */
fun foldAccents(text: String): String {
    // One pass and no regex: this runs on every name in the catalogue, some 12,000 strings.
    val plain = if (text.all { it.code < 128 }) text else Normalizer.normalize(text, Normalizer.Form.NFD)
    // Accents come out of NFD as separate combining marks, which are neither letter nor digit.
    return buildString(plain.length) { plain.forEach { if (it.isLetterOrDigit()) append(it.lowercaseChar()) } }
}

/**
 * [entrances] counts the same-named entrances this row stands for. [partOf] is the cave's name in
 * the register where the entrance goes by another one.
 */
data class CaveHit(val cave: Cave, val distanceMetres: Double, val entrances: Int = 1, val partOf: String? = null)

/**
 * The entrances with their names already folded, which is nearly all the work of a search.
 * [registerNames] is by entrance id: none of the Ariadne system's entrances is called Ariadne.
 */
class CaveSearchIndex(caves: List<Cave>, registerNames: Map<Long, String> = emptyMap()) {

    private class Entry(val cave: Cave, val name: String, val ref: String?, val partOf: String?) {
        val foldedPartOf = partOf?.let(::foldAccents)
    }

    private val entries = caves.map { cave ->
        val name = foldAccents(cave.displayName)
        val partOf = registerNames[cave.id]?.takeIf { foldAccents(it) != name }
        Entry(cave, name, cave.registerRef?.let(::foldAccents), partOf)
    }

    val size: Int get() = entries.size

    /**
     * Ranks by match quality first, then distance: an exact prefix match for what you typed is
     * almost always what you meant, even if a substring match happens to be nearer.
     */
    fun search(query: String, fromLat: Double, fromLon: Double, limit: Int = 60): List<CaveHit> {
        val needle = foldAccents(query)
        if (needle.isEmpty()) return emptyList()

        class Match(val rank: Int, val distance: Double, val entry: Entry)
        val matches = entries.mapNotNull { e ->
            val rank = when {
                e.name.startsWith(needle) -> 0
                e.ref != null && e.ref.startsWith(needle) -> 1
                e.foldedPartOf != null && e.foldedPartOf.startsWith(needle) -> 2
                needle in e.name -> 3
                e.foldedPartOf != null && needle in e.foldedPartOf -> 4
                e.ref != null && needle in e.ref -> 5
                else -> return@mapNotNull null
            }
            Match(rank, haversineMetres(fromLat, fromLon, e.cave.lat, e.cave.lon), e)
        }.sortedWith(compareBy({ it.rank }, { it.distance }))

        // Big caves have a dozen entrances under one name, rows nobody can tell apart. Distinctly
        // named entrances keep their own row, and so do namesakes elsewhere or with another number.
        class Group(var best: Match, var count: Int = 1)
        val groups = LinkedHashMap<String, MutableList<Group>>()
        val rows = ArrayList<Group>()
        for (m in matches) {
            val sameName = groups.getOrPut(m.entry.name) { ArrayList(1) }
            val group = sameName.firstOrNull { g ->
                val a = g.best.entry
                (a.ref == null || m.entry.ref == null || a.ref == m.entry.ref) &&
                    haversineMetres(a.cave.lat, a.cave.lon, m.entry.cave.lat, m.entry.cave.lon) < SAME_CAVE_M
            }
            if (group == null) {
                Group(m).also { sameName += it; rows += it }
            } else {
                group.count++
                // The nearest entrance, unless only a farther one is linked to the register.
                if (group.best.entry.ref == null && m.entry.ref != null) group.best = m
            }
        }
        return rows.take(limit).map { CaveHit(it.best.entry.cave, it.best.distance, it.count, it.best.entry.partOf) }
    }

    private companion object {
        const val SAME_CAVE_M = 2_000.0
    }
}

private const val EARTH_RADIUS_M = 6_371_000.0

fun haversineMetres(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    return 2 * EARTH_RADIUS_M * asin(sqrt(a).coerceAtMost(1.0))
}

fun formatDistance(metres: Double): String =
    if (metres >= 1000) "%.1f km".format(Strings.locale, metres / 1000) else "%.0f m".format(Strings.locale, metres)
