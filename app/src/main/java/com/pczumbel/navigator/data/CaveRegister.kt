package com.pczumbel.navigator.data

import android.content.Context
import com.pczumbel.navigator.R
import com.pczumbel.navigator.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** One row of the national cave register's list. Absent numbers mean the register says 0 or nothing. */
@Serializable
data class RegisterCave(
    val ref: String,
    val name: String,
    val lengthM: Double? = null,
    val verticalM: Double? = null,
    val depthM: Double? = null,
    val settlement: String? = null,
    val protection: String? = null,
    val access: List<String> = emptyList(),
)

@Serializable
data class RegisterFile(val generatedAtMs: Long, val caves: List<RegisterCave>)

/**
 * The register's full list (~4,260 caves), as opposed to [Cadastre], which fetches one cave's
 * page. Ships in the APK (tools/update_bundled_register.py) and can be refreshed on the phone;
 * whichever copy is newer wins, so an app update never brings back older data.
 */
class CaveRegister(context: Context) {

    private val assets = context.applicationContext.assets
    private val updated = File(context.filesDir, "register_hu.json")

    private val state = MutableStateFlow<RegisterFile?>(null)
    val list: Flow<RegisterFile> = state.filterNotNull()

    suspend fun load() = withContext(Dispatchers.IO) {
        val bundled = JSON.decodeFromString<RegisterFile>(
            assets.open("register_hu.json").bufferedReader().use { it.readText() },
        )
        val local = updated.takeIf { it.isFile }?.let {
            runCatching { JSON.decodeFromString<RegisterFile>(it.readText()) }.getOrNull()
        }
        state.value = listOfNotNull(bundled, local).maxBy { it.generatedAtMs }
    }

    /** Returns how many caves the register lists now. */
    suspend fun refresh(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL(LIST_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "navigator/0.2 (personal cave map; register list)")
            }
            val html = try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    error(str(R.string.register_status, connection.responseCode))
                }
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                connection.disconnect()
            }
            val caves = parseList(html)
            val file = RegisterFile(System.currentTimeMillis(), caves)
            // Write aside and rename, so a crash midway can't leave half a file.
            val part = File(updated.path + ".part")
            part.writeText(JSON.encodeToString(RegisterFile.serializer(), file))
            check(part.renameTo(updated)) { str(R.string.register_save_failed) }
            state.value = file
            caves.size
        }
    }

    companion object {
        private const val LIST_URL = "https://termeszetvedelem.hu/wp-admin/admin-ajax.php" +
            "?action=searchTypeFilter&type=orszagos-barlangnyilvantartas"

        private val JSON = Json { ignoreUnknownKeys = true; explicitNulls = false }
        private val ROW = Regex("(?s)<tr class='item'>(.*?)</tr>")
        private val CELL = Regex("(?s)<td[^>]*>(.*?)</td>")
        private val TAG = Regex("<[^>]+>")
        private val COUNT = Regex("""<span>(\d+) találat""")

        /**
         * Throws unless the number of rows matches the total the page itself states — a layout
         * change or a cut-off response must not replace a good list with a partial one.
         */
        fun parseList(html: String): List<RegisterCave> {
            val caves = ROW.findAll(html).mapNotNull { row ->
                val c = CELL.findAll(row.groupValues[1])
                    .map { Cadastre.decodeEntities(it.groupValues[1].replace(TAG, "")).trim() }
                    .toList()
                if (c.size < 11) return@mapNotNull null
                fun number(i: Int) = c[i].toDoubleOrNull()?.takeIf { it > 0 }
                RegisterCave(
                    ref = c[1],
                    name = c[2],
                    lengthM = number(3),
                    verticalM = number(4),
                    depthM = number(5),
                    settlement = c[8].ifEmpty { null },
                    protection = c[9].ifEmpty { null },
                    access = c[10].split(';').map { it.trim() }.filter { it.isNotEmpty() },
                )
            }.toList()
            val expected = COUNT.find(html)?.groupValues?.get(1)?.toIntOrNull()
            check(caves.isNotEmpty() && caves.size == expected) {
                str(R.string.register_incomplete, caves.size, (expected ?: "?").toString())
            }
            return caves
        }
    }
}
