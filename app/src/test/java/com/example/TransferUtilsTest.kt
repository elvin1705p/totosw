package com.example

import com.example.data.model.FileCategory
import com.example.utils.ContactHelper
import com.example.utils.DeviceContact
import com.example.utils.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferUtilsTest {
    @Test
    fun `generateSixDigitCode produces six digits`() {
        repeat(20) {
            val code = FormatUtils.generateSixDigitCode()
            assertTrue(Regex("^[0-9]{6}$").matches(code))
        }
    }

    @Test
    fun `extractSixDigitCode parses qr uri and raw code`() {
        assertEquals("482915", FormatUtils.extractSixDigitCode("totoswitch://pair?code=482915"))
        assertEquals("009123", FormatUtils.extractSixDigitCode("  009123 "))
        assertNull(FormatUtils.extractSixDigitCode("invalid-qr-payload"))
    }

    @Test
    fun `formatBytes formats B KB MB GB accurately`() {
        assertEquals("512 B", FormatUtils.formatBytes(512L))
        assertEquals("1.50 MB", FormatUtils.formatBytes(1572864L))
        assertEquals("2.00 GB", FormatUtils.formatBytes(2L * 1024L * 1024L * 1024L))
    }

    @Test
    fun `file category detection maps mime types and extensions`() {
        assertEquals(FileCategory.PHOTOS, FileCategory.fromMimeOrName("image/jpeg", "img.jpg"))
        assertEquals(FileCategory.VIDEOS, FileCategory.fromMimeOrName("video/mp4", "clip.mp4"))
        assertEquals(FileCategory.AUDIO, FileCategory.fromMimeOrName("audio/mpeg", "song.mp3"))
        assertEquals(FileCategory.DOCUMENTS, FileCategory.fromMimeOrName("application/pdf", "cv.pdf"))
        assertEquals(FileCategory.APKS, FileCategory.fromMimeOrName("application/vnd.android.package-archive", "app.apk"))
        assertEquals(FileCategory.APKS, FileCategory.fromMimeOrName("application/octet-stream", "game.xapk"))
        assertEquals(FileCategory.APKS, FileCategory.fromMimeOrName("application/zip", "bundle.apks"))
        assertEquals(FileCategory.CONTACTS, FileCategory.fromMimeOrName("text/vcard", "agenda.vcf"))
        assertEquals(FileCategory.CONTACTS, FileCategory.fromMimeOrName("text/x-vcard", "respaldo.vcard"))
        assertEquals(FileCategory.OTHER, FileCategory.fromMimeOrName("application/zip", "backup.zip"))
    }

    @Test
    fun `formatMb always displays size in MB`() {
        assertEquals("0.50 MB", FormatUtils.formatMb(512L * 1024L))
        assertEquals("24.50 MB", FormatUtils.formatMb((24.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun `single vcf builds and parses multiple contacts accurately`() {
        val input = listOf(
            DeviceContact(
                id = "1",
                name = "Ana López",
                phones = listOf("+525512345678"),
                emails = listOf("ana@example.com")
            ),
            DeviceContact(
                id = "2",
                name = "Carlos Ruiz",
                phones = listOf("+525587654321", "+525500001111"),
                emails = emptyList()
            )
        )
        val vcf = ContactHelper.buildSingleVcfString(input)
        val parsed = ContactHelper.parseVcfText(vcf)
        assertEquals(2, parsed.size)
        assertEquals("Ana López", parsed[0].name)
        assertEquals(listOf("+525512345678"), parsed[0].phones)
        assertEquals(listOf("ana@example.com"), parsed[0].emails)
        assertEquals("Carlos Ruiz", parsed[1].name)
        assertEquals(2, parsed[1].phones.size)
    }
}
