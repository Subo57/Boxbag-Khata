package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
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
import com.example.data.model.StoreTotals
import com.example.data.model.TransporterMonthlySummary
import com.example.data.model.TransporterSummary
import com.example.data.preferences.StorePreferences
import com.example.data.repository.KhataRepository
import com.example.data.storage.DeviceFolderStorageManager
import com.example.security.ActivationNetworkClient
import com.example.security.ActivationVault
import com.example.security.DeviceInfoCollector
import com.example.ui.screens.DeviceSecurityUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

@Immutable
data class KhataUiState(
    val isInitialLoading: Boolean = true,
    val entries: List<StockEntry> = emptyList(),
    val filteredEntries: List<StockEntry> = emptyList(),
    val parties: List<PartySummary> = emptyList(),
    val transporters: List<TransporterSummary> = emptyList(),
    val rememberedParties: List<SavedParty> = emptyList(),
    val rememberedTransporters: List<SavedTransporter> = emptyList(),
    val totals: StoreTotals = StoreTotals(),
    val resetPeriodSummaries: List<ResetPeriodSummary> = emptyList(),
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

private data class DirectorySnapshot(
    val savedParties: List<SavedParty> = emptyList(),
    val savedTransporters: List<SavedTransporter> = emptyList()
)

private data class ComputedCoreState(
    val entries: List<StockEntry>,
    val parties: List<PartySummary>,
    val transporters: List<TransporterSummary>,
    val rememberedParties: List<SavedParty>,
    val rememberedTransporters: List<SavedTransporter>,
    val totals: StoreTotals,
    val resetPeriodSummaries: List<ResetPeriodSummary>,
    val profile: BusinessProfile,
    val hasValidFolderPermission: Boolean
)

class KhataViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val repository: KhataRepository = KhataRepository(
        dao = database.stockEntryDao(),
        directoryDao = database.directoryDao(),
        preferences = StorePreferences(application),
        storageManager = DeviceFolderStorageManager(application)
    )
    private val activationVault = ActivationVault(application)
    private val activationClient = ActivationNetworkClient()

    private val _securityState = MutableStateFlow(
        DeviceSecurityUiState(
            isChecking = true,
            isWebhookConfigured = activationClient.isWebhookConfigured()
        )
    )
    val securityState: StateFlow<DeviceSecurityUiState> = _securityState.asStateFlow()

    private val filterFlow = MutableStateFlow(FilterState())
    private val syncingFlow = MutableStateFlow(false)
    private val statusMessageFlow = MutableStateFlow<String?>(null)

    init {
        refreshSecurityState()
    }

    fun refreshSecurityState() {
        viewModelScope.launch {
            val (snapshot, activation) = withContext(Dispatchers.IO) {
                val salt = activationVault.getOrCreateInstallSalt()
                val snap = DeviceInfoCollector.collect(getApplication(), salt)
                val state = activationVault.readState(snap)
                snap to state
            }
            _securityState.update {
                it.copy(
                    isChecking = false,
                    isWebhookConfigured = activationClient.isWebhookConfigured(),
                    deviceSnapshot = snapshot,
                    activation = activation
                )
            }
        }
    }

    fun requestDeviceActivation() {
        val current = _securityState.value
        val snapshot = current.deviceSnapshot ?: return
        if (snapshot.isClonedEnvironment || current.isSendingRequest) return

        viewModelScope.launch {
            _securityState.update {
                it.copy(isSendingRequest = true, errorMessage = null, infoMessage = null)
            }
            val result = withContext(Dispatchers.IO) {
                activationClient.sendActivationRequest(snapshot)
            }
            result.fold(
                onSuccess = { requestId ->
                    withContext(Dispatchers.IO) {
                        activationVault.savePendingRequest(requestId, System.currentTimeMillis())
                    }
                    val refreshed = withContext(Dispatchers.IO) { activationVault.readState(snapshot) }
                    _securityState.update {
                        it.copy(
                            isSendingRequest = false,
                            activation = refreshed,
                            infoMessage = "Request submitted ($requestId). Call or WhatsApp Boxbag Khata for your Activation ID and Password."
                        )
                    }
                },
                onFailure = { err ->
                    _securityState.update {
                        it.copy(
                            isSendingRequest = false,
                            errorMessage = err.localizedMessage ?: "Failed to send activation request."
                        )
                    }
                }
            )
        }
    }

    fun verifyDeviceActivation(activationId: String, password: String) {
        val current = _securityState.value
        val snapshot = current.deviceSnapshot ?: return
        if (snapshot.isClonedEnvironment || current.isVerifying) return

        val now = System.currentTimeMillis()
        val lockoutRemaining = current.activation.lockoutUntilMillis - now
        if (lockoutRemaining > 0L) {
            val seconds = ((lockoutRemaining + 999L) / 1000L).toInt()
            _securityState.update {
                it.copy(errorMessage = "Too many failed attempts. Try again in ${seconds}s.")
            }
            return
        }

        val requestId = current.activation.pendingRequestId
        viewModelScope.launch {
            _securityState.update {
                it.copy(isVerifying = true, errorMessage = null, infoMessage = null)
            }
            val result = withContext(Dispatchers.IO) {
                activationClient.verifyActivation(
                    snapshot = snapshot,
                    requestId = requestId,
                    activationId = activationId,
                    password = password
                )
            }
            result.fold(
                onSuccess = {
                    withContext(Dispatchers.IO) {
                        activationVault.markActivated(snapshot, activationId.trim())
                    }
                    val refreshed = withContext(Dispatchers.IO) { activationVault.readState(snapshot) }
                    _securityState.update {
                        it.copy(
                            isVerifying = false,
                            activation = refreshed,
                            infoMessage = "Device verified and hardware-locked to this phone."
                        )
                    }
                },
                onFailure = { err ->
                    val (failedCount, lockoutUntil) = withContext(Dispatchers.IO) {
                        activationVault.recordFailedAttempt()
                    }
                    val refreshed = withContext(Dispatchers.IO) { activationVault.readState(snapshot) }
                    val msg = if (lockoutUntil > System.currentTimeMillis()) {
                        "Too many failed attempts. Locked for 30 seconds."
                    } else {
                        "${err.localizedMessage ?: "Verification failed."} (Attempt $failedCount of 5)"
                    }
                    _securityState.update {
                        it.copy(
                            isVerifying = false,
                            activation = refreshed,
                            errorMessage = msg
                        )
                    }
                }
            )
        }
    }

    fun deactivateDevice() {
        val snapshot = _securityState.value.deviceSnapshot ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                activationVault.clearActivation()
            }
            val refreshed = withContext(Dispatchers.IO) { activationVault.readState(snapshot) }
            _securityState.update {
                it.copy(
                    activation = refreshed,
                    infoMessage = null,
                    errorMessage = null
                )
            }
        }
    }

    private val directoryFlow = combine(
        repository.savedPartiesFlow,
        repository.savedTransportersFlow
    ) { savedParties, savedTransporters ->
        DirectorySnapshot(savedParties, savedTransporters)
    }

    // Recompute summaries and check persisted URI access only when DB/preferences change, off the UI thread.
    private val coreSummaryFlow = combine(
        repository.entriesFlow,
        directoryFlow,
        repository.profileFlow
    ) { entries, directory, profile ->
        val parties = KhataRepository.computePartySummaries(entries)
        val transporters = KhataRepository.computeTransporterSummaries(entries)
        val rememberedParties = KhataRepository.mergeRememberedParties(directory.savedParties, entries)
        val rememberedTransporters = KhataRepository.mergeRememberedTransporters(directory.savedTransporters, entries)
        val totals = computeStoreTotals(entries, parties.size)
        val resetPeriodSummaries = KhataRepository.computeResetPeriodSummaries(entries)
        val folderPermOk = if (profile.hasLinkedFolder) {
            repository.hasValidFolderAccess(profile.storageTreeUri)
        } else {
            false
        }
        ComputedCoreState(
            entries = entries,
            parties = parties,
            transporters = transporters,
            rememberedParties = rememberedParties,
            rememberedTransporters = rememberedTransporters,
            totals = totals,
            resetPeriodSummaries = resetPeriodSummaries,
            profile = profile,
            hasValidFolderPermission = folderPermOk
        )
    }.flowOn(Dispatchers.Default)

    private val filteredEntriesFlow = combine(
        repository.entriesFlow,
        filterFlow
    ) { entries, filters ->
        filters to applyFilters(entries, filters)
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<KhataUiState> = combine(
        coreSummaryFlow,
        filteredEntriesFlow,
        syncingFlow,
        statusMessageFlow
    ) { core, (filters, filtered), isSyncing, statusMsg ->
        KhataUiState(
            isInitialLoading = false,
            entries = core.entries,
            filteredEntries = filtered,
            parties = core.parties,
            transporters = core.transporters,
            rememberedParties = core.rememberedParties,
            rememberedTransporters = core.rememberedTransporters,
            totals = core.totals,
            resetPeriodSummaries = core.resetPeriodSummaries,
            profile = core.profile,
            hasValidFolderPermission = core.hasValidFolderPermission,
            searchQuery = filters.searchQuery,
            movementFilter = filters.movementFilter,
            dateRangeFilter = filters.dateRangeFilter,
            isSyncing = isSyncing,
            statusMessage = statusMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = KhataUiState(isInitialLoading = true)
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
            val targetLabel = entry.customerName.ifBlank { entry.transportName.ifBlank { "Transport" } }
            val baseMsg = if (isEdit) "Entry updated" else "${entry.type.displayLabel} saved for $targetLabel"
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
            val targetLabel = first.customerName.ifBlank { first.transportName.ifBlank { "Transport" } }
            val baseMsg = if (entries.size == 1) {
                "${first.type.displayLabel} saved for $targetLabel"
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

    fun resetByPeriod(period: ResetPeriod) {
        viewModelScope.launch {
            val (deletedCount, syncResult) = repository.resetByPeriod(period)
            statusMessageFlow.value = when {
                deletedCount == 0 -> "No ${period.label.lowercase()} entries to reset"
                syncResult?.success == true -> "${period.label} reset complete · Cleared $deletedCount entries · Synced"
                else -> "${period.label} reset complete · Cleared $deletedCount entries"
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

    fun setEntryMode(mode: KhataEntryMode) {
        viewModelScope.launch {
            repository.setEntryMode(mode)
            statusMessageFlow.value = "Register mode: ${mode.label}"
        }
    }

    fun importDirectoryNames(
        transportNames: List<String>,
        parties: List<SavedParty>
    ) {
        viewModelScope.launch {
            val (addedTransports, addedParties) = repository.importDirectoryNames(transportNames, parties)
            statusMessageFlow.value = when {
                addedTransports > 0 && addedParties > 0 ->
                    "Imported $addedTransports transports & $addedParties billing parties"
                addedTransports > 0 ->
                    "Imported $addedTransports transport${if (addedTransports == 1) "" else "s"}"
                addedParties > 0 ->
                    "Imported $addedParties billing part${if (addedParties == 1) "y" else "ies"}"
                else ->
                    "All imported names are already in your directory"
            }
        }
    }

    fun formatAppData(options: FormatAppOptions) {
        if (!options.hasSelection) return
        viewModelScope.launch {
            syncingFlow.value = true
            val syncResult = repository.formatAppData(options)
            syncingFlow.value = false
            val baseMsg = if (options.isAllSelected) {
                "Formatted all app data"
            } else {
                val parts = buildList {
                    if (options.formatBillingParties) add("Billing Party Names")
                    if (options.formatTransports) add("Transport Names")
                    if (options.formatStockEntries) add("Stock Entries")
                    if (options.formatBusinessSettings) add("Business Settings")
                }
                "Formatted: ${parts.joinToString(", ")}"
            }
            statusMessageFlow.value = if (syncResult?.success == true) {
                "$baseMsg · Synced"
            } else {
                baseMsg
            }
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
