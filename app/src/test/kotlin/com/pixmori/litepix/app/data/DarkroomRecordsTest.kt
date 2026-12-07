package com.pixmori.litepix.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DarkroomRecordsTest {

    private fun sampleRecord(
        id: String,
        original: Long = 1_000_000L,
        output: Long = 300_000L,
        format: String = "WebP",
        uri: String? = "content://media/external/images/media/42"
    ) = ExportRecord(
        id = id,
        fileName = "photo_$id.webp",
        originalBytes = original,
        outputBytes = output,
        formatName = format,
        exifScrubbed = true,
        timestampMillis = 1_800_000_000_000L,
        outputUri = uri,
        mimeType = "image/webp"
    )

    @Test
    fun appendRecord_prependsNewestAndEnforcesMaxCap() {
        val initial = (1..DarkroomRecords.MAX_RECORDS).map { sampleRecord("old-$it") }
        val updated = DarkroomRecords.appendRecord(initial, sampleRecord("newest"))
        assertEquals(DarkroomRecords.MAX_RECORDS, updated.size)
        assertEquals("newest", updated.first().id)
        assertEquals("old-${DarkroomRecords.MAX_RECORDS - 1}", updated.last().id)
    }

    @Test
    fun totalSavedBytesAndBreakdown_ignoresNegativeDeltasAndGroupsByFormat() {
        val records = listOf(
            sampleRecord("1", original = 2_000_000L, output = 500_000L, format = "WebP"),
            sampleRecord("2", original = 1_000_000L, output = 600_000L, format = "JPEG"),
            sampleRecord("3", original = 200_000L, output = 250_000L, format = "PNG")
        )
        assertEquals(1_900_000L, DarkroomRecords.totalSavedBytes(records))
        val breakdown = DarkroomRecords.savingsByFormat(records)
        assertEquals(mapOf("WebP" to 1_500_000L, "JPEG" to 400_000L), breakdown)
    }

    @Test
    fun encodeAndDecodeRecords_handlesLegacyJsonAndInvalidInputSafely() {
        val original = listOf(sampleRecord("r1"))
        val encoded = DarkroomRecords.encodeRecords(original)
        val decoded = DarkroomRecords.decodeRecords(encoded)
        assertEquals(original, decoded)

        val legacyJson = """
            [{"id":"legacy","fileName":"old.jpg","originalBytes":500000,"outputBytes":200000,"formatName":"JPEG","exifScrubbed":true,"timestampMillis":1700000000000}]
        """.trimIndent()
        val legacy = DarkroomRecords.decodeRecords(legacyJson)
        assertEquals(1, legacy.size)
        assertNull(legacy.first().outputUri)
        assertNull(legacy.first().mimeType)

        assertTrue(DarkroomRecords.decodeRecords("not valid json").isEmpty())
        assertTrue(DarkroomRecords.decodeRecords(null).isEmpty())
    }
}
