package com.example

import com.example.data.model.FormatAppOptions
import com.example.data.model.KhataEntryMode
import com.example.data.model.MovementType
import com.example.data.model.ResetPeriod
import com.example.data.model.SavedParty
import com.example.data.model.SavedTransporter
import com.example.data.model.StockEntry
import com.example.data.model.YearMonthKey
import com.example.data.repository.KhataRepository
import com.example.data.storage.DirectoryImportTarget
import com.example.data.storage.DirectoryLlmImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class KhataCalculationsTest {

    private fun millisFor(year: Int, monthZeroBased: Int, day: Int): Long {
        return Calendar.getInstance().apply {
            set(year, monthZeroBased, day, 10, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun yearMonthNavigationCrossesYearBoundariesCorrectly() {
        val jan2026 = YearMonthKey(2026, Calendar.JANUARY)
        val dec2025 = jan2026.previous()
        assertEquals(2025, dec2025.year)
        assertEquals(Calendar.DECEMBER, dec2025.month)

        val backToJan = dec2025.next()
        assertEquals(jan2026, backToJan)
    }

    @Test
    fun partyMonthlyTotalsSeparateOutAndInPerMonth() {
        val entries = listOf(
            StockEntry(
                id = 1,
                customerName = "Sharma Traders",
                transportName = "VRL Transport",
                movementType = MovementType.OUT.code,
                boxCount = 12,
                bagCount = 5,
                timestampMillis = millisFor(2026, Calendar.NOVEMBER, 10)
            ),
            StockEntry(
                id = 2,
                customerName = "sharma traders ",
                transportName = "Patel Roadways",
                movementType = MovementType.OUT.code,
                boxCount = 8,
                bagCount = 10,
                timestampMillis = millisFor(2026, Calendar.NOVEMBER, 22)
            ),
            StockEntry(
                id = 3,
                customerName = "Sharma Traders",
                transportName = "VRL Transport",
                movementType = MovementType.IN.code,
                boxCount = 3,
                bagCount = 2,
                timestampMillis = millisFor(2026, Calendar.NOVEMBER, 25)
            ),
            StockEntry(
                id = 4,
                customerName = "Sharma Traders",
                transportName = "VRL Transport",
                movementType = MovementType.OUT.code,
                boxCount = 25,
                bagCount = 15,
                timestampMillis = millisFor(2026, Calendar.DECEMBER, 4)
            )
        )

        val monthly = KhataRepository.computePartyMonthlySummaries(entries, "Sharma Traders")
        assertEquals(2, monthly.size)

        val dec = monthly[0]
        assertEquals(YearMonthKey(2026, Calendar.DECEMBER), dec.yearMonth)
        assertEquals(25, dec.boxesOut)
        assertEquals(15, dec.bagsOut)
        assertEquals(40, dec.totalGivenUnits)
        assertEquals(1, dec.outEntryCount)

        val nov = monthly[1]
        assertEquals(YearMonthKey(2026, Calendar.NOVEMBER), nov.yearMonth)
        assertEquals(20, nov.boxesOut)
        assertEquals(15, nov.bagsOut)
        assertEquals(3, nov.boxesIn)
        assertEquals(2, nov.bagsIn)
        assertEquals(35, nov.totalGivenUnits)
        assertEquals(2, nov.outEntryCount)
        assertEquals(1, nov.inEntryCount)
    }

    @Test
    fun transporterMonthlyTotalsAndPartyBreakdownAreAccurate() {
        val entries = listOf(
            StockEntry(
                id = 1,
                customerName = "Sharma Traders",
                transportName = "VRL Transport",
                movementType = MovementType.OUT.code,
                boxCount = 10,
                bagCount = 4,
                timestampMillis = millisFor(2026, Calendar.DECEMBER, 5)
            ),
            StockEntry(
                id = 2,
                customerName = "Patel Agro",
                transportName = "vrl transport ",
                movementType = MovementType.OUT.code,
                boxCount = 6,
                bagCount = 8,
                timestampMillis = millisFor(2026, Calendar.DECEMBER, 8)
            ),
            StockEntry(
                id = 3,
                customerName = "Sharma Traders",
                transportName = "VRL Transport",
                movementType = MovementType.IN.code,
                boxCount = 2,
                bagCount = 1,
                timestampMillis = millisFor(2026, Calendar.DECEMBER, 9)
            ),
            StockEntry(
                id = 4,
                customerName = "Mehta Hardware",
                transportName = "TCI Freight",
                movementType = MovementType.OUT.code,
                boxCount = 30,
                bagCount = 0,
                timestampMillis = millisFor(2026, Calendar.DECEMBER, 10)
            )
        )

        val decKey = YearMonthKey(2026, Calendar.DECEMBER)
        val vrlMonthly = KhataRepository.computeTransporterMonthlySummaries(entries, "VRL Transport")
        assertEquals(1, vrlMonthly.size)
        assertEquals(16, vrlMonthly[0].boxesOut)
        assertEquals(12, vrlMonthly[0].bagsOut)
        assertEquals(2, vrlMonthly[0].boxesIn)
        assertEquals(1, vrlMonthly[0].bagsIn)
        assertEquals(18, vrlMonthly[0].totalBoxes)
        assertEquals(13, vrlMonthly[0].totalBags)
        assertEquals(2, vrlMonthly[0].partyCount)

        val partyBreakdown = KhataRepository.computePartiesForTransporterMonth(entries, "VRL Transport", decKey)
        assertEquals(2, partyBreakdown.size)
        val sharma = partyBreakdown.first { it.partyName == "Sharma Traders" }
        assertEquals(12, sharma.totalBoxes)
        assertEquals(5, sharma.totalBags)
    }

    @Test
    fun rememberedPartiesAndTransportersSurviveEmptyEntriesAndDeduplicate() {
        val savedParties = listOf(
            SavedParty.create("Sharma Traders", phone = "9876543210", city = "Surat", lastUsedMillis = 1000L),
            SavedParty.create("Agarwal Textiles", city = "Jaipur", lastUsedMillis = 2000L)
        )
        val savedTransporters = listOf(
            SavedTransporter.create("VRL Transport", lastUsedMillis = 1500L),
            SavedTransporter.create("Patel Roadways", lastUsedMillis = 2500L)
        )

        // Even with zero active entries, remembered directory names remain available
        val mergedPartiesEmpty = KhataRepository.mergeRememberedParties(savedParties, emptyList())
        assertEquals(2, mergedPartiesEmpty.size)
        assertEquals("Agarwal Textiles", mergedPartiesEmpty[0].displayName)

        val mergedTransportersEmpty = KhataRepository.mergeRememberedTransporters(savedTransporters, emptyList())
        assertEquals(2, mergedTransportersEmpty.size)
        assertEquals("Patel Roadways", mergedTransportersEmpty[0].displayName)

        // Case-insensitive merge from entries updates recency without duplicating
        val entry = StockEntry(
            id = 1,
            customerName = "sharma traders ",
            customerPhone = "9876543210",
            customerCity = "Surat",
            transportName = "vrl transport",
            movementType = MovementType.OUT.code,
            boxCount = 5,
            bagCount = 2,
            timestampMillis = 5000L
        )
        val mergedParties = KhataRepository.mergeRememberedParties(savedParties, listOf(entry))
        assertEquals(2, mergedParties.size)
        assertEquals("Sharma Traders", mergedParties[0].displayName)

        val mergedTransporters = KhataRepository.mergeRememberedTransporters(savedTransporters, listOf(entry))
        assertEquals(2, mergedTransporters.size)
        assertEquals("VRL Transport", mergedTransporters[0].displayName)
    }

    @Test
    fun autocompleteSearchPrioritizesPrefixMatchesForPartiesAndTransporters() {
        val parties = listOf(
            SavedParty.create("New Sharma Sons", city = "Delhi", lastUsedMillis = 3000L),
            SavedParty.create("Sharma Traders", city = "Surat", lastUsedMillis = 2000L),
            SavedParty.create("Patel Hardware", city = "Ahmedabad", lastUsedMillis = 1000L)
        )
        val partyMatches = KhataRepository.searchParties(parties, "sha")
        assertEquals(2, partyMatches.size)
        assertEquals("Sharma Traders", partyMatches[0].displayName)
        assertEquals("New Sharma Sons", partyMatches[1].displayName)

        val exactExcluded = KhataRepository.searchParties(parties, "Sharma Traders", excludeExactMatch = true)
        assertEquals(0, exactExcluded.size)

        val transporters = listOf(
            SavedTransporter.create("Shree VRL Logistics", lastUsedMillis = 3000L),
            SavedTransporter.create("VRL Transport", lastUsedMillis = 2000L),
            SavedTransporter.create("TCI Freight", lastUsedMillis = 1000L)
        )
        val transportMatches = KhataRepository.searchTransporters(transporters, "vrl")
        assertEquals(2, transportMatches.size)
        assertEquals("VRL Transport", transportMatches[0].displayName)
        assertEquals("Shree VRL Logistics", transportMatches[1].displayName)

        val exactTransportExcluded = KhataRepository.searchTransporters(
            transporters,
            "VRL Transport",
            excludeExactMatch = true
        )
        assertEquals(0, exactTransportExcluded.size)
    }

    @Test
    fun resetPeriodSummariesSeparateDailyWeeklyMonthlyAndYearlyEntries() {
        // Thursday, 17 Dec 2026 at 15:00
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 17, 15, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val entries = listOf(
            // Today (Thu 17 Dec 2026) -> matches DAILY, WEEKLY, MONTHLY, YEARLY
            StockEntry(id = 1, customerName = "Party A", boxCount = 5, bagCount = 2, timestampMillis = millisFor(2026, Calendar.DECEMBER, 17)),
            // Earlier this week (Mon 14 Dec 2026) -> matches WEEKLY, MONTHLY, YEARLY
            StockEntry(id = 2, customerName = "Party B", boxCount = 3, bagCount = 4, timestampMillis = millisFor(2026, Calendar.DECEMBER, 14)),
            // Earlier this month (Wed 2 Dec 2026) -> matches MONTHLY, YEARLY
            StockEntry(id = 3, customerName = "Party C", boxCount = 10, bagCount = 1, timestampMillis = millisFor(2026, Calendar.DECEMBER, 2)),
            // Earlier this year (10 Oct 2026) -> matches YEARLY only
            StockEntry(id = 4, customerName = "Party D", boxCount = 8, bagCount = 6, timestampMillis = millisFor(2026, Calendar.OCTOBER, 10)),
            // Previous year (25 Dec 2025) -> matches none
            StockEntry(id = 5, customerName = "Party E", boxCount = 20, bagCount = 10, timestampMillis = millisFor(2025, Calendar.DECEMBER, 25))
        )

        val summaries = KhataRepository.computeResetPeriodSummaries(entries, now)
        val daily = summaries.first { it.period == ResetPeriod.DAILY }
        val weekly = summaries.first { it.period == ResetPeriod.WEEKLY }
        val monthly = summaries.first { it.period == ResetPeriod.MONTHLY }
        val yearly = summaries.first { it.period == ResetPeriod.YEARLY }

        assertEquals(1, daily.entryCount)
        assertEquals(5, daily.totalBoxes)
        assertEquals(2, daily.totalBags)

        assertEquals(2, weekly.entryCount)
        assertEquals(8, weekly.totalBoxes)
        assertEquals(6, weekly.totalBags)

        assertEquals(3, monthly.entryCount)
        assertEquals(18, monthly.totalBoxes)
        assertEquals(7, monthly.totalBags)

        assertEquals(4, yearly.entryCount)
        assertEquals(26, yearly.totalBoxes)
        assertEquals(13, yearly.totalBags)
    }

    @Test
    fun deviceBindingHashIsDeterministicAndChangesWithDeviceOrCert() {
        val hash1 = com.example.security.DeviceSecurityGuard.computeDeviceBindingHash("DEV123", "CERT_A")
        val hash2 = com.example.security.DeviceSecurityGuard.computeDeviceBindingHash("DEV123", "CERT_A")
        val hashDifferentDevice = com.example.security.DeviceSecurityGuard.computeDeviceBindingHash("DEV999", "CERT_A")
        val hashDifferentCert = com.example.security.DeviceSecurityGuard.computeDeviceBindingHash("DEV123", "CERT_B")

        assertEquals(64, hash1.length)
        assertEquals(hash1, hash2)
        org.junit.Assert.assertNotEquals(hash1, hashDifferentDevice)
        org.junit.Assert.assertNotEquals(hash1, hashDifferentCert)
        assertEquals("Subhashalase7@gmail.com", com.example.security.DeviceSecurityGuard.OWNER_EMAIL)
    }

    @Test
    fun transportsOnlyEntriesSkipBlankPartySummariesAndCountTransportersCleanly() {
        assertEquals(KhataEntryMode.TRANSPORTS_ONLY, KhataEntryMode.fromCode("TRANSPORTS_ONLY"))
        assertEquals(KhataEntryMode.TRANSPORTS_WITH_PARTIES, KhataEntryMode.fromCode(null))

        val entries = listOf(
            StockEntry(
                id = 1,
                customerName = "",
                transportName = "VRL Transport",
                movementType = MovementType.OUT.code,
                boxCount = 15,
                bagCount = 7,
                timestampMillis = millisFor(2026, Calendar.DECEMBER, 5)
            ),
            StockEntry(
                id = 2,
                customerName = "Sharma Traders",
                transportName = "VRL Transport",
                movementType = MovementType.IN.code,
                boxCount = 5,
                bagCount = 3,
                timestampMillis = millisFor(2026, Calendar.DECEMBER, 6)
            )
        )

        val parties = KhataRepository.computePartySummaries(entries)
        assertEquals(1, parties.size)
        assertEquals("Sharma Traders", parties[0].customerName)

        val transporters = KhataRepository.computeTransporterSummaries(entries)
        assertEquals(1, transporters.size)
        assertEquals(20, transporters[0].totalBoxes)
        assertEquals(10, transporters[0].totalBags)
        assertEquals(1, transporters[0].partyCount)

        val breakdown = KhataRepository.computePartiesForTransporterMonth(
            entries,
            "VRL Transport",
            YearMonthKey(2026, Calendar.DECEMBER)
        )
        assertEquals(1, breakdown.size)
        assertEquals("Sharma Traders", breakdown[0].partyName)
    }

    @Test
    fun llmImporterParsesChatGptAndGeminiMarkdownSectionsCleanly() {
        val llmReply = """
            Sure, here is the organized list of your transporters and billing parties:
            
            ### Transports
            1. **VRL Transport** [1]
            2. *Patel Roadways* - Ahmedabad
            - TCI Freight
            
            ### Billing Parties
            1. **Sharma Traders** (Surat, 9876543210)
            2. Agarwal Textiles, Jaipur
            - Mehta Hardware [2]
            
            Let me know if you would like this exported as a CSV!
        """.trimIndent()

        val result = DirectoryLlmImporter.parseText(llmReply, fileExtension = "md")
        assertEquals(listOf("VRL Transport", "Patel Roadways", "TCI Freight"), result.transportNames)
        assertEquals(3, result.parties.size)
        assertEquals("Sharma Traders", result.parties[0].displayName)
        assertEquals("Surat", result.parties[0].city)
        assertEquals("9876543210", result.parties[0].phone)
        assertEquals("Agarwal Textiles", result.parties[1].displayName)
        assertEquals("Jaipur", result.parties[1].city)
        assertEquals("Mehta Hardware", result.parties[2].displayName)
    }

    @Test
    fun llmImporterParsesJsonAndJsonlAcrossAllKeys() {
        val jsonPayload = """
            Here is your data in JSON:
            ```json
            {
              "transports": ["Gati Logistics", "Safexpress Cargo"],
              "billing_parties": [
                {"name": "Jain Brothers", "city": "Indore", "phone": "9988776655"},
                {"name": "Kisan Agro", "city": "Nashik"}
              ]
            }
            ```
        """.trimIndent()

        val jsonRes = DirectoryLlmImporter.parseText(jsonPayload, fileExtension = "json")
        assertEquals("JSON", jsonRes.detectedFormat)
        assertEquals(listOf("Gati Logistics", "Safexpress Cargo"), jsonRes.transportNames)
        assertEquals(2, jsonRes.parties.size)
        assertEquals("Indore", jsonRes.parties[0].city)
        assertEquals("9988776655", jsonRes.parties[0].phone)

        val jsonlPayload = """
            {"transport_name": "Blue Dart Express"}
            {"customer_name": "Om Sai Garments", "city": "Mumbai"}
        """.trimIndent()
        val jsonlRes = DirectoryLlmImporter.parseText(jsonlPayload, fileExtension = "jsonl")
        assertEquals(listOf("Blue Dart Express"), jsonlRes.transportNames)
        assertEquals(listOf("Om Sai Garments"), jsonlRes.parties.map { it.displayName })
    }

    @Test
    fun llmImporterParsesCsvMarkdownTablesAndTargetOverrides() {
        val table = """
            | Transport Name | Billing Party | City | Phone |
            |---|---|---|---|
            | Navata Transport | Sri Sai Traders | Vijayawada | 9123456780 |
            | KPN Parcel | Lakshmi Textiles | Coimbatore | 9001122334 |
        """.trimIndent()

        val autoRes = DirectoryLlmImporter.parseText(table, fileExtension = "md")
        assertEquals(listOf("Navata Transport", "KPN Parcel"), autoRes.transportNames)
        assertEquals(2, autoRes.parties.size)
        assertEquals("Vijayawada", autoRes.parties[0].city)

        val csv = """
            Alpha Freight
            Beta Carriers
            Gamma Roadways
        """.trimIndent()
        val forcedTransports = DirectoryLlmImporter.parseText(
            csv,
            fileExtension = "csv",
            target = DirectoryImportTarget.TRANSPORTS_ONLY
        )
        assertEquals(listOf("Alpha Freight", "Beta Carriers", "Gamma Roadways"), forcedTransports.transportNames)
        assertTrue(forcedTransports.parties.isEmpty())
    }

    @Test
    fun llmImporterParsesYamlXmlHtmlAndRtfFormats() {
        val yaml = """
            transports:
              - Associated Road Carriers
            parties:
              - name: Bharat Emporium
                city: Kanpur
                phone: 9811223344
        """.trimIndent()
        val yamlRes = DirectoryLlmImporter.parseText(yaml, fileExtension = "yaml")
        assertEquals(listOf("Associated Road Carriers"), yamlRes.transportNames)
        assertEquals("Bharat Emporium", yamlRes.parties.single().displayName)
        assertEquals("Kanpur", yamlRes.parties.single().city)

        val xml = """
            <directory>
              <transporters><transporter>DTDC Cargo</transporter></transporters>
              <parties><party name="Royal Kirana" city="Pune" phone="9822001100"/></parties>
            </directory>
        """.trimIndent()
        val xmlRes = DirectoryLlmImporter.parseText(xml, fileExtension = "xml")
        assertEquals(listOf("DTDC Cargo"), xmlRes.transportNames)
        assertEquals("Royal Kirana", xmlRes.parties.single().displayName)

        val html = """
            <html><body>
            <h2>Transports</h2><ul><li>Om Logistics</li></ul>
            <h2>Billing Parties</h2><ul><li>Gupta Enterprises</li></ul>
            </body></html>
        """.trimIndent()
        val htmlRes = DirectoryLlmImporter.parseText(html, fileExtension = "html")
        assertEquals(listOf("Om Logistics"), htmlRes.transportNames)
        assertEquals(listOf("Gupta Enterprises"), htmlRes.parties.map { it.displayName })

        val rtf = "{\\rtf1\\ansi Transports:\\par - Mahavir Transport\\par Billing Parties:\\par - Verma Traders\\par}"
        val rtfRes = DirectoryLlmImporter.parseText(rtf, fileExtension = "rtf")
        assertEquals(listOf("Mahavir Transport"), rtfRes.transportNames)
        assertEquals(listOf("Verma Traders"), rtfRes.parties.map { it.displayName })
    }

    @Test
    fun formatAppOptionsReflectIndividualAndAllDataSelections() {
        val empty = FormatAppOptions()
        assertEquals(false, empty.hasSelection)
        assertEquals(false, empty.isAllSelected)

        val partiesOnly = FormatAppOptions(formatBillingParties = true)
        assertTrue(partiesOnly.hasSelection)
        assertEquals(false, partiesOnly.isAllSelected)

        val all = FormatAppOptions.allData()
        assertTrue(all.hasSelection)
        assertTrue(all.isAllSelected)
        assertTrue(all.formatBillingParties)
        assertTrue(all.formatTransports)
        assertTrue(all.formatStockEntries)
        assertTrue(all.formatBusinessSettings)
    }
}
