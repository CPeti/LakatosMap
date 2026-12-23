package com.pczumbel.navigator.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LogbookArchiveTest {

    @get:Rule val tmp = TemporaryFolder()

    @Test fun roundTripsVisitsAndPhotos() {
        val from = tmp.newFolder("from")
        val to = tmp.newFolder("to")
        File(from, "a-1.jpg").writeBytes(byteArrayOf(1, 2, 3))
        val contents = LogbookContents(
            visits = listOf(
                Visit(
                    caveKey = "4762-1", osmId = 2, caveName = "Pál-völgyi-barlang", epochDay = 20_000,
                    report = "Szűk járat,\nsok sár", minutesUnderground = 95, rating = 4, photos = "a-1.jpg",
                ),
            ),
            wishes = listOf(Wish("4840-1", "Ariadne")),
            positions = listOf(CavePosition("4120-9", "x", 46.0, 18.0)),
        )
        val zip = ByteArrayOutputStream().also { LogbookArchive.write(it, contents, from) }.toByteArray()

        assertEquals(contents, LogbookArchive.read(zip.inputStream(), to))
        assertArrayEquals(byteArrayOf(1, 2, 3), File(to, "a-1.jpg").readBytes())
    }

    private fun zip(vararg entries: Pair<String, String>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z ->
            entries.forEach { (name, text) ->
                z.putNextEntry(ZipEntry(name))
                z.write(text.toByteArray())
            }
        }
    }.toByteArray()

    @Test fun neverWritesOutsideThePhotoFolder() {
        val to = tmp.newFolder("safe")
        val bad = zip(
            "logbook.json" to """{"visits":[{"caveKey":"k","caveName":"n","epochDay":1,"photos":"../../evil.txt"}]}""",
            "photos/../evil.txt" to "x",
        )
        assertEquals("", LogbookArchive.read(bad.inputStream(), to).visits.single().photos)
        assertFalse(File(to.parentFile, "evil.txt").exists())
        assertEquals(0, to.listFiles()!!.size)
    }

    @Test fun rejectsOtherZips() {
        assertThrows(IllegalStateException::class.java) {
            LogbookArchive.read(zip("readme.txt" to "hi").inputStream(), tmp.root)
        }
    }
}
