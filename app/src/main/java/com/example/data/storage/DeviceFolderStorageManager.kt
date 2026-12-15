package com.example.data.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.example.data.model.BusinessProfile
import com.example.data.model.MovementType
import com.example.data.model.PartyMonthlySummary
import com.example.data.model.PartySummary
import com.example.data.model.StockEntry
import com.example.data.model.TransporterMonthlySummary
import com.example.data.model.YearMonthKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupPayload(
    val entries: List<StockEntry>,
    val storeName: String?,
    val businessType: String?,
    val city: String?,
    val boxLabel: String?,
    val bagLabel: String?
)

data class FolderSyncResult(
    val success: Boolean,
    val message: String,
    val syncedMillis: Long = 0L
)

class DeviceFolderStorageManager(private val context: Context) {

    companion object {
        const val LEDGER_CSV_FILE = "BoxBagKhata_Ledger.csv"
        const val PARTY_SUMMARY_CSV_FILE = "BoxBagKhata_PartySummary.csv"
        const val TRANSPORT_MONTHLY_CSV_FILE = "BoxBagKhata_TransportMonthly.csv"
        const val BACKUP_JSON_FILE = "BoxBagKhata_Backup.json"
        private const val MIME_CSV = "text/csv"
        private const val MIME_JSON = "application/json"
    }

    fun takePersistableFolderPermission(treeUri: Uri): Boolean {
        return try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun hasPersistedPermission(treeUriString: String): Boolean {
        if (treeUriString.isBlank()) return false
        val target = Uri.parse(treeUriString)
        return context.contentResolver.persistedUriPermissions.any { perm ->
            perm.uri == target && perm.isReadPermission && perm.isWritePermission
        }
    }

    fun formatTreeUriDisplayName(treeUri: Uri): String {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            when {
                docId.startsWith("primary:") -> {
                    val subPath = docId.removePrefix("primary:").trim('/')
                    if (subPath.isBlank()) "Internal Storage" else "Internal Storage / $subPath"
                }
                docId.contains(":") -> {
                    val parts = docId.split(":", limit = 2)
                    val volume = parts[0]
                    val subPath = parts.getOrElse(1) { "" }.trim('/')
                    if (subPath.isBlank()) "External Storage ($volume)" else "External ($volume) / $subPath"
                }
                else -> docId
            }
        } catch (_: Exception) {
            treeUri.lastPathSegment ?: "Selected Device Folder"
        }
    }

    suspend fun syncAllFilesToFolder(
        treeUri: Uri,
        entries: List<StockEntry>,
        parties: List<PartySummary>,
        profile: BusinessProfile
    ): FolderSyncResult = withContext(Dispatchers.IO) {
        try {
            val csvContent = buildLedgerCsv(entries, profile)
            val partyCsvContent = buildPartySummaryCsv(parties, profile)
            val transportMonthlyCsv = buildTransporterMonthlyCsv(entries, profile)
            val jsonContent = buildBackupJson(entries, profile)

            writeTextToTreeFolder(treeUri, LEDGER_CSV_FILE, MIME_CSV, csvContent)
            writeTextToTreeFolder(treeUri, PARTY_SUMMARY_CSV_FILE, MIME_CSV, partyCsvContent)
            writeTextToTreeFolder(treeUri, TRANSPORT_MONTHLY_CSV_FILE, MIME_CSV, transportMonthlyCsv)
            writeTextToTreeFolder(treeUri, BACKUP_JSON_FILE, MIME_JSON, jsonContent)

            val now = System.currentTimeMillis()
            FolderSyncResult(
                success = true,
                message = "Saved ledger, party & monthly transport CSVs + JSON backup (${entries.size} entries)",
                syncedMillis = now
            )
        } catch (e: Exception) {
            FolderSyncResult(
                success = false,
                message = e.localizedMessage ?: "Unable to write to selected folder. Please re-select folder."
            )
        }
    }

    suspend fun exportLedgerCsvToUri(
        targetUri: Uri,
        entries: List<StockEntry>,
        profile: BusinessProfile
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val csv = buildLedgerCsv(entries, profile)
            context.contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
                out.write(csv.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("Could not open selected file for writing")
            entries.size
        }
    }

