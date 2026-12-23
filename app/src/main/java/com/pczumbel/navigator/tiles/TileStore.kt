package com.pczumbel.navigator.tiles

import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.modules.SqlTileWriter
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.MapTileIndex
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore

/**
 * Tiles as bytes, for the 3D map. Shares osmdroid's cache both ways: areas downloaded or seen
 * in 2D work here offline, and nothing is fetched (or paid for) twice.
 */
object TileStore {

    /** As many at once as osmdroid itself allows each server. */
    private const val PARALLEL = 2
    private const val PARALLEL_COMMERCIAL = 6
    private val slots = ConcurrentHashMap<String, Semaphore>()

    private class Cached(val bytes: ByteArray, val expires: Long)

    /** Blocks; null when the tile is neither stored nor to be had. */
    fun tile(source: OnlineTileSourceBase, z: Int, x: Int, y: Int, offlineOnly: Boolean, busyServer: Boolean): ByteArray? {
        val index = MapTileIndex.getTileIndex(z, x, y)
        val cached = read(source, index)
        if (cached != null && (offlineOnly || cached.expires > System.currentTimeMillis())) return cached.bytes
        if (offlineOnly) return null
        val slot = slots.getOrPut(source.name()) { Semaphore(if (busyServer) PARALLEL else PARALLEL_COMMERCIAL) }
        slot.acquire()
        // An out-of-date tile beats a hole in the map.
        return try {
            runCatching { fetch(source, index) }.getOrNull()
        } finally {
            slot.release()
        } ?: cached?.bytes
    }

    private fun read(source: OnlineTileSourceBase, index: Long): Cached? = runCatching {
        SharedTileWriter.instance.getTileCursor(
            SqlTileWriter.getPrimaryKeyParameters(SqlTileWriter.getIndex(index), source),
            arrayOf("tile", SqlTileWriter.COLUMN_EXPIRES),
        ).use { if (it.moveToFirst()) Cached(it.getBlob(0), it.getLong(1)) else null }
    }.getOrNull()

    private fun fetch(source: OnlineTileSourceBase, index: Long): ByteArray? {
        val connection = URL(source.getTileURLString(index)).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("User-Agent", Configuration.getInstance().normalizedUserAgent)
            if (connection.responseCode != 200) return null
            val bytes = connection.inputStream.use { it.readBytes() }
            val expires = source.tileSourcePolicy.computeExpirationTime(connection, System.currentTimeMillis())
            SharedTileWriter.instance.saveFile(source, index, bytes.inputStream(), expires)
            return bytes
        } finally {
            connection.disconnect()
        }
    }
}
