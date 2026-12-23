package com.pczumbel.navigator.data

import android.content.Context
import com.pczumbel.navigator.R
import com.pczumbel.navigator.str
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** One cave entrance as the expedition's own map page has it. A cave with several is there several times. */
@Serializable
data class ExpeditionEntrance(
    @SerialName("id") val caveId: Int,
    @SerialName("entrance_id") val entranceId: Long,
    val name: String,
    @SerialName("entrance_name") val entranceName: String? = null,
    @SerialName("is_primary") val primary: Boolean = false,
    @SerialName("cave_code") val code: String? = null,
    val length: Double? = null,
    val depth: Double? = null,
    val elevation: Double? = null,
    @SerialName("exploration_status") val status: String? = null,
    val zone: String? = null,
    val attributes: List<Attribute> = emptyList(),
    val lat: Double = 0.0,
    val lon: Double = 0.0,
) {
    @Serializable
    data class Attribute(val name: String)
}

@Serializable
data class ExpeditionFile(val syncedAtMs: Long, val entrances: List<ExpeditionEntrance>)

/**
 * The caves of the Hungarian Speleo Expedition Montenegro (hse-montenegro.org), in the Lovćen
 * mountains. Kept in a file of their own rather than among the OSM caves, so the switch for them
 * only decides whether they are handed out, and a sync can replace the lot.
 *
 * The site has no API for them, but its public map page carries every entrance as GeoJSON. What a
 * cave's own page adds (description, photos, surveys) comes through [Cadastre], like a register page.
 */
class ExpeditionCaves(context: Context, enabled: Flow<Boolean>, scope: CoroutineScope) {

    class Synced(val atMs: Long, val caves: List<Cave>) {
        val caveCount = caves.distinctBy { it.key }.size
        internal val byId = caves.associateBy { it.id }
    }

    private val file = File(context.filesDir, "hse_montenegro.json")
    private val state = MutableStateFlow<Synced?>(null)

    /** Null until the first sync. */
    val synced: StateFlow<Synced?> = state

    /** What to show: nothing while switched off. */
    val shown: Flow<List<Cave>> = combine(state, enabled) { s, on -> if (on) s?.caves.orEmpty() else emptyList() }

    private val loading = scope.launch(Dispatchers.IO) {
        file.takeIf { it.isFile }
            ?.let { runCatching { JSON.decodeFromString<ExpeditionFile>(it.readText()) }.getOrNull() }
            // A sync that finished first is newer.
            ?.let { state.compareAndSet(null, it.synced()) }
    }

    /** Also while switched off: an event or a route may still have the cave. */
    suspend fun byId(id: Long): Cave? {
        loading.join()
        return state.value?.byId?.get(id)
    }

    /** Whether there is a saved copy, once that is known. */
    suspend fun hasData(): Boolean {
        loading.join()
        return state.value != null
    }

