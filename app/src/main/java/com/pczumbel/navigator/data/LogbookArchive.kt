package com.pczumbel.navigator.data

import com.pczumbel.navigator.R
import com.pczumbel.navigator.str
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class LogbookContents(
    val format: Int = 1,
    val visits: List<Visit> = emptyList(),
    val wishes: List<Wish> = emptyList(),
    val positions: List<CavePosition> = emptyList(),
)

/** The logbook as a zip: `logbook.json` (readable without this app) plus `photos/`. */
object LogbookArchive {

    private const val INDEX = "logbook.json"
    private const val PHOTOS = "photos/"
    // Only names this app generates. Also what stops "../" in a crafted zip from escaping.
    private val PHOTO_NAME = Regex("[A-Za-z0-9-]+\\.[A-Za-z0-9]+")
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    fun write(out: OutputStream, contents: LogbookContents, photoDir: File) {
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(INDEX))
            zip.write(json.encodeToString(LogbookContents.serializer(), contents).toByteArray())
            zip.closeEntry()
            contents.visits.flatMap { it.photoNames }.distinct()
                .map { File(photoDir, it) }
                .filter { it.isFile }
                .forEach { file ->
                    zip.putNextEntry(ZipEntry(PHOTOS + file.name))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
        }
    }

    /** Unpacks missing photos into [photoDir] and returns the rest. Throws if it isn't a logbook. */
    fun read(input: InputStream, photoDir: File): LogbookContents {
        var contents: LogbookContents? = null
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val photo = entry.name.removePrefix(PHOTOS)
                when {
                    entry.name == INDEX ->
                        contents = json.decodeFromString<LogbookContents>(zip.readBytes().decodeToString())
                    // The index comes first, so nothing is unpacked from a file that has none.
                    contents != null && entry.name.startsWith(PHOTOS) && PHOTO_NAME.matches(photo) -> {
                        val target = File(photoDir, photo)
                        if (!target.exists()) {
                            val part = File(photoDir, "$photo.part")
                            part.outputStream().use { zip.copyTo(it) }
                            part.renameTo(target)
                        }
                    }
                }
            }
        }
        val read = contents ?: error(str(R.string.not_a_logbook))
        // Photo names end up as file paths; drop any this app wouldn't have written.
        return read.copy(
            visits = read.visits.map { v -> v.copy(photos = v.photoNames.filter(PHOTO_NAME::matches).joinToString("\n")) },
        )
    }
}
