package com.pczumbel.navigator.data

import androidx.room.Entity
import androidx.room.Ignore
import androidx.room.Index
import androidx.room.PrimaryKey
import com.pczumbel.navigator.R
import com.pczumbel.navigator.str
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * A cave entrance, as OSM knows it — the same `natural=cave_entrance` nodes OsmAnd renders.
 *
 * [id] is the OSM node id, which is stable across re-fetches, so repeated downloads of
 * overlapping areas upsert rather than duplicate.
 *
 * Per-event selection and scoring deliberately do NOT live here: the catalog is stable and
 * only *which* caves are in play changes each year. That belongs on the event join row.
 */
@Entity(
    tableName = "caves",
    indices = [Index("lat"), Index("lon")],
)
data class Cave(
    @PrimaryKey val id: Long,
    val name: String?,
    val lat: Double,
    val lon: Double,
    /** OSM `ref` — rarely set on Hungarian caves; [caveRef] is the one that matters. */
    val ref: String?,
    val elevationM: Double?,
    /** `cave_entrance` sub-type: cave, shaft, sinkhole… */
    val entranceType: String?,
    val length: String?,
    val depth: String?,
    val description: String?,
    val fetchedAtEpochMs: Long,
    /**
     * OSM `cave:ref` — in Hungary, the national cave register's cadastral number (e.g.
     * "5452-2"), the key into termeszetvedelem.hu. Added in schema v2; ~1,465 of Hungary's
     * ~2,050 mapped entrances carry one.
     */
    val caveRef: String? = null,
    /** Every OSM tag on the node, as JSON — the detail sheet shows them all. Null before v2. */
    val tagsJson: String? = null,
) {
    @Ignore
    val tags: Map<String, String> = tagsJson?.let {
        runCatching { tagJson.decodeFromString(TAG_MAP, it) }.getOrNull()
    } ?: emptyMap()

    /** The national register's number, whichever tag it ended up in. */
    val registerRef: String?
        get() = if (isExpedition) null else (caveRef?.takeIf { it.isNotBlank() } ?: ref?.takeIf { it.isNotBlank() })
            // A few nodes have it as "Kataszteri szám: 4422-55".
            ?.let { CADASTRAL.find(it)?.value ?: it.trim() }

    /**
     * What visits are stored under: the cadastral number, which all entrances of one cave share
     * and which outlives OSM edits, or the node id when there is none. Expedition caves have
     * their id on that site.
     */
    val key: String get() = pageRef ?: osmKey(id)
    val keys: List<String> get() = listOf(key, osmKey(id)).distinct()

    /** What [Cadastre] finds the cave's page by. */
    val pageRef: String? get() = if (isExpedition) caveRef else registerRef

    /** The number to show: cadastral, or the expedition's own code. */
    val number: String? get() = if (isExpedition) ref else registerRef

    /** From [ExpeditionCaves] rather than OSM. */
    val isExpedition: Boolean get() = id <= EXPEDITION_BASE

    /** Placed by the user ([CavePosition]) rather than mapped in OSM. */
    val isCustomPosition: Boolean get() = id in (EXPEDITION_BASE + 1)..CUSTOM_POSITION_BASE

    /** A stand-in for an event's custom location, not a cave at all. */
    val isEventLocation: Boolean get() = id < 0 && id > CUSTOM_POSITION_BASE

    /** What to show when OSM has no name — unnamed entrances are common. */
    val displayName: String
        get() = name?.takeIf { it.isNotBlank() }
            ?: registerRef?.let { str(R.string.cave_with_number, it) }
            ?: str(R.string.unnamed_entrance, id.toString())

    companion object {
        private val CADASTRAL = Regex("\\d{4}-\\d+")
        private const val CUSTOM_POSITION_BASE = -1_000_000_000_000L
        // Below any custom position, and still exact as a JavaScript number, for the 3D map.
        private const val EXPEDITION_BASE = -1_000_000_000_000_000L

        fun expeditionId(entranceId: Long): Long = EXPEDITION_BASE - entranceId

        /** Stable and unique per cadastral number, and clear of OSM ids and event points. */
        fun customPositionId(ref: String): Long {
            val (region, number) = CADASTRAL.find(ref)?.value?.split('-')?.map { it.toLong() }
                ?: listOf(0L, ref.hashCode().toLong() and 0xffffffffL)
            return CUSTOM_POSITION_BASE - region * 10_000_000_000L - number
        }

        private val tagJson = Json { ignoreUnknownKeys = true }
        private val TAG_MAP = MapSerializer(String.serializer(), String.serializer())

        fun encodeTags(tags: Map<String, String>): String = tagJson.encodeToString(TAG_MAP, tags)
    }
}

fun osmKey(id: Long): String = "osm:$id"
