package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.model.BusinessProfile
import com.example.data.model.MovementType
import com.example.data.model.PartyMonthlySummary
import com.example.data.model.PartySummary
import com.example.data.model.StockEntry
import com.example.data.model.StoreTotals
import com.example.data.model.TransporterMonthlySummary
import com.example.data.model.TransporterSummary
import com.example.data.preferences.StorePreferences
import com.example.data.repository.KhataRepository
import com.example.data.storage.DeviceFolderStorageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

enum class MovementFilter(val label: String) {
    ALL("All"),
    IN("Stock IN"),
    OUT("Stock OUT")
}

enum class DateRangeFilter(val label: String) {
    ALL_TIME("All Time"),
    TODAY("Today"),
    LAST_7_DAYS("7 Days"),
    LAST_30_DAYS("30 Days")
}

data class KhataUiState(
    val entries: List<StockEntry> = emptyList(),
    val filteredEntries: List<StockEntry> = emptyList(),
    val parties: List<PartySummary> = emptyList(),
    val transporters: List<TransporterSummary> = emptyList(),
    val totals: StoreTotals = StoreTotals(),
    val profile: BusinessProfile = BusinessProfile(),
    val hasValidFolderPermission: Boolean = false,
    val searchQuery: String = "",
    val movementFilter: MovementFilter = MovementFilter.ALL,
    val dateRangeFilter: DateRangeFilter = DateRangeFilter.ALL_TIME,
    val isSyncing: Boolean = false,
    val statusMessage: String? = null
)

private data class FilterState(
    val searchQuery: String = "",
    val movementFilter: MovementFilter = MovementFilter.ALL,
    val dateRangeFilter: DateRangeFilter = DateRangeFilter.ALL_TIME
)

class KhataViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: KhataRepository = KhataRepository(
        dao = AppDatabase.getInstance(application).stockEntryDao(),
        preferences = StorePreferences(application),
        storageManager = DeviceFolderStorageManager(application)
    )

    private val filterFlow = MutableStateFlow(FilterState())
    private val syncingFlow = MutableStateFlow(false)
    private val statusMessageFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<KhataUiState> = combine(
        repository.entriesFlow,
        repository.profileFlow,
        filterFlow,
        syncingFlow,
        statusMessageFlow
    ) { entries, profile, filters, isSyncing, statusMsg ->
        val parties = KhataRepository.computePartySummaries(entries)
        val transporters = KhataRepository.computeTransporterSummaries(entries)
        val totals = computeStoreTotals(entries, parties.size)
        val filtered = applyFilters(entries, filters)
        val folderPermOk = if (profile.hasLinkedFolder) {
            repository.hasValidFolderAccess(profile.storageTreeUri)
        } else {
            false
        }
        KhataUiState(
            entries = entries,
            filteredEntries = filtered,
            parties = parties,
            transporters = transporters,
            totals = totals,
            profile = profile,
            hasValidFolderPermission = folderPermOk,
            searchQuery = filters.searchQuery,
            movementFilter = filters.movementFilter,
            dateRangeFilter = filters.dateRangeFilter,
            isSyncing = isSyncing,
            statusMessage = statusMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = KhataUiState()
    )

    fun setSearchQuery(query: String) {
        filterFlow.value = filterFlow.value.copy(searchQuery = query)
    }

    fun setMovementFilter(filter: MovementFilter) {
        filterFlow.value = filterFlow.value.copy(movementFilter = filter)
    }

    fun setDateRangeFilter(filter: DateRangeFilter) {
        filterFlow.value = filterFlow.value.copy(dateRangeFilter = filter)
    }

    fun clearStatusMessage() {
        statusMessageFlow.value = null
    }

    fun saveEntry(entry: StockEntry) {
        viewModelScope.launch {
            val isEdit = entry.id != 0L
            val syncResult = repository.saveEntry(entry)
            val baseMsg = if (isEdit) "Entry updated" else "${entry.type.displayLabel} saved for ${entry.customerName}"
            statusMessageFlow.value = when {
                syncResult == null -> baseMsg
                syncResult.success -> "$baseMsg · Synced to folder"
                else -> "$baseMsg (Folder sync needs permission)"
            }
        }
    }

    fun saveEntries(entries: List<StockEntry>) {
        if (entries.isEmpty()) return
        if (entries.size == 1 && entries.first().id != 0L) {
            saveEntry(entries.first())
            return
        }
        viewModelScope.launch {
            val syncResult = repository.saveEntries(entries)
            val first = entries.first()
            val baseMsg = if (entries.size == 1) {
                "${first.type.displayLabel} saved for ${first.customerName}"
            } else {
                "Saved ${entries.size} party entries (${first.transportName.ifBlank { first.type.displayLabel }})"
            }
            statusMessageFlow.value = when {
                syncResult == null -> baseMsg
                syncResult.success -> "$baseMsg · Synced to folder"
                else -> "$baseMsg (Folder sync needs permission)"
            }
        }
    }

    fun deleteEntry(entry: StockEntry) {
        viewModelScope.launch {
            val syncResult = repository.deleteEntry(entry)
            statusMessageFlow.value = if (syncResult?.success == true) {
                "Entry deleted & folder updated"
            } else {
                "Entry deleted"
            }
        }
    }

    fun updateBusinessProfile(
        storeName: String,
        businessType: String,
        city: String,
        boxLabel: String,
        bagLabel: String
    ) {
        viewModelScope.launch {
            repository.updateBusinessProfile(storeName, businessType, city, boxLabel, bagLabel)
            statusMessageFlow.value = "Business profile saved"
        }
    }

    fun onStorageFolderPicked(treeUri: Uri) {
        viewModelScope.launch {
            syncingFlow.value = true
            val result = repository.linkStorageFolder(treeUri)
            syncingFlow.value = false
            statusMessageFlow.value = if (result.success) {
                "Device folder linked! ${result.message}"
            } else {
                result.message
            }
        }
    }

    fun syncNowToLinkedFolder() {
        viewModelScope.launch {
            syncingFlow.value = true
            val result = repository.syncNowToLinkedFolder()
            syncingFlow.value = false
            statusMessageFlow.value = result.message
        }
    }

    fun setAutoSync(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAutoSync(enabled)
        }
    }

    fun unlinkStorageFolder() {
        viewModelScope.launch {
            repository.unlinkStorageFolder()
            statusMessageFlow.value = "Folder unlinked (app data remains saved locally)"
        }
    }

    fun exportCsvToUri(targetUri: Uri) {
        viewModelScope.launch {
            syncingFlow.value = true
            val res = repository.exportCsvToFile(targetUri)
            syncingFlow.value = false
            statusMessageFlow.value = res.fold(
                onSuccess = { count -> "Exported $count entries to CSV file" },
                onFailure = { err -> "CSV export failed: ${err.localizedMessage}" }
            )
        }
    }

    fun exportBackupJsonToUri(targetUri: Uri) {
        viewModelScope.launch {
            syncingFlow.value = true
            val res = repository.exportBackupJsonToFile(targetUri)
            syncingFlow.value = false
            statusMessageFlow.value = res.fold(
                onSuccess = { count -> "Saved backup ($count entries) to device" },
                onFailure = { err -> "Backup failed: ${err.localizedMessage}" }
            )
        }
    }

    fun restoreFromFileUri(sourceUri: Uri, replaceExisting: Boolean) {
        viewModelScope.launch {
            syncingFlow.value = true
            val res = repository.restoreFromBackupUri(sourceUri, replaceExisting)
            syncingFlow.value = false
            statusMessageFlow.value = res.fold(
                onSuccess = { count -> "Restored $count entries from backup" },
                onFailure = { err -> "Restore failed: ${err.localizedMessage}" }
            )
        }
    }

    fun restoreFromLinkedFolder(replaceExisting: Boolean) {
        viewModelScope.launch {
            syncingFlow.value = true
            val res = repository.restoreFromLinkedFolder(replaceExisting)
            syncingFlow.value = false
            statusMessageFlow.value = res.fold(
                onSuccess = { count -> "Restored $count entries from linked folder" },
                onFailure = { err -> "Restore failed: ${err.localizedMessage}" }
            )
        }
    }

    fun buildShareSlipText(entry: StockEntry): String {
        return repository.buildShareSlip(entry, uiState.value.profile)
    }

    fun buildPartyMonthlyReportText(
        partyName: String,
        summary: PartyMonthlySummary,
        monthEntries: List<StockEntry>
    ): String {
        return repository.buildPartyMonthlyReport(
            partyName = partyName,
            summary = summary,
            monthEntries = monthEntries,
            profile = uiState.value.profile
        )
    }

    fun buildTransporterMonthlyReportText(
        transportName: String,
        summary: TransporterMonthlySummary,
        monthEntries: List<StockEntry>
    ): String {
        return repository.buildTransporterMonthlyReport(
            transportName = transportName,
            summary = summary,
            monthEntries = monthEntries,
            profile = uiState.value.profile
        )
    }

    private fun computeStoreTotals(entries: List<StockEntry>, uniqueParties: Int): StoreTotals {
        val startOfToday = startOfDayMillis(0)
        var boxesIn = 0
        var boxesOut = 0
        var bagsIn = 0
        var bagsOut = 0
        var todayBoxesIn = 0
        var todayBoxesOut = 0
        var todayBagsIn = 0
        var todayBagsOut = 0

        entries.forEach { entry ->
            val isToday = entry.timestampMillis >= startOfToday
            if (entry.type == MovementType.IN) {
                boxesIn += entry.boxCount
                bagsIn += entry.bagCount
                if (isToday) {
                    todayBoxesIn += entry.boxCount
                    todayBagsIn += entry.bagCount
                }
            } else {
                boxesOut += entry.boxCount
                bagsOut += entry.bagCount
                if (isToday) {
                    todayBoxesOut += entry.boxCount
                    todayBagsOut += entry.bagCount
                }
            }
        }
        return StoreTotals(
            totalBoxesIn = boxesIn,
            totalBoxesOut = boxesOut,
            totalBagsIn = bagsIn,
            totalBagsOut = bagsOut,
            todayBoxesIn = todayBoxesIn,
            todayBoxesOut = todayBoxesOut,
            todayBagsIn = todayBagsIn,
            todayBagsOut = todayBagsOut,
            totalEntries = entries.size,
            uniqueParties = uniqueParties
        )
    }

    private fun applyFilters(entries: List<StockEntry>, filters: FilterState): List<StockEntry> {
        val cutoffMillis = when (filters.dateRangeFilter) {
            DateRangeFilter.ALL_TIME -> 0L
            DateRangeFilter.TODAY -> startOfDayMillis(0)
            DateRangeFilter.LAST_7_DAYS -> startOfDayMillis(6)
            DateRangeFilter.LAST_30_DAYS -> startOfDayMillis(29)
        }
        val query = filters.searchQuery.trim().lowercase()

        return entries.filter { entry ->
            val matchesDate = entry.timestampMillis >= cutoffMillis
            val matchesMovement = when (filters.movementFilter) {
                MovementFilter.ALL -> true
                MovementFilter.IN -> entry.type == MovementType.IN
                MovementFilter.OUT -> entry.type == MovementType.OUT
            }
            val matchesQuery = query.isEmpty() ||
                entry.customerName.lowercase().contains(query) ||
                entry.customerPhone.lowercase().contains(query) ||
                entry.customerCity.lowercase().contains(query) ||
                entry.vehicleNumber.lowercase().contains(query) ||
                entry.lrNumber.lowercase().contains(query) ||
                entry.transportName.lowercase().contains(query) ||
                entry.notes.lowercase().contains(query)

            matchesDate && matchesMovement && matchesQuery
        }
    }

    private fun startOfDayMillis(daysAgo: Int): Long {
        return Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -daysAgo)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
