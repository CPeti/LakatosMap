package com.pczumbel.navigator.data

import androidx.annotation.StringRes
import com.pczumbel.navigator.R
import com.pczumbel.navigator.Strings
import com.pczumbel.navigator.str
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
    val isExpedition: Boolean get() = ExpeditionCaves.owns(key)

    /** What [Cadastre] finds the cave's page by. */
    val pageRef: String? get() = if (isExpedition) key else ref

    /** Every key a visit or wish for this cave may have been stored under. */
    val keys: List<String> = (listOf(key) + entrances.flatMap { it.keys }).distinct()

    val searchText: List<String> = (
        listOfNotNull(name, ref, settlement) +
            entrances.flatMap { listOfNotNull(it.name, it.tags["alt_name"], it.tags["official_name"]) }
        ).map(::foldAccents).filter { it.isNotEmpty() }.distinct()

    val sortName: String = foldAccents(name)
    val foldedRef: String? = ref?.let(::foldAccents)

    /** The entrance to show first: the one carrying the cave's own name, if any. */
    val mainEntrance: Cave? = entrances.firstOrNull { it.name != null && foldAccents(it.name) == sortName }
        ?: entrances.firstOrNull()

    fun distanceFrom(lat: Double, lon: Double): Double? =
        entrances.minOfOrNull { haversineMetres(lat, lon, it.lat, it.lon) }
}

// Unnamed entrances last: "Unnamed entrance (123…)" isn't something to browse by name.
private val BY_NAME = compareBy<CatalogueCave>({ !it.named }, { it.sortName })

/** Sorted by name, which [filterCaves] relies on. */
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
            ref = cave.number,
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
    return (registered + mapOnly).sortedWith(BY_NAME)
}

/** The joined list, kept up to date as any of its three sources changes. */
class CaveCatalogue(register: CaveRegister, caves: CaveRepository, logbook: LogbookRepository, scope: CoroutineScope) {

    /** Null until first loaded. Built at launch, so the list is ready by the time it's opened. */
    val caves: StateFlow<List<CatalogueCave>?> =
        // The language is in there because unnamed entrances are named by the app.
        combine(register.list, caves.observeAll(), logbook.positions, Strings.language) { r, c, p, _ ->
            buildCatalogue(r.caves, c, p)
        }
            .stateIn(scope, SharingStarted.Eagerly, null)

    suspend fun find(key: String): CatalogueCave? = caves.filterNotNull().first().firstOrNull { key in it.keys }
}

enum class CaveSort(@StringRes private val labelRes: Int) {
    NAME(R.string.name), LENGTH(R.string.sort_length), DEPTH(R.string.sort_depth), DISTANCE(R.string.sort_distance);

    val label: String get() = str(labelRes)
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

/** [caves] must be in name order, as [buildCatalogue] returns them: the sorts here are stable and keep it. */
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
    return when (filter.sort) {
        CaveSort.NAME ->
            // While searching: the cave with exactly that number, then names starting with the text,
            // then mere mentions.
            if (needle.isEmpty()) matches
            else matches.sortedBy { if (it.foldedRef == needle) 0 else if (it.sortName.startsWith(needle)) 1 else 2 }
        CaveSort.LENGTH -> matches.sortedByDescending { it.lengthM ?: 0.0 }
        CaveSort.DEPTH -> matches.sortedByDescending { it.verticalM ?: 0.0 }
        // Measured once per cave, not once per comparison.
        CaveSort.DISTANCE -> matches.map { it to (it.distanceFrom(fromLat, fromLon) ?: Double.MAX_VALUE) }
            .sortedBy { it.second }.map { it.first }
    }
}

/** The register's Hungarian wording in the app's language; unknown values pass through. */
fun protectionLabel(hu: String): String = when (hu) {
    "védett" -> str(R.string.protection_protected)
    "megkülönböztetetten védett" -> str(R.string.protection_special)
    "fokozottan védett" -> str(R.string.protection_strict)
    else -> hu
}

fun accessLabel(hu: String): String = when {
    hu.startsWith("NPI hozzájárulásával") -> str(R.string.access_permit)
    hu.startsWith("magánterületen") -> str(R.string.access_private)
    hu == "lezárt" -> str(R.string.access_locked)
    hu.startsWith("fokozottan védett területen") -> str(R.string.access_strict_area)
    hu.startsWith("beomlott") -> str(R.string.access_collapsed)
    else -> hu
}

/** A field name on a cave's register page. The values themselves stay as the register has them. */
fun registerLabel(hu: String): String = when (hu) {
    "Kataszteri szám" -> str(R.string.reg_number)
    "Hossz" -> str(R.string.length)
    "Vertikális kiterjedés" -> str(R.string.reg_vertical)
    "Mélység" -> str(R.string.depth)
    "Magasság" -> str(R.string.reg_elevation)
    "Település" -> str(R.string.settlement)
    "Hrsz" -> str(R.string.reg_plot)
    "Védettség" -> str(R.string.protection)
    "Látogathatóság" -> str(R.string.access)
    "NP Igazgatóság" -> str(R.string.reg_park)
    "Hatóság" -> str(R.string.reg_authority)
    "Kutatási engedélyek száma" -> str(R.string.reg_permits)
    "Vert. kit." -> str(R.string.reg_vertical)
    "Bejárat tszf. magassága" -> str(R.string.hse_entrance_elevation)
    "Felfedezés éve" -> str(R.string.hse_discovered)
    "Területkód" -> str(R.string.hse_area_code)
    "Típus" -> str(R.string.hse_type)
    "Leírás" -> str(R.string.tag_description)
    "Megközelítés" -> str(R.string.hse_approach)
    "Tudományos jegyzetek" -> str(R.string.hse_science)
    "Szinonímák" -> str(R.string.reg_synonyms)
    "Denevér korlátozás" -> str(R.string.reg_bats)
    "Maximális csoportlétszám" -> str(R.string.reg_group_size)
    "Napi maximális csoportszám" -> str(R.string.reg_groups_daily)
    "Csak elektromos lámpa használható" -> str(R.string.reg_electric_only)
    "Csak kutatócsoporttal látogatható" -> str(R.string.reg_with_researchers)
    "Csak kutatási céllal látogatható" -> str(R.string.reg_research_only)
    "Csak tiszta ruhában látogatható" -> str(R.string.reg_clean_clothes)
    else -> hu
}
