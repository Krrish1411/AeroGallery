package io.github.krrish1411.aerogallery

import io.github.krrish1411.aerogallery.data.VaultStorageHelpers
import io.github.krrish1411.aerogallery.ui.tools.ExifDateScanner
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream

class VaultStorageAndExifTest {

    @Test
    fun readFullChunkLoopsUntilFullBufferOrEof() {
        val expected = ByteArray(100) { idx -> (idx % 127).toByte() }
        val trickleStream = object : ByteArrayInputStream(expected) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                return super.read(b, off, minOf(len, 7))
            }
        }
        val buf = ByteArray(100)
        val total = VaultStorageHelpers.readFullChunk(trickleStream, buf)
        assertEquals(100, total)
        assertArrayEquals(expected, buf)
    }

    @Test
    fun exifDateScannerAcceptsValidDateAndRejectsImpossibleCalendarDate() {
        val valid = ExifDateScanner.parseFilenameDateTime("IMG_20240512_143022.jpg")
        assertNotNull(valid)
        assertEquals("2024:05:12 14:30:22", valid!!.first)

        val impossible = ExifDateScanner.parseFilenameDateTime("IMG_20240231_120000.jpg")
        assertNull(impossible)
    }
}
