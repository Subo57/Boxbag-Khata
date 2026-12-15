package com.example.data.repository

import android.net.Uri
import com.example.data.local.StockEntryDao
import com.example.data.model.BusinessProfile
import com.example.data.model.MovementType
import com.example.data.model.PartyMonthlySummary
import com.example.data.model.PartySummary
import com.example.data.model.StockEntry
import com.example.data.model.TransporterMonthlySummary
import com.example.data.model.TransporterPartyBreakdown
import com.example.data.model.TransporterSummary
import com.example.data.model.YearMonthKey
import com.example.data.preferences.StorePreferences
import com.example.data.storage.BackupPayload
import com.example.data.storage.DeviceFolderStorageManager
import com.example.data.storage.FolderSyncResult
import kotlinx.coroutines.flow.Flow

class KhataRepository(
    private val dao: StockEntryDao,
    private val preferences: StorePreferences,
    private val storageManager: DeviceFolderStorageManager
) {
    val entriesFlow: Flow<List<StockEntry>> = dao.observeAllEntries()
    val profileFlow: Flow<BusinessProfile> = preferences.profileFlow

    suspend fun saveEntry(entry: StockEntry): FolderSyncResult? {
        dao.upsert(entry)
        return autoSyncIfConfigured()
    }

    suspend fun saveEntries(entries: List<StockEntry>): FolderSyncResult? {
        if (entries.isEmpty()) return null
        dao.insertAll(entries)
        return autoSyncIfConfigured()
    }

    suspend fun deleteEntry(entry: StockEntry): FolderSyncResult? {
        dao.delete(entry)
        return autoSyncIfConfigured()
    }

    suspend fun updateBusinessProfile(
        storeName: String,
        businessType: String,
        city: String,
        boxLabel: String,
        bagLabel: String
    ): FolderSyncResult? {
        preferences.updateBusinessDetails(storeName, businessType, city, boxLabel, bagLabel)
        return autoSyncIfConfigured()
    }

    suspend fun linkStorageFolder(treeUri: Uri): FolderSyncResult {
        storageManager.takePersistableFolderPermission(treeUri)
        val displayName = storageManager.formatTreeUriDisplayName(treeUri)
        preferences.setStorageFolder(treeUri.toString(), displayName)
        return syncNowToLinkedFolder()
    }

    suspend fun unlinkStorageFolder() {
        preferences.clearStorageFolder()
    }

    suspend fun setAutoSync(enabled: Boolean) {
        preferences.setAutoSync(enabled)
    }

    fun hasValidFolderAccess(uriString: String): Boolean {
        return storageManager.hasPersistedPermission(uriString)
    }

    suspend fun syncNowToLinkedFolder(): FolderSyncResult {
        val profile = preferences.getProfileOnce()
        if (profile.storageTreeUri.isBlank()) {
            return FolderSyncResult(false, "No device storage folder selected yet")
        }
        val uri = Uri.parse(profile.storageTreeUri)
        val entries = dao.getAllEntriesOnce()
        val parties = computePartySummaries(entries)
        val result = storageManager.syncAllFilesToFolder(uri, entries, parties, profile)
        if (result.success) {
            preferences.updateLastSynced(result.syncedMillis)
        }
        return result
    }

    suspend fun exportCsvToFile(targetUri: Uri): Result<Int> {
        val profile = preferences.getProfileOnce()
        val entries = dao.getAllEntriesOnce()
        return storageManager.exportLedgerCsvToUri(targetUri, entries, profile)
    }

    suspend fun exportBackupJsonToFile(targetUri: Uri): Result<Int> {
        val profile = preferences.getProfileOnce()
        val entries = dao.getAllEntriesOnce()
        return storageManager.exportBackupJsonToUri(targetUri, entries, profile)
    }

    suspend fun restoreFromBackupUri(sourceUri: Uri, replaceExisting: Boolean): Result<Int> {
        return storageManager.importBackupFromUri(sourceUri).map { payload ->
            applyRestoredPayload(payload, replaceExisting)
        }
    }

    suspend fun restoreFromLinkedFolder(replaceExisting: Boolean): Result<Int> {
        val profile = preferences.getProfileOnce()
        if (profile.storageTreeUri.isBlank()) {
            return Result.failure(IllegalStateException("No storage folder is linked"))
        }
        val uri = Uri.parse(profile.storageTreeUri)
        return storageManager.restoreFromLinkedFolder(uri).map { payload ->
            applyRestoredPayload(payload, replaceExisting)
        }
    }

    fun buildShareSlip(entry: StockEntry, profile: BusinessProfile): String {
        return storageManager.buildShareSlipText(entry, profile)
    }

    fun buildPartyMonthlyReport(
        partyName: String,
        summary: PartyMonthlySummary,
        monthEntries: List<StockEntry>,
        profile: BusinessProfile
    ): String {
        return storageManager.buildPartyMonthlyReportText(partyName, summary, monthEntries, profile)
    }

    fun buildTransporterMonthlyReport(
        transportName: String,
        summary: TransporterMonthlySummary,
        monthEntries: List<StockEntry>,
        profile: BusinessProfile
    ): String {
        return storageManager.buildTransporterMonthlyReportText(transportName, summary, monthEntries, profile)
    }

    private suspend fun applyRestoredPayload(payload: BackupPayload, replaceExisting: Boolean): Int {
        if (replaceExisting) {
            dao.deleteAll()
        }
        dao.insertAll(payload.entries)
        if (payload.storeName != null || payload.boxLabel != null || payload.bagLabel != null) {
            val current = preferences.getProfileOnce()
            preferences.updateBusinessDetails(
                storeName = payload.storeName ?: current.storeName,
                businessType = payload.businessType ?: current.businessType,
                city = payload.city ?: current.city,
                boxLabel = payload.boxLabel ?: current.boxLabel,
                bagLabel = payload.bagLabel ?: current.bagLabel
            )
        }
        autoSyncIfConfigured()
        return payload.entries.size
    }

    private suspend fun autoSyncIfConfigured(): FolderSyncResult? {
        val profile = preferences.getProfileOnce()
        if (!profile.hasLinkedFolder || !profile.autoSyncToFolder) return null
        return syncNowToLinkedFolder()
    }

    companion object {
        fun computePartySummaries(entries: List<StockEntry>): List<PartySummary> {
            return entries
                .groupBy { it.customerName.trim().lowercase() }
                .values
                .map { group ->
                    val latest = group.maxByOrNull { it.timestampMillis } ?: group.first()
                    val phone = group.firstOrNull { it.customerPhone.isNotBlank() }?.customerPhone ?: ""
                    val city = group.firstOrNull { it.customerCity.isNotBlank() }?.customerCity ?: ""
                    var boxesIn = 0
                    var boxesOut = 0
                    var bagsIn = 0
                    var bagsOut = 0
                    group.forEach { e ->
                        if (e.type == MovementType.IN) {
                            boxesIn += e.boxCount
                            bagsIn += e.bagCount
                        } else {
                            boxesOut += e.boxCount
                            bagsOut += e.bagCount
                        }
                    }
                    PartySummary(
                        customerName = latest.customerName.trim(),
                        customerPhone = phone,
                        customerCity = city,
                        boxesIn = boxesIn,
                        boxesOut = boxesOut,
                        bagsIn = bagsIn,
                        bagsOut = bagsOut,
                        entryCount = group.size,
                        lastActivityMillis = latest.timestampMillis
                    )
                }
                .sortedByDescending { it.lastActivityMillis }
        }

        fun computePartyMonthlySummaries(
            entries: List<StockEntry>,
            customerName: String
        ): List<PartyMonthlySummary> {
            val normalized = customerName.trim().lowercase()
            return entries
                .filter { it.customerName.trim().lowercase() == normalized }
                .groupBy { YearMonthKey.fromMillis(it.timestampMillis) }
                .map { (ym, group) ->
                    var boxesOut = 0
                    var bagsOut = 0
                    var boxesIn = 0
                    var bagsIn = 0
                    var outCount = 0
                    var inCount = 0
                    group.forEach { e ->
                        if (e.type == MovementType.OUT) {
                            boxesOut += e.boxCount
                            bagsOut += e.bagCount
                            outCount++
                        } else {
                            boxesIn += e.boxCount
                            bagsIn += e.bagCount
                            inCount++
                        }
                    }
                    PartyMonthlySummary(
                        yearMonth = ym,
                        boxesOut = boxesOut,
                        bagsOut = bagsOut,
                        boxesIn = boxesIn,
                        bagsIn = bagsIn,
                        outEntryCount = outCount,
                        inEntryCount = inCount
                    )
                }
                .sortedByDescending { it.yearMonth }
        }

        fun computePartySummaryForMonth(
            entries: List<StockEntry>,
            yearMonth: YearMonthKey
        ): List<PartySummary> {
            val monthEntries = entries.filter { YearMonthKey.fromMillis(it.timestampMillis) == yearMonth }
            return computePartySummaries(monthEntries)
        }

        fun computeTransporterSummaries(entries: List<StockEntry>): List<TransporterSummary> {
            return entries
                .filter { it.transportName.isNotBlank() }
                .groupBy { it.transportName.trim().lowercase() }
                .values
                .map { group ->
                    val latest = group.maxByOrNull { it.timestampMillis } ?: group.first()
                    var boxesOut = 0
                    var bagsOut = 0
                    var boxesIn = 0
                    var bagsIn = 0
                    var outCount = 0
                    var inCount = 0
                    group.forEach { e ->
                        if (e.type == MovementType.OUT) {
                            boxesOut += e.boxCount
                            bagsOut += e.bagCount
                            outCount++
                        } else {
                            boxesIn += e.boxCount
                            bagsIn += e.bagCount
                            inCount++
                        }
                    }
                    val uniqueParties = group.map { it.customerName.trim().lowercase() }.distinct().size
                    TransporterSummary(
                        transportName = latest.transportName.trim(),
                        boxesOut = boxesOut,
                        bagsOut = bagsOut,
                        boxesIn = boxesIn,
                        bagsIn = bagsIn,
                        outEntryCount = outCount,
                        inEntryCount = inCount,
                        partyCount = uniqueParties,
                        lastActivityMillis = latest.timestampMillis
                    )
                }
                .sortedByDescending { it.lastActivityMillis }
        }

        fun computeTransporterSummaryForMonth(
            entries: List<StockEntry>,
            yearMonth: YearMonthKey
        ): List<TransporterSummary> {
            val monthEntries = entries.filter { YearMonthKey.fromMillis(it.timestampMillis) == yearMonth }
            return computeTransporterSummaries(monthEntries)
        }

        fun computeTransporterMonthlySummaries(
            entries: List<StockEntry>,
            transportName: String
        ): List<TransporterMonthlySummary> {
            val normalized = transportName.trim().lowercase()
            return entries
                .filter { it.transportName.trim().lowercase() == normalized }
                .groupBy { YearMonthKey.fromMillis(it.timestampMillis) }
                .map { (ym, group) ->
                    var boxesOut = 0
                    var bagsOut = 0
                    var boxesIn = 0
                    var bagsIn = 0
                    var outCount = 0
                    var inCount = 0
                    group.forEach { e ->
                        if (e.type == MovementType.OUT) {
                            boxesOut += e.boxCount
                            bagsOut += e.bagCount
                            outCount++
                        } else {
                            boxesIn += e.boxCount
                            bagsIn += e.bagCount
                            inCount++
                        }
                    }
                    val uniqueParties = group.map { it.customerName.trim().lowercase() }.distinct().size
                    TransporterMonthlySummary(
                        yearMonth = ym,
                        boxesOut = boxesOut,
                        bagsOut = bagsOut,
                        boxesIn = boxesIn,
                        bagsIn = bagsIn,
                        outEntryCount = outCount,
                        inEntryCount = inCount,
                        partyCount = uniqueParties
                    )
                }
                .sortedByDescending { it.yearMonth }
        }

        fun computePartiesForTransporterMonth(
            entries: List<StockEntry>,
            transportName: String,
            yearMonth: YearMonthKey
        ): List<TransporterPartyBreakdown> {
            val normalized = transportName.trim().lowercase()
            return entries
                .filter {
                    it.transportName.trim().lowercase() == normalized &&
                        YearMonthKey.fromMillis(it.timestampMillis) == yearMonth
                }
                .groupBy { it.customerName.trim().lowercase() }
                .values
                .map { group ->
                    val name = group.maxByOrNull { it.timestampMillis }?.customerName?.trim() ?: ""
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
                    TransporterPartyBreakdown(
                        partyName = name,
                        boxesOut = bOut,
                        bagsOut = bagOut,
                        boxesIn = bIn,
                        bagsIn = bagIn,
                        entryCount = group.size
                    )
                }
                .sortedByDescending { it.totalBoxes + it.totalBags }
        }
    }
}