    suspend fun exportBackupJsonToUri(
        targetUri: Uri,
        entries: List<StockEntry>,
        profile: BusinessProfile
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val json = buildBackupJson(entries, profile)
            context.contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("Could not open selected file for writing")
            entries.size
        }
    }

    suspend fun importBackupFromUri(sourceUri: Uri): Result<BackupPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            } ?: error("Could not read selected backup file")
            parseBackupJson(raw)
        }
    }

    suspend fun restoreFromLinkedFolder(treeUri: Uri): Result<BackupPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val existingUri = findChildDocumentUri(treeUri, BACKUP_JSON_FILE)
                ?: error("No $BACKUP_JSON_FILE found in linked folder")
            val raw = context.contentResolver.openInputStream(existingUri)?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            } ?: error("Could not open backup file")
            parseBackupJson(raw)
        }
    }

    private fun writeTextToTreeFolder(
        treeUri: Uri,
        fileName: String,
        mimeType: String,
        content: String
    ) {
        val resolver = context.contentResolver
        val existingUri = findChildDocumentUri(treeUri, fileName)
        val targetUri = existingUri ?: run {
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            DocumentsContract.createDocument(resolver, parentDocUri, mimeType, fileName)
                ?: error("Could not create $fileName in selected folder")
        }

        resolver.openOutputStream(targetUri, "wt")?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
            out.flush()
        } ?: error("Could not write to $fileName")
    }

    private fun findChildDocumentUri(treeUri: Uri, fileName: String): Uri? {
        val resolver = context.contentResolver
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME
        )
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (cursor.moveToNext()) {
                val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                if (name != null && name.equals(fileName, ignoreCase = true)) {
                    val docId = cursor.getString(idIdx)
                    return DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                }
            }
        }
        return null
    }

    fun buildLedgerCsv(entries: List<StockEntry>, profile: BusinessProfile): String {
        val dateFmt = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault())
        val timeFmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
        val sb = StringBuilder()
        // UTF-8 BOM so Microsoft Excel / WPS opens seamlessly
        sb.append('\uFEFF')
        sb.appendLine(
            listOf(
                "Date",
                "Time",
                "Type",
                "Customer / Party Name",
                "Phone",
                "City",
                profile.boxLabel,
                profile.bagLabel,
                "Total Qty",
                "Vehicle No",
                "LR / Bilty No",
                "Transport Name",
                "Notes"
            ).joinToString(",") { csvEscape(it) }
        )

        entries.forEach { entry ->
            val date = Date(entry.timestampMillis)
            sb.appendLine(
                listOf(
                    dateFmt.format(date),
                    timeFmt.format(date),
                    entry.movementType,
                    entry.customerName,
                    entry.customerPhone,
                    entry.customerCity,
                    entry.boxCount.toString(),
                    entry.bagCount.toString(),
                    entry.totalUnits.toString(),
                    entry.vehicleNumber,
                    entry.lrNumber,
                    entry.transportName,
                    entry.notes
                ).joinToString(",") { csvEscape(it) }
            )
        }
        return sb.toString()
    }

    fun buildPartySummaryCsv(parties: List<PartySummary>, profile: BusinessProfile): String {
        val dateFmt = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault())
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.appendLine(
            listOf(
                "Customer / Party Name",
                "Phone",
                "City",
                "${profile.boxLabel} Given (OUT)",
                "${profile.bagLabel} Given (OUT)",
                "Total Given",
                "${profile.boxLabel} Received (IN)",
                "${profile.bagLabel} Received (IN)",
                "Total Received",
                "Total Entries",
                "Last Activity"
            ).joinToString(",") { csvEscape(it) }
        )

        parties.forEach { party ->
            sb.appendLine(
                listOf(
                    party.customerName,
                    party.customerPhone,
                    party.customerCity,
                    party.boxesOut.toString(),
                    party.bagsOut.toString(),
                    party.totalOutUnits.toString(),
                    party.boxesIn.toString(),
                    party.bagsIn.toString(),
                    party.totalInUnits.toString(),
                    party.entryCount.toString(),
                    dateFmt.format(Date(party.lastActivityMillis))
                ).joinToString(",") { csvEscape(it) }
            )
        }
        return sb.toString()
    }

    fun buildTransporterMonthlyCsv(entries: List<StockEntry>, profile: BusinessProfile): String {
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.appendLine(
            listOf(
                "Month",
                "Transporter Name",
                "${profile.boxLabel} Dispatched (OUT)",
                "${profile.bagLabel} Dispatched (OUT)",
                "${profile.boxLabel} Received (IN)",
                "${profile.bagLabel} Received (IN)",
                "Total ${profile.boxLabel}",
                "Total ${profile.bagLabel}",
                "Total Units",
                "Total Slips",
                "Billing Parties"
            ).joinToString(",") { csvEscape(it) }
        )

        entries
            .filter { it.transportName.isNotBlank() }
            .groupBy { YearMonthKey.fromMillis(it.timestampMillis) to it.transportName.trim().lowercase() }
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<Pair<YearMonthKey, String>, List<StockEntry>>> { it.key.first }
                    .thenBy { it.key.second }
            )
            .forEach { (key, group) ->
                val displayTransport = group.maxByOrNull { it.timestampMillis }?.transportName?.trim() ?: key.second
                var bOut = 0
                var bagOut = 0
                var bIn = 0
                var bagIn = 0
                group.forEach { e ->
                    if (e.type == MovementType.OUT) {
                        bOut += e.boxCount
                        bagOut += e.bagCount
                    } else {
                        bIn += e.boxCount
                        bagIn += e.bagCount
                    }
                }
                val partyNames = group.map { it.customerName.trim() }.distinct().joinToString("; ")
                sb.appendLine(
                    listOf(
                        key.first.formatFullLabel(),
                        displayTransport,
                        bOut.toString(),
                        bagOut.toString(),
                        bIn.toString(),
                        bagIn.toString(),
                        (bOut + bIn).toString(),
                        (bagOut + bagIn).toString(),
                        (bOut + bIn + bagOut + bagIn).toString(),
                        group.size.toString(),
                        partyNames
                    ).joinToString(",") { csvEscape(it) }
                )
            }
        return sb.toString()
    }

    fun buildBackupJson(entries: List<StockEntry>, profile: BusinessProfile): String {
        val root = JSONObject().apply {
            put("app", "BoxBag Khata")
            put("version", 1)
            put("exportedAtMillis", System.currentTimeMillis())
            put(
                "profile",
                JSONObject().apply {
                    put("storeName", profile.storeName)
                    put("businessType", profile.businessType)
                    put("city", profile.city)
                    put("boxLabel", profile.boxLabel)
                    put("bagLabel", profile.bagLabel)
                }
            )
            val arr = JSONArray()
            entries.forEach { entry ->
                arr.put(
                    JSONObject().apply {
                        put("customerName", entry.customerName)
                        put("customerPhone", entry.customerPhone)
                        put("customerCity", entry.customerCity)
                        put("movementType", entry.movementType)
                        put("boxCount", entry.boxCount)
                        put("bagCount", entry.bagCount)
                        put("vehicleNumber", entry.vehicleNumber)
                        put("lrNumber", entry.lrNumber)
                        put("transportName", entry.transportName)
                        put("notes", entry.notes)
                        put("timestampMillis", entry.timestampMillis)
                    }
                )
            }
            put("entries", arr)
        }
        return root.toString(2)
    }

    private fun parseBackupJson(raw: String): BackupPayload {
        val root = JSONObject(raw)
        val profileObj = root.optJSONObject("profile")
        val arr = root.optJSONArray("entries") ?: error("Invalid backup file: missing entries")
        val list = mutableListOf<StockEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val customer = obj.optString("customerName").trim()
            if (customer.isEmpty()) continue
            list.add(
                StockEntry(
                    id = 0L,
                    customerName = customer,
                    customerPhone = obj.optString("customerPhone", ""),
                    customerCity = obj.optString("customerCity", ""),
                    movementType = MovementType.fromCode(obj.optString("movementType", "IN")).code,
                    boxCount = obj.optInt("boxCount", 0).coerceAtLeast(0),
                    bagCount = obj.optInt("bagCount", 0).coerceAtLeast(0),
                    vehicleNumber = obj.optString("vehicleNumber", ""),
                    lrNumber = obj.optString("lrNumber", ""),
                    transportName = obj.optString("transportName", ""),
                    notes = obj.optString("notes", ""),
                    timestampMillis = obj.optLong("timestampMillis", System.currentTimeMillis())
                )
            )
        }
        return BackupPayload(
            entries = list,
            storeName = profileObj?.optString("storeName")?.takeIf { it.isNotBlank() },
            businessType = profileObj?.optString("businessType")?.takeIf { it.isNotBlank() },
            city = profileObj?.optString("city"),
            boxLabel = profileObj?.optString("boxLabel")?.takeIf { it.isNotBlank() },
            bagLabel = profileObj?.optString("bagLabel")?.takeIf { it.isNotBlank() }
        )
    }

    fun buildShareSlipText(entry: StockEntry, profile: BusinessProfile): String {
        val fmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        val direction = if (entry.type == MovementType.IN) "STOCK IN (Received)" else "STOCK OUT (Dispatched)"
        return buildString {
            appendLine("=== ${profile.storeName} ===")
            if (profile.city.isNotBlank()) appendLine(profile.city)
            appendLine("Transport Slip: $direction")
            appendLine("Date: ${fmt.format(Date(entry.timestampMillis))}")
            appendLine("--------------------------------")
            appendLine("Party: ${entry.customerName}")
            if (entry.customerPhone.isNotBlank()) appendLine("Phone: ${entry.customerPhone}")
            if (entry.customerCity.isNotBlank()) appendLine("City: ${entry.customerCity}")
            appendLine("${profile.boxLabel}: ${entry.boxCount}")
            appendLine("${profile.bagLabel}: ${entry.bagCount}")
            appendLine("Total Qty: ${entry.totalUnits}")
            if (entry.vehicleNumber.isNotBlank()) appendLine("Vehicle No: ${entry.vehicleNumber}")
            if (entry.lrNumber.isNotBlank()) appendLine("LR / Bilty No: ${entry.lrNumber}")
            if (entry.transportName.isNotBlank()) appendLine("Transport: ${entry.transportName}")
            if (entry.notes.isNotBlank()) appendLine("Remarks: ${entry.notes}")
            appendLine("--------------------------------")
            append("Recorded via BoxBag Khata (Offline)")
        }
    }

    fun buildPartyMonthlyReportText(
        partyName: String,
        summary: PartyMonthlySummary,
        monthEntries: List<StockEntry>,
        profile: BusinessProfile
    ): String {
        val dayFmt = SimpleDateFormat("dd MMM", Locale.getDefault())
        val outEntries = monthEntries.filter { it.type == MovementType.OUT }.sortedBy { it.timestampMillis }
        return buildString {
            appendLine("=== ${profile.storeName} ===")
            if (profile.city.isNotBlank()) appendLine(profile.city)
            appendLine("Monthly Party Statement: ${summary.yearMonth.formatFullLabel()}")
            appendLine("Party: $partyName")
            appendLine("--------------------------------")
            appendLine("GIVEN (Stock OUT) in ${summary.yearMonth.formatLabel()}:")
            appendLine("  ${profile.boxLabel} Given: ${summary.boxesOut}")
            appendLine("  ${profile.bagLabel} Given: ${summary.bagsOut}")
            appendLine("  Total Given: ${summary.totalGivenUnits} (${summary.outEntryCount} slips)")
            if (summary.inEntryCount > 0) {
                appendLine("RECEIVED (Stock IN): ${summary.boxesIn} ${profile.boxLabel}, ${summary.bagsIn} ${profile.bagLabel}")
            }
            if (outEntries.isNotEmpty()) {
                appendLine("--------------------------------")
                appendLine("Date-wise Dispatches (OUT):")
                outEntries.forEach { e ->
                    val lrPart = if (e.lrNumber.isNotBlank()) " [LR ${e.lrNumber}]" else ""
                    appendLine("• ${dayFmt.format(Date(e.timestampMillis))}: ${e.boxCount} ${profile.boxLabel}, ${e.bagCount} ${profile.bagLabel}$lrPart")
                }
            }
            appendLine("--------------------------------")
            append("Generated via BoxBag Khata (Offline)")
        }
    }

    fun buildTransporterMonthlyReportText(
        transportName: String,
        summary: TransporterMonthlySummary,
        monthEntries: List<StockEntry>,
        profile: BusinessProfile
    ): String {
        val dayFmt = SimpleDateFormat("dd MMM", Locale.getDefault())
        val sorted = monthEntries.sortedBy { it.timestampMillis }
        return buildString {
            appendLine("=== ${profile.storeName} ===")
            if (profile.city.isNotBlank()) appendLine(profile.city)
            appendLine("Monthly Transport Total: ${summary.yearMonth.formatFullLabel()}")
            appendLine("Transporter: $transportName")
            appendLine("--------------------------------")
            appendLine("DISPATCHED (OUT): ${summary.boxesOut} ${profile.boxLabel}, ${summary.bagsOut} ${profile.bagLabel} (${summary.outEntryCount} slips)")
            if (summary.inEntryCount > 0) {
                appendLine("RECEIVED (IN): ${summary.boxesIn} ${profile.boxLabel}, ${summary.bagsIn} ${profile.bagLabel} (${summary.inEntryCount} slips)")
            }
            appendLine("TOTAL FOR MONTH: ${summary.totalBoxes} ${profile.boxLabel}, ${summary.totalBags} ${profile.bagLabel} (${summary.totalUnits} total)")
            appendLine("Billing Parties Served: ${summary.partyCount}")
            if (sorted.isNotEmpty()) {
                appendLine("--------------------------------")
                appendLine("Party-wise / Date-wise Slips:")
                sorted.forEach { e ->
                    val lrPart = if (e.lrNumber.isNotBlank()) " [LR ${e.lrNumber}]" else ""
                    appendLine("• ${dayFmt.format(Date(e.timestampMillis))} (${e.movementType}) ${e.customerName}: ${e.boxCount} ${profile.boxLabel}, ${e.bagCount} ${profile.bagLabel}$lrPart")
                }
            }
            appendLine("--------------------------------")
            append("Generated via BoxBag Khata (Offline)")
        }
    }

    private fun csvEscape(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }
}
