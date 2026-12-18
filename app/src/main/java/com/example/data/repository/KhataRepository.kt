package com.example.data.repository

import android.net.Uri
import androidx.core.net.toUri
import com.example.data.local.DirectoryDao
import com.example.data.local.StockEntryDao
import com.example.data.model.BusinessProfile
import com.example.data.model.FormatAppOptions
import com.example.data.model.KhataEntryMode
import com.example.data.model.MovementType
import com.example.data.model.PartyMonthlySummary
import com.example.data.model.PartySummary
import com.example.data.model.ResetPeriod
import com.example.data.model.ResetPeriodSummary
import com.example.data.model.SavedParty
import com.example.data.model.SavedTransporter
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
    private val directoryDao: DirectoryDao,
    private val preferences: StorePreferences,
    private val storageManager: DeviceFolderStorageManager
) {
    val entriesFlow: Flow<List<StockEntry>> = dao.observeAllEntries()
    val savedPartiesFlow: Flow<List<SavedParty>> = directoryDao.observeAllParties()
    val savedTransportersFlow: Flow<List<SavedTransporter>> = directoryDao.observeAllTransporters()
    val profileFlow: Flow<BusinessProfile> = preferences.profileFlow

    suspend fun saveEntry(entry: StockEntry): FolderSyncResult? {
        dao.upsert(entry)
        rememberFromEntries(listOf(entry))
        return autoSyncIfConfigured()
    }

    suspend fun saveEntries(entries: List<StockEntry>): FolderSyncResult? {
        if (entries.isEmpty()) return null
        dao.insertAll(entries)
        rememberFromEntries(entries)
        return autoSyncIfConfigured()
    }

    private suspend fun rememberFromEntries(entries: List<StockEntry>) {
        val now = System.currentTimeMillis()
        entries.forEach { entry ->
            val partyName = entry.customerName.trim()
            if (partyName.isNotEmpty()) {
                val key = SavedParty.normalize(partyName)
                val existing = directoryDao.getPartyByKey(key)
                directoryDao.upsertParty(
                    SavedParty(
                        normalizedKey = key,
                        displayName = partyName,
                        phone = entry.customerPhone.trim().ifBlank { existing?.phone ?: "" },
                        city = entry.customerCity.trim().ifBlank { existing?.city ?: "" },
                        lastUsedMillis = maxOf(entry.timestampMillis, now)
                    )
                )
            }
            val transportName = entry.transportName.trim()
            if (transportName.isNotEmpty()) {
                directoryDao.upsertTransporter(
                    SavedTransporter.create(
                        name = transportName,
                        lastUsedMillis = maxOf(entry.timestampMillis, now)
                    )
                )
            }
        }
    }

    suspend fun deleteEntry(entry: StockEntry): FolderSyncResult? {
        dao.delete(entry)
        return autoSyncIfConfigured()
    }

    suspend fun resetByPeriod(period: ResetPeriod): Pair<Int, FolderSyncResult?> {
        val cutoffMillis = period.startTimestampMillis()
        val deletedCount = dao.deleteFromTimestamp(cutoffMillis)
        val syncResult = if (deletedCount > 0) autoSyncIfConfigured() else null
        return deletedCount to syncResult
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

    suspend fun setEntryMode(mode: KhataEntryMode) {
        preferences.setEntryMode(mode)
    }

    suspend fun formatAppData(options: FormatAppOptions): FolderSyncResult? {
        if (!options.hasSelection) return null

        if (options.formatStockEntries) {
            dao.deleteAll()
        } else {
            if (options.formatBillingParties) {
                dao.clearPartyDetailsFromEntries()
            }
            if (options.formatTransports) {
                dao.clearTransportDetailsFromEntries()
            }
            if (options.formatBillingParties || options.formatTransports) {
                dao.deleteOrphanEntries()
            }
        }

        if (options.formatBillingParties) {
            directoryDao.deleteAllParties()
        }
        if (options.formatTransports) {
            directoryDao.deleteAllTransporters()
        }

        return if (options.formatBusinessSettings) {
            preferences.resetAllToDefaults()
            null
        } else {
            autoSyncIfConfigured()
        }
    }

    suspend fun importDirectoryNames(
        transportNames: List<String>,
        parties: List<SavedParty>
    ): Pair<Int, Int> {
        val now = System.currentTimeMillis()
        val existingTransporters = directoryDao.getAllTransportersOnce()
            .associateBy { it.normalizedKey }
        val existingParties = directoryDao.getAllPartiesOnce()
            .associateBy { it.normalizedKey }

        val newTransporters = transportNames
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { SavedTransporter.normalize(it) }
            .mapIndexed { idx, name ->
                val key = SavedTransporter.normalize(name)
                val existing = existingTransporters[key]
                SavedTransporter(
                    normalizedKey = key,
                    displayName = existing?.displayName ?: name,
                    lastUsedMillis = maxOf(existing?.lastUsedMillis ?: 0L, now - idx)
                )
            }
        val addedTransporterCount = newTransporters.count { it.normalizedKey !in existingTransporters }
        if (newTransporters.isNotEmpty()) {
            directoryDao.upsertTransporters(newTransporters)
        }

        val newParties = parties
            .mapNotNull { party ->
                val cleanName = party.displayName.trim()
                if (cleanName.isEmpty()) return@mapNotNull null
                val key = SavedParty.normalize(cleanName)
                val existing = existingParties[key]
                SavedParty(
                    normalizedKey = key,
                    displayName = existing?.displayName ?: cleanName,
                    phone = party.phone.trim().ifBlank { existing?.phone ?: "" },
                    city = party.city.trim().ifBlank { existing?.city ?: "" },
                    lastUsedMillis = maxOf(existing?.lastUsedMillis ?: 0L, now)
                )
            }
            .distinctBy { it.normalizedKey }
        val addedPartyCount = newParties.count { it.normalizedKey !in existingParties }
        if (newParties.isNotEmpty()) {
            directoryDao.upsertParties(newParties)
        }

        if (newTransporters.isNotEmpty() || newParties.isNotEmpty()) {
            autoSyncIfConfigured()
        }
        return addedTransporterCount to addedPartyCount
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
        val uri = profile.storageTreeUri.toUri()
        val entries = dao.getAllEntriesOnce()
        val parties = computePartySummaries(entries)
        val savedParties = directoryDao.getAllPartiesOnce()
        val savedTransporters = directoryDao.getAllTransportersOnce()
        val result = storageManager.syncAllFilesToFolder(
            treeUri = uri,
            entries = entries,
            parties = parties,
            savedParties = savedParties,
            savedTransporters = savedTransporters,
            profile = profile
        )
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
        val savedParties = directoryDao.getAllPartiesOnce()
        val savedTransporters = directoryDao.getAllTransportersOnce()
        return storageManager.exportBackupJsonToUri(targetUri, entries, savedParties, savedTransporters, profile)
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
        val uri = profile.storageTreeUri.toUri()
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
        if (payload.savedParties.isNotEmpty()) {
            directoryDao.upsertParties(payload.savedParties)
        }
        if (payload.savedTransporters.isNotEmpty()) {
            directoryDao.upsertTransporters(payload.savedTransporters)
        }
        rememberFromEntries(payload.entries)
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
                .filter { it.customerName.isNotBlank() }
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
                    val uniqueParties = group
                        .map { it.customerName.trim().lowercase() }
                        .filter { it.isNotEmpty() }
                        .distinct()
                        .size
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
                    val uniqueParties = group
                        .map { it.customerName.trim().lowercase() }
                        .filter { it.isNotEmpty() }
                        .distinct()
                        .size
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
                        it.customerName.isNotBlank() &&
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

        fun mergeRememberedParties(
            savedParties: List<SavedParty>,
            entries: List<StockEntry>
        ): List<SavedParty> {
            val map = LinkedHashMap<String, SavedParty>()
            savedParties.forEach { p ->
                if (p.displayName.isNotBlank()) {
                    map[p.normalizedKey] = p
                }
            }
            entries.forEach { e ->
                val name = e.customerName.trim()
                if (name.isNotEmpty()) {
                    val key = SavedParty.normalize(name)
                    val existing = map[key]
                    if (existing == null) {
                        map[key] = SavedParty.create(
                            name = name,
                            phone = e.customerPhone,
                            city = e.customerCity,
                            lastUsedMillis = e.timestampMillis
                        )
                    } else {
                        map[key] = existing.copy(
                            phone = existing.phone.ifBlank { e.customerPhone.trim() },
                            city = existing.city.ifBlank { e.customerCity.trim() },
                            lastUsedMillis = maxOf(existing.lastUsedMillis, e.timestampMillis)
                        )
                    }
                }
            }
            return map.values.sortedByDescending { it.lastUsedMillis }
        }

        fun mergeRememberedTransporters(
            savedTransporters: List<SavedTransporter>,
            entries: List<StockEntry>
        ): List<SavedTransporter> {
            val map = LinkedHashMap<String, SavedTransporter>()
            savedTransporters.forEach { t ->
                if (t.displayName.isNotBlank()) {
                    map[t.normalizedKey] = t
                }
            }
            entries.forEach { e ->
                val name = e.transportName.trim()
                if (name.isNotEmpty()) {
                    val key = SavedTransporter.normalize(name)
                    val existing = map[key]
                    if (existing == null) {
                        map[key] = SavedTransporter.create(name = name, lastUsedMillis = e.timestampMillis)
                    } else {
                        map[key] = existing.copy(
                            lastUsedMillis = maxOf(existing.lastUsedMillis, e.timestampMillis)
                        )
                    }
                }
            }
            return map.values.sortedByDescending { it.lastUsedMillis }
        }

        fun searchParties(
            parties: List<SavedParty>,
            query: String,
            limit: Int = 8,
            excludeExactMatch: Boolean = false
        ): List<SavedParty> {
            val q = query.trim().lowercase()
            if (q.isEmpty()) return parties.take(limit)
            val filtered = parties.filter { p ->
                val nameLower = p.displayName.lowercase()
                val matches = nameLower.contains(q) ||
                    p.city.lowercase().contains(q) ||
                    p.phone.lowercase().contains(q)
                val notExact = !excludeExactMatch || nameLower != q
                matches && notExact
            }
            val startsWith = filtered.filter { it.displayName.lowercase().startsWith(q) }
            val containsOnly = filtered.filterNot { it.displayName.lowercase().startsWith(q) }
            return (startsWith + containsOnly).take(limit)
        }

        fun searchTransporters(
            transporters: List<SavedTransporter>,
            query: String,
            limit: Int = 8,
            excludeExactMatch: Boolean = false
        ): List<SavedTransporter> {
            val q = query.trim().lowercase()
            if (q.isEmpty()) return transporters.take(limit)
            val filtered = transporters.filter { t ->
                val nameLower = t.displayName.lowercase()
                val matches = nameLower.contains(q)
                val notExact = !excludeExactMatch || nameLower != q
                matches && notExact
            }
            val startsWith = filtered.filter { it.displayName.lowercase().startsWith(q) }
            val containsOnly = filtered.filterNot { it.displayName.lowercase().startsWith(q) }
            return (startsWith + containsOnly).take(limit)
        }

        fun computeResetPeriodSummaries(
            entries: List<StockEntry>,
            nowMillis: Long = System.currentTimeMillis()
        ): List<ResetPeriodSummary> {
            return ResetPeriod.entries.map { period ->
                val cutoff = period.startTimestampMillis(nowMillis)
                var count = 0
                var boxes = 0
                var bags = 0
                entries.forEach { entry ->
                    if (entry.timestampMillis >= cutoff) {
                        count++
                        boxes += entry.boxCount
                        bags += entry.bagCount
                    }
                }
                ResetPeriodSummary(
                    period = period,
                    entryCount = count,
                    totalBoxes = boxes,
                    totalBags = bags
                )
            }
        }
    }
}
