package com.example

import com.example.data.excel.SpreadsheetCodec
import com.example.domain.NfcUidCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class NfcAndExcelTest {

    @Test
    fun `uid 32 EC 93 CD calculates exact reader ID 14760466`() {
        val uidBytes = NfcUidCalculator.parseHexUid("32:EC:93:CD")
        assertNotNull(uidBytes)

        val result = NfcUidCalculator.calculateFromBytes(uidBytes!!).getOrThrow()
        assertEquals("32:EC:93:CD", result.rawHexColon)
        assertEquals("CD 93 EC 32", result.reversedHexSpaced)
        assertEquals("cd93ec32", result.reversedHexCompact)
        assertEquals("0x93", result.facilityCodeHex)
        assertEquals(147, result.facilityCode)
        assertEquals("0xEC32", result.cardNumberHex)
        assertEquals("60466", result.cardNumberPadded)
        assertEquals("14760466", result.calculatedId)
    }

    @Test
    fun `card number is always left padded with zeros to 5 digits`() {
        // Reversed: AA 05 00 2A -> FC = 0x05 = 5, CN = 0x002A = 42 -> "00042" -> "500042"
        val mobileBytes = byteArrayOf(0x2A.toByte(), 0x00.toByte(), 0x05.toByte(), 0xAA.toByte())
        val result = NfcUidCalculator.calculateFromBytes(mobileBytes).getOrThrow()
        assertEquals(5, result.facilityCode)
        assertEquals("00042", result.cardNumberPadded)
        assertEquals("500042", result.calculatedId)
    }

    @Test
    fun `xlsx export and import preserves Czech diacritics and chip IDs`() {
        val headers = listOf("ID čipu", "Jméno", "Oddělení", "Poznámka")
        val rows = listOf(
            listOf("14760466", "Jan Novák", "Údržba", "Hlavní vstup"),
            listOf("500042", "Petra Dvořáková", "Správa", "Kancelář 2. patro")
        )

        val out = ByteArrayOutputStream()
        SpreadsheetCodec.writeXlsx(out, "Seznam", headers, rows)

        val parsed = SpreadsheetCodec.parseFile(
            ByteArrayInputStream(out.toByteArray()),
            "test_seznam.xlsx"
        ).getOrThrow()

        assertEquals(headers, parsed.headers)
        assertEquals(2, parsed.rows.size)
        assertEquals("14760466", parsed.rows[0][0])
        assertEquals("Jan Novák", parsed.rows[0][1])
        assertEquals("Údržba", parsed.rows[0][2])
        assertEquals("Petra Dvořáková", parsed.rows[1][1])
    }

    @Test
    fun `csv import with semicolon delimiter parses Czech rows cleanly`() {
        val csv = "\uFEFFID čipu;Jméno;Byt\n14760466;Karel Černý;Byt č. 12\n"
        val parsed = SpreadsheetCodec.parseFile(
            ByteArrayInputStream(csv.toByteArray(Charsets.UTF_8)),
            "obyvatele.csv"
        ).getOrThrow()

        assertTrue(parsed.headers.contains("ID čipu"))
        assertEquals("14760466", parsed.rows[0][0])
        assertEquals("Karel Černý", parsed.rows[0][1])
        assertEquals("Byt č. 12", parsed.rows[0][2])
    }

    @Test
    fun `legacy binary xls file with numeric chip IDs and Czech diacritics imports cleanly`() {
        val out = ByteArrayOutputStream()
        org.apache.poi.hssf.usermodel.HSSFWorkbook().use { wb ->
            val sheet = wb.createSheet("Čipy")
            val header = sheet.createRow(0)
            header.createCell(0).setCellValue("ID čipu")
            header.createCell(1).setCellValue("Obyvatel")
            header.createCell(2).setCellValue("Byt")

            val row1 = sheet.createRow(1)
            row1.createCell(0).setCellValue(14760466.0)
            row1.createCell(1).setCellValue("Jiří Procházka")
            row1.createCell(2).setCellValue("Čp. 857 / 3. patro")
            wb.write(out)
        }

        val parsed = SpreadsheetCodec.parseFile(
            ByteArrayInputStream(out.toByteArray()),
            "stary_seznam.xls"
        ).getOrThrow()

        assertEquals(listOf("ID čipu", "Obyvatel", "Byt"), parsed.headers)
        assertEquals("14760466", parsed.rows[0][0])
        assertEquals("Jiří Procházka", parsed.rows[0][1])
        assertEquals("Čp. 857 / 3. patro", parsed.rows[0][2])
    }

    @Test
    fun `password hashing uses random salt and verifies accurately`() {
        val hashed1 = com.example.security.PasswordHasher.hashPassword("TajneHeslo123")
        val hashed2 = com.example.security.PasswordHasher.hashPassword("TajneHeslo123")

        assertTrue(hashed1.saltBase64 != hashed2.saltBase64)
        assertTrue(hashed1.hashBase64 != hashed2.hashBase64)
        assertTrue(
            com.example.security.PasswordHasher.verifyPassword(
                "TajneHeslo123",
                hashed1.saltBase64,
                hashed1.hashBase64
            )
        )
        assertTrue(
            !com.example.security.PasswordHasher.verifyPassword(
                "SpatneHeslo",
                hashed1.saltBase64,
                hashed1.hashBase64
            )
        )
    }

    @Test
    fun `NfcScanDeduplicator suppresses duplicate reads of the same chip within cooldown or while popup is open`() {
        var now = 1_000L
        val deduplicator = com.example.domain.NfcScanDeduplicator(
            cooldownMs = 2_500L,
            clockMs = { now }
        )
        val chipA = NfcUidCalculator.parseHexUid("32:EC:93:CD")!!
        val chipB = NfcUidCalculator.parseHexUid("2A:00:05:AA")!!

        // First scan of chip A is accepted
        assertTrue(deduplicator.shouldProcessScan(chipA, isSameChipPopupOpen = false))

        // Immediate second bounce 300ms later is suppressed
        now = 1_300L
        assertTrue(!deduplicator.shouldProcessScan(chipA, isSameChipPopupOpen = false))

        // A different chip B is accepted immediately even within cooldown
        now = 1_500L
        assertTrue(deduplicator.shouldProcessScan(chipB, isSameChipPopupOpen = false))

        // While chip B's popup remains open, even after cooldown it will not re-log duplicate scans
        now = 5_000L
        assertTrue(!deduplicator.shouldProcessScan(chipB, isSameChipPopupOpen = true))

        // Once popup is closed and cooldown has elapsed, chip B can be scanned again
        now = 8_000L
        assertTrue(deduplicator.shouldProcessScan(chipB, isSameChipPopupOpen = false))
    }
}
