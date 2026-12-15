package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.People
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.MovementType
import com.example.data.model.PartySummary
import com.example.data.model.StockEntry
import com.example.ui.KhataViewModel
import com.example.ui.screens.AddEditEntrySheet
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.EntryDetailSheet
import com.example.ui.screens.PartiesScreen
import com.example.ui.screens.RegisterScreen
import com.example.ui.screens.StorageSettingsScreen
import com.example.ui.screens.TransportsScreen
import com.example.ui.theme.BoxBagKhataTheme

enum class KhataTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", R.string.nav_dashboard, Icons.Filled.Home, Icons.Outlined.Home),
    TRANSPORTS("transports", R.string.nav_transports, Icons.Filled.LocalShipping, Icons.Outlined.LocalShipping),
    PARTIES("parties", R.string.nav_parties, Icons.Filled.People, Icons.Outlined.People),
    REGISTER(
        "register",
        R.string.nav_register,
        Icons.AutoMirrored.Filled.ReceiptLong,
        Icons.AutoMirrored.Outlined.ReceiptLong
    ),
    STORAGE("storage", R.string.nav_storage, Icons.Filled.Folder, Icons.Outlined.Folder)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BoxBagKhataTheme {
                BoxBagKhataApp()
            }
        }
    }
}

@Composable
fun BoxBagKhataApp(
    viewModel: KhataViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    var currentTab by rememberSaveable { mutableStateOf(KhataTab.HOME) }
    var selectedPartyName by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedTransporterName by rememberSaveable { mutableStateOf<String?>(null) }

    var showAddSheet by remember { mutableStateOf(false) }
    var addSheetInitialType by remember { mutableStateOf(MovementType.OUT) }
    var editingEntry by remember { mutableStateOf<StockEntry?>(null) }
    var prefilledParty by remember { mutableStateOf<PartySummary?>(null) }
    var prefilledTransporter by remember { mutableStateOf<String?>(null) }
    var inspectedEntry by remember { mutableStateOf<StockEntry?>(null) }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    // Pressing Back from secondary tabs returns to Home tab
    BackHandler(
        enabled = currentTab != KhataTab.HOME &&
            selectedPartyName == null &&
            selectedTransporterName == null
    ) {
        currentTab = KhataTab.HOME
    }

    val openAddEntry: (MovementType, PartySummary?, String?, StockEntry?) -> Unit =
        { type, party, transporter, edit ->
            addSheetInitialType = type
            prefilledParty = party
            prefilledTransporter = transporter
            editingEntry = edit
            showAddSheet = true
        }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        KhataTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (tab != KhataTab.PARTIES) selectedPartyName = null
                                    if (tab != KhataTab.TRANSPORTS) selectedTransporterName = null
                                    currentTab = tab
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                if (currentTab != KhataTab.STORAGE) {
                    FloatingActionButton(
                        onClick = { openAddEntry(MovementType.OUT, null, null, null) },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_add_entry")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "New dispatch or stock entry"
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        KhataTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    if (tab != KhataTab.PARTIES) selectedPartyName = null
                                    if (tab != KhataTab.TRANSPORTS) selectedTransporterName = null
                                    currentTab = tab
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("rail_${tab.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        KhataTab.HOME -> DashboardScreen(
                            uiState = uiState,
                            onQuickAdd = { type -> openAddEntry(type, null, null, null) },
                            onEntryClick = { entry -> inspectedEntry = entry },
                            onOpenRegister = { currentTab = KhataTab.REGISTER },
                            onOpenTransports = { currentTab = KhataTab.TRANSPORTS },
                            onOpenParties = { currentTab = KhataTab.PARTIES },
                            onOpenStorage = { currentTab = KhataTab.STORAGE }
                        )

                        KhataTab.TRANSPORTS -> TransportsScreen(
                            uiState = uiState,
                            selectedTransporterName = selectedTransporterName,
                            onSelectTransporter = { selectedTransporterName = it },
                            onQuickAddForTransporter = { transporter, type ->
                                openAddEntry(type, null, transporter, null)
                            },
                            onEntryClick = { entry -> inspectedEntry = entry },
                            onShareTransporterMonthlyReport = { transportName, summary, monthEntries ->
                                val reportText = viewModel.buildTransporterMonthlyReportText(
                                    transportName = transportName,
                                    summary = summary,
                                    monthEntries = monthEntries
                                )
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_SUBJECT,
                                        "Monthly Transport Total - $transportName (${summary.yearMonth.formatLabel()})"
                                    )
                                    putExtra(Intent.EXTRA_TEXT, reportText)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share Monthly Transport Total"))
                            }
                        )

                        KhataTab.PARTIES -> PartiesScreen(
                            uiState = uiState,
                            selectedPartyName = selectedPartyName,
                            onSelectParty = { selectedPartyName = it },
                            onQuickAddForParty = { party, type -> openAddEntry(type, party, null, null) },
                            onEntryClick = { entry -> inspectedEntry = entry },
                            onShareMonthlyReport = { partyName, summary, monthEntries ->
                                val reportText = viewModel.buildPartyMonthlyReportText(
                                    partyName = partyName,
                                    summary = summary,
                                    monthEntries = monthEntries
                                )
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_SUBJECT,
                                        "Monthly Statement - $partyName (${summary.yearMonth.formatLabel()})"
                                    )
                                    putExtra(Intent.EXTRA_TEXT, reportText)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share Monthly Total"))
                            }
                        )

                        KhataTab.REGISTER -> RegisterScreen(
                            uiState = uiState,
                            onSearchChange = viewModel::setSearchQuery,
                            onMovementFilterChange = viewModel::setMovementFilter,
                            onDateFilterChange = viewModel::setDateRangeFilter,
                            onEntryClick = { entry -> inspectedEntry = entry }
                        )

                        KhataTab.STORAGE -> StorageSettingsScreen(
                            uiState = uiState,
                            onFolderPicked = viewModel::onStorageFolderPicked,
                            onSyncNow = viewModel::syncNowToLinkedFolder,
                            onAutoSyncChanged = viewModel::setAutoSync,
                            onUnlinkFolder = viewModel::unlinkStorageFolder,
                            onExportCsv = viewModel::exportCsvToUri,
                            onExportJson = viewModel::exportBackupJsonToUri,
                            onRestoreFromFile = viewModel::restoreFromFileUri,
                            onRestoreFromLinkedFolder = viewModel::restoreFromLinkedFolder,
                            onSaveBusinessProfile = viewModel::updateBusinessProfile
                        )
                    }
                }
            }
        }
    }

    // Modal Sheet: Add / Edit Dispatch or Stock Entry
    if (showAddSheet) {
        AddEditEntrySheet(
            initialType = addSheetInitialType,
            existingEntry = editingEntry,
            prefilledParty = prefilledParty,
            prefilledTransporter = prefilledTransporter,
            existingParties = uiState.parties,
            existingTransporters = uiState.transporters,
            profile = uiState.profile,
            onDismiss = {
                showAddSheet = false
                editingEntry = null
                prefilledParty = null
                prefilledTransporter = null
            },
            onSaveEntries = { entriesToSave ->
                viewModel.saveEntries(entriesToSave)
                showAddSheet = false
                editingEntry = null
                prefilledParty = null
                prefilledTransporter = null
            }
        )
    }

    // Modal Sheet: Inspect / Share / Edit / Delete Stock Entry
    inspectedEntry?.let { entry ->
        EntryDetailSheet(
            entry = entry,
            profile = uiState.profile,
            onDismiss = { inspectedEntry = null },
            onEdit = { target ->
                inspectedEntry = null
                openAddEntry(target.type, null, target.transportName, target)
            },
            onDelete = { target ->
                inspectedEntry = null
                viewModel.deleteEntry(target)
            },
            onShareSlip = { target ->
                val slipText = viewModel.buildShareSlipText(target)
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Transport Slip - ${target.customerName}")
                    putExtra(Intent.EXTRA_TEXT, slipText)
                }
                context.startActivity(Intent.createChooser(sendIntent, "Share Transport Slip"))
            }
        )
    }
}
