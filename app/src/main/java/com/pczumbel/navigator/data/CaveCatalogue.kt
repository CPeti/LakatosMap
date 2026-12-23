package com.pczumbel.navigator.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn

/**
 * A cave as the browser shows it: the register's facts joined with the entrances known on the
 * map. Either half can be missing — most register caves have no published position, and some OSM
 * entrances have no register number.
 */
data class CatalogueCave(
    val key: String,
    val ref: String?,
    val name: String,
    val named: Boolean,
    val lengthM: Double?,
    val verticalM: Double?,
    val settlement: String?,
    val protection: String?,
    val access: List<String>,
    val inRegister: Boolean,
    val entrances: List<Cave>,
) {
    /** Every key a visit or wish for this cave may have been stored under. */
    val keys: List<String> = (listOf(key) + entrances.flatMap { it.keys }).distinct()

    val searchText: List<String> = (
        listOfNotNull(name, ref, settlement) +
            entrances.flatMap { listOfNotNull(it.name, it.tags["alt_name"], it.tags["official_name"]) }
        ).map(::foldAccents).filter { it.isNotEmpty() }.distinct()

    val sortName: String = foldAccents(name)

    /** The entrance to show first: the one carrying the cave's own name, if any. */
    val mainEntrance: Cave? = entrances.firstOrNull { it.name != null && foldAccents(it.name) == sortName }
        ?: entrances.firstOrNull()

    fun distanceFrom(lat: Double, lon: Double): Double? =
        entrances.minOfOrNull { haversineMetres(lat, lon, it.lat, it.lon) }
}

fun buildCatalogue(
    register: List<RegisterCave>,
    entrances: List<Cave>,
    positions: List<CavePosition>,
): List<CatalogueCave> {
    val byKey = (entrances + positions.map { it.asCave() }).groupBy { it.key }
    val registered = register.map { r ->
        CatalogueCave(
            key = r.ref,
            ref = r.ref,
            name = r.name,
            named = true,
            lengthM = r.lengthM,
            verticalM = r.verticalM,
            settlement = r.settlement,
            protection = r.protection,
            access = r.access,
            inRegister = true,
            entrances = byKey[r.ref].orEmpty(),
        )
    }
    val known = register.mapTo(HashSet()) { it.ref }
    val mapOnly = byKey.filterKeys { it !in known }.map { (key, group) ->
        val cave = group.firstOrNull { !it.name.isNullOrBlank() } ?: group.first()
        CatalogueCave(
            key = key,
            ref = cave.registerRef,
            name = cave.displayName,
            named = !cave.name.isNullOrBlank(),
            lengthM = cave.length?.toDoubleOrNull(),
            verticalM = cave.depth?.toDoubleOrNull(),
            settlement = null,
            protection = cave.tags["protection_title"],
            access = emptyList(),
            inRegister = false,
            entrances = group,
        )
    }
    return registered + mapOnly
}

/** The joined list, kept up to date as any of its three sources changes. */
class CaveCatalogue(register: CaveRegister, caves: CaveRepository, logbook: LogbookRepository, scope: CoroutineScope) {

    /** Null until first loaded. Built at launch, so the list is ready by the time it's opened. */
    val caves: StateFlow<List<CatalogueCave>?> =
        combine(register.list, caves.observeAll(), logbook.positions) { r, c, p -> buildCatalogue(r.caves, c, p) }
            .stateIn(scope, SharingStarted.Eagerly, null)

    suspend fun find(key: String): CatalogueCave? = caves.filterNotNull().first().firstOrNull { key in it.keys }
}

enum class CaveSort(val label: String) {
    NAME("Name"), LENGTH("Longest first"), DEPTH("Deepest first"), DISTANCE("Nearest first")
}

data class CaveFilter(
    val query: String = "",
    val minLengthM: Int? = null,
    val minVerticalM: Int? = null,
    val settlement: String? = null,
    val protection: String? = null,
    val access: String? = null,
    val onMap: Boolean = false,
    /** null = any, true = only visited, false = only not visited. */
    val visited: Boolean? = null,
    val wished: Boolean = false,
    val sort: CaveSort = CaveSort.NAME,
) {
    /** Everything but the search text and sort order. */
    val active: Boolean get() = copy(query = "", sort = CaveSort.NAME) != CaveFilter()
}

fun filterCaves(
    caves: List<CatalogueCave>,
    filter: CaveFilter,
    visitedKeys: Set<String>,
    wishedKeys: Set<String>,
    fromLat: Double,
    fromLon: Double,
): List<CatalogueCave> {
    val needle = foldAccents(filter.query)
    val matches = caves.filter { c ->
        (needle.isEmpty() || c.searchText.any { needle in it }) &&
            (filter.minLengthM == null || (c.lengthM ?: 0.0) >= filter.minLengthM) &&
            (filter.minVerticalM == null || (c.verticalM ?: 0.0) >= filter.minVerticalM) &&
            (filter.settlement == null || c.settlement == filter.settlement) &&
            (filter.protection == null || c.protection == filter.protection) &&
            (filter.access == null || filter.access in c.access) &&
            (!filter.onMap || c.entrances.isNotEmpty()) &&
            (filter.visited == null || c.keys.any { it in visitedKeys } == filter.visited) &&
            (!filter.wished || c.keys.any { it in wishedKeys })
    }
    // Unnamed entrances last: "Unnamed entrance (123…)" isn't something to browse by name.
    val byName = compareBy<CatalogueCave>({ !it.named }, { it.sortName })
    val order: Comparator<CatalogueCave> = when (filter.sort) {
        CaveSort.NAME ->
            // While searching: the cave with exactly that number, then names starting with the text,
            // then mere mentions.
            if (needle.isEmpty()) byName
            else compareBy<CatalogueCave>(
                { c -> c.ref == null || foldAccents(c.ref) != needle },
                { !it.sortName.startsWith(needle) },
            ).then(byName)
        CaveSort.LENGTH -> compareByDescending<CatalogueCave> { it.lengthM ?: 0.0 }.then(byName)
        CaveSort.DEPTH -> compareByDescending<CatalogueCave> { it.verticalM ?: 0.0 }.then(byName)
        CaveSort.DISTANCE -> {
            // Measured once per cave, not once per comparison.
            val distance = matches.associateWith { it.distanceFrom(fromLat, fromLon) ?: Double.MAX_VALUE }
            compareBy<CatalogueCave> { distance.getValue(it) }.then(byName)
        }
    }
    return matches.sortedWith(order)
}

/** The register's Hungarian wording in the app's language; unknown values pass through. */
fun protectionLabel(hu: String): String = when (hu) {
    "védett" -> "Protected"
    "megkülönböztetetten védett" -> "Specially protected"
    "fokozottan védett" -> "Strictly protected"
    else -> hu
}

fun accessLabel(hu: String): String = when {
    hu.startsWith("NPI hozzájárulásával") -> "National park permit needed"
    hu.startsWith("magánterületen") -> "On private land"
    hu == "lezárt" -> "Locked"
    hu.startsWith("fokozottan védett területen") -> "In strictly protected area"
    hu.startsWith("beomlott") -> "Collapsed, not visitable"
    else -> hu
}
