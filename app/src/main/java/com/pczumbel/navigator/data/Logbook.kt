package com.pczumbel.navigator.data

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import com.pczumbel.navigator.R
import com.pczumbel.navigator.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.time.LocalDate
import java.util.UUID

/**
 * One trip to one cave.
 *
 * The cave is referenced by [caveKey] (see [Cave.key]) and never by a foreign key: the cave
 * catalogue gets replaced on every update, and a visit must survive its cave being renamed or
 * dropped from it. For the same reason the name and position are copied in.
 */
@Serializable
@Entity(tableName = "visits", indices = [Index("caveKey"), Index("epochDay")])
data class Visit(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val caveKey: String,
    /** The OSM entrance it was logged from, so the visit still matches if its number changes. */
    val osmId: Long? = null,
    val caveName: String,
    val settlement: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val epochDay: Long,
    val title: String = "",
    val report: String = "",
    val companions: String = "",
    val minutesUnderground: Int? = null,
    /** 1–5, or null when not rated. */
    val rating: Int? = null,
    /** File names inside [LogbookRepository.photoDir], one per line. */
    val photos: String = "",
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(epochDay)
    val photoNames: List<String> get() = photos.split('\n').filter { it.isNotBlank() }
    val caveKeys: List<String> get() = listOfNotNull(caveKey, osmId?.let { osmKey(it) })
}

/** A cave on the "want to visit" list. */
@Serializable
@Entity(tableName = "wishes")
data class Wish(
    @PrimaryKey val caveKey: String,
    val caveName: String,
    val addedAtEpochMs: Long = System.currentTimeMillis(),
)

/** A position the user entered for a register cave that OSM doesn't have. */
@Serializable
@Entity(tableName = "positions")
data class CavePosition(
    @PrimaryKey val caveKey: String,
    val caveName: String,
    val lat: Double,
    val lon: Double,
) {
    /** A stand-in entrance, so it draws, routes and opens like any other cave. */
    fun asCave() = Cave(
        id = Cave.customPositionId(caveKey),
        name = caveName,
        lat = lat,
        lon = lon,
        ref = null,
        elevationM = null,
        entranceType = null,
        length = null,
        depth = null,
        description = null,
        fetchedAtEpochMs = 0,
        caveRef = caveKey,
    )
}

@Dao
interface LogbookDao {
    @Query("SELECT * FROM visits ORDER BY epochDay DESC, updatedAtEpochMs DESC")
    fun observeVisits(): Flow<List<Visit>>

    @Query("SELECT * FROM visits WHERE id = :id")
    fun observeVisit(id: String): Flow<Visit?>

    @Upsert
    suspend fun upsertVisits(visits: List<Visit>)

    @Query("DELETE FROM visits WHERE id = :id")
    suspend fun deleteVisit(id: String)

    @Query("SELECT * FROM wishes ORDER BY addedAtEpochMs DESC")
    fun observeWishes(): Flow<List<Wish>>

    @Upsert
    suspend fun upsertWishes(wishes: List<Wish>)

    @Query("DELETE FROM wishes WHERE caveKey IN (:caveKeys)")
    suspend fun deleteWishes(caveKeys: List<String>)

    @Query("SELECT * FROM positions")
    fun observePositions(): Flow<List<CavePosition>>

    @Upsert
    suspend fun upsertPositions(positions: List<CavePosition>)

    @Query("DELETE FROM positions WHERE caveKey = :caveKey")
    suspend fun deletePosition(caveKey: String)
}

/**
 * Its own database because this is the one thing in the app that can't be downloaded again.
 * The schema is exported (app/schemas) so later versions can be migrated and checked; never
 * give this one a destructive fallback.
 */
@Database(entities = [Visit::class, Wish::class, CavePosition::class], version = 1, exportSchema = true)
abstract class LogbookDatabase : RoomDatabase() {
    abstract fun dao(): LogbookDao
}

class LogbookRepository(private val context: Context) {

    private val dao = Room.databaseBuilder(context, LogbookDatabase::class.java, "logbook.db").build().dao()

    val photoDir = File(context.filesDir, "logbook_photos").apply { mkdirs() }
    val visits: Flow<List<Visit>> = dao.observeVisits()
    val wishes: Flow<List<Wish>> = dao.observeWishes()
    val positions: Flow<List<CavePosition>> = dao.observePositions()

    fun visit(id: String): Flow<Visit?> = dao.observeVisit(id)
    fun photo(name: String) = File(photoDir, name)

    suspend fun save(visit: Visit) = dao.upsertVisits(listOf(visit.copy(updatedAtEpochMs = System.currentTimeMillis())))
    suspend fun saveAll(visits: List<Visit>) = dao.upsertVisits(visits)

    suspend fun delete(visit: Visit) {
        dao.deleteVisit(visit.id)
        deletePhotos(visit.photoNames)
    }

    suspend fun setWish(keys: List<String>, name: String, wished: Boolean) =
        if (wished) dao.upsertWishes(listOf(Wish(keys.first(), name))) else dao.deleteWishes(keys)

    suspend fun setPosition(position: CavePosition) = dao.upsertPositions(listOf(position))
    suspend fun deletePosition(caveKey: String) = dao.deletePosition(caveKey)

    /** Copies a picked photo in, so the visit keeps it if the original is deleted. Returns its name. */
    suspend fun addPhoto(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val extension = context.contentResolver.getType(uri)
                ?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) } ?: "jpg"
            val name = "${UUID.randomUUID()}.$extension"
            val input = context.contentResolver.openInputStream(uri) ?: error(str(R.string.photo_unreadable))
            try {
                input.use { from -> photo(name).outputStream().use { from.copyTo(it) } }
            } catch (e: Exception) {
                photo(name).delete()
                throw e
            }
            name
        }
    }

    suspend fun deletePhotos(names: List<String>) = withContext(Dispatchers.IO) {
        names.forEach { photo(it).delete() }
    }

    // ---- export / import -------------------------------------------------------------------

    suspend fun export(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val contents = LogbookContents(visits = visits.first(), wishes = wishes.first(), positions = positions.first())
            // "wt": truncate, or overwriting a longer file would leave its tail behind.
            val out = context.contentResolver.openOutputStream(uri, "wt") ?: error(str(R.string.file_unreadable))
            out.use { LogbookArchive.write(it, contents, photoDir) }
            contents.visits.size
        }
    }

    /**
     * Merges: visits are matched by id and the more recently edited copy wins, so importing the
     * same file twice, or an old backup, never duplicates or loses anything.
     */
    suspend fun import(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val input = context.contentResolver.openInputStream(uri) ?: error(str(R.string.file_unreadable))
            val contents = input.use { LogbookArchive.read(it, photoDir) }
            val mine = visits.first().associateBy { it.id }
            val fresh = contents.visits.filter { v -> mine[v.id]?.let { it.updatedAtEpochMs < v.updatedAtEpochMs } ?: true }
            dao.upsertVisits(fresh)
            val myWishes = wishes.first().mapTo(HashSet()) { it.caveKey }
            dao.upsertWishes(contents.wishes.filterNot { it.caveKey in myWishes })
            val myPositions = positions.first().mapTo(HashSet()) { it.caveKey }
            dao.upsertPositions(contents.positions.filterNot { it.caveKey in myPositions })
            fresh.size
        }
    }
}