    /** Replaces the saved copy. Returns how many caves there are now; after a failure the old copy stays. */
    suspend fun sync(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL("$SITE/map/").openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "navigator/1.1 (cave map; expedition caves)")
            }
            val html = try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    error(str(R.string.hse_status, connection.responseCode))
                }
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                connection.disconnect()
            }
            val fresh = ExpeditionFile(System.currentTimeMillis(), parseMap(html))
            // Write aside and rename, so a crash midway can't leave half a file.
            val part = File(file.path + ".part")
            part.writeText(JSON.encodeToString(ExpeditionFile.serializer(), fresh))
            check(part.renameTo(file)) { str(R.string.hse_save_failed) }
            fresh.synced().also { state.value = it }.caveCount
        }
    }

    companion object {
        private const val SITE = "https://www.hse-montenegro.org"
        private const val KEY_PREFIX = "hse:"

        // Tags, as the rest of the app keeps a cave's extra facts. Values are the site's own.
        const val TAG_STATUS = "hse:status"
        const val TAG_ZONE = "hse:zone"
        const val TAG_FEATURES = "hse:features"

        private val JSON = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            explicitNulls = false
        }

        /** Whether [key] is one of this source's, as opposed to a cadastral number. */
        fun owns(key: String): Boolean = key.startsWith(KEY_PREFIX)

        fun pageUrl(key: String): String = "$SITE/caves/${key.removePrefix(KEY_PREFIX)}/"

        private fun ExpeditionFile.synced() = Synced(syncedAtMs, asCaves(entrances, syncedAtMs))

        /** Throws if the page no longer has the data in it, so a redesign can't empty the saved copy. */
        fun parseMap(html: String): List<ExpeditionEntrance> {
            @Serializable
            class Geometry(val coordinates: List<Double>)

            @Serializable
            class Feature(val geometry: Geometry? = null, val properties: ExpeditionEntrance)

            @Serializable
            class Collection(val features: List<Feature>)

            // The page writes it on a single line.
            val data = html.substringAfter("const cavesData = ", "").substringBefore('\n').trim().removeSuffix(";")
            val features = runCatching { JSON.decodeFromString(Collection.serializer(), data).features }.getOrNull()
            return features.orEmpty()
                .mapNotNull { f ->
                    val (lon, lat) = f.geometry?.coordinates?.takeIf { it.size >= 2 } ?: return@mapNotNull null
                    f.properties.copy(lat = lat, lon = lon)
                }
                .ifEmpty { error(str(R.string.hse_unreadable)) }
        }

        /** The main entrance comes first and has the cave's name; the others add their own to it. */
        fun asCaves(entrances: List<ExpeditionEntrance>, syncedAtMs: Long): List<Cave> =
            entrances.groupBy { it.caveId }.values.flatMap { group ->
                group.sortedByDescending { it.primary }.mapIndexed { i, e ->
                    Cave(
                        id = Cave.expeditionId(e.entranceId),
                        name = if (i == 0 || e.entranceName.isNullOrBlank() || e.entranceName == e.name) e.name else "${e.name} – ${e.entranceName}",
                        lat = e.lat,
                        lon = e.lon,
                        ref = e.code?.trim()?.ifEmpty { null },
                        elevationM = e.elevation,
                        entranceType = null,
                        length = e.length?.takeIf { it > 0 }?.toString(),
                        depth = e.depth?.takeIf { it > 0 }?.toString(),
                        description = null,
                        fetchedAtEpochMs = syncedAtMs,
                        caveRef = KEY_PREFIX + e.caveId,
                        tagsJson = Cave.encodeTags(
                            listOfNotNull(
                                e.status?.let { TAG_STATUS to it },
                                e.zone?.let { TAG_ZONE to it },
                                e.attributes.takeIf { it.isNotEmpty() }
                                    ?.let { list -> TAG_FEATURES to list.joinToString(";") { it.name } },
                            ).toMap(),
                        ),
                    )
                }
            }

        private val INLINE = Regex("</?(?:a|b|i|u|em|strong|span|small|sub|sup)\\b[^>]*>")
        private val FIELD = Regex("(?s)<dt[^>]*>(.*?)</dt>\\s*<dd[^>]*>(.*?)</dd>")
        private val SECTION = Regex("(?s)<h3>(?:\\s*<i [^>]*></i>)?([^<]+)</h3>(.*?)(?=<h[35]|<!--|</main>)")
        private val SECTIONS = setOf("Leírás", "Megközelítés", "Tudományos jegyzetek")
        // Photos and survey maps. Not the SVG and PDF ones, which the gallery can't draw.
        private val IMAGE = Regex("(?i)src=\"(https://[^\"]+/caves/(?:photos|maps)/[^\"]+\\.(?:jpe?g|png|webp))\"")

        /** A cave's own page. Null if it isn't one. */
        fun parsePage(html: String, key: String, nowMs: Long): CadastreEntry? {
            if ("Alapadatok" !in html) return null
            fun text(part: String) = Cadastre.htmlToLines(part.replace(INLINE, "")).joinToString("\n\n")
            return CadastreEntry(
                ref = key,
                name = null,
                fields = FIELD.findAll(html)
                    .map { CadastreField(text(it.groupValues[1]).removeSuffix(":"), text(it.groupValues[2])) }
                    .filter { it.value.isNotEmpty() }
                    .distinct().toList(),
                visiting = emptyList(),
                description = null,
                url = pageUrl(key),
                images = IMAGE.findAll(html).map { Cadastre.decodeEntities(it.groupValues[1]) }
                    // Photos first: the strip shows only the first few.
                    .distinct().sortedBy { "/caves/maps/" in it }.toList(),
                fetchedAtEpochMs = nowMs,
                sections = SECTION.findAll(html)
                    .map { CadastreField(it.groupValues[1].trim(), text(it.groupValues[2])) }
                    .filter { it.label in SECTIONS && it.value.isNotEmpty() }
                    .toList(),
            )
        }
    }
}

fun explorationLabel(status: String): String = when (status) {
    "to_check" -> str(R.string.hse_to_check)
    "partial" -> str(R.string.hse_partial)
    "partial_surveyed" -> str(R.string.hse_partial_surveyed)
    "explored" -> str(R.string.hse_explored)
    "explored_surveyed" -> str(R.string.hse_explored_surveyed)
    else -> status
}

/** The site's Hungarian wording in the app's language; new ones pass through. */
fun featureLabel(hu: String): String = when (hu) {
    "Hó" -> str(R.string.hse_snow)
    "Jég" -> str(R.string.hse_ice)
    "Szűk meander" -> str(R.string.hse_meander)
    "Vertikális" -> str(R.string.hse_vertical)
    "Horizontális" -> str(R.string.hse_horizontal)
    "Fosszilis járatrészek" -> str(R.string.hse_fossil)
    "Időszakosan aktív járatrészek" -> str(R.string.hse_seasonal)
    "Állandóan aktív járatrészek" -> str(R.string.hse_active)
    "Kötéltechnika nélkül járható" -> str(R.string.hse_no_rope)
    "Omladék" -> str(R.string.hse_breakdown)
    "Tó" -> str(R.string.hse_lake)
    "Víznyelő" -> str(R.string.hse_ponor)
    "Törmelék" -> str(R.string.hse_debris)
    else -> hu
}
