package com.example

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.KhataEntryMode
import com.example.data.model.MovementType
import com.example.data.model.PartySummary
import com.example.data.model.StockEntry
import com.example.data.storage.DirectoryImportTarget
import com.example.ui.KhataViewModel
import com.example.ui.components.KeyboardDismissOnBackHandler
import com.example.ui.screens.AddEditEntrySheet
import com.example.ui.screens.BoxBagSplashScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DeviceActivationScreen
import com.example.ui.screens.EntryDetailSheet
import com.example.ui.screens.ImportDirectorySheet
import com.example.ui.screens.PartiesScreen
import com.example.ui.screens.RegisterScreen
import com.example.ui.screens.ResetPeriodSheet
import com.example.ui.screens.SecurityBlockedScreen
import com.example.ui.screens.StorageSettingsScreen
import com.example.ui.screens.TransportsScreen
import com.example.ui.theme.BoxBagKhataTheme
import kotlinx.coroutines.delay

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
    private val sharedImportTextState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractSharedText(intent)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        enableEdgeToEdge()
        setContent {
            BoxBagKhataTheme {
                BoxBagKhataApp(
                    sharedImportText = sharedImportTextState.value,
                    onConsumeSharedText = { sharedImportTextState.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharedText(intent)
    }

    private fun extractSharedText(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            if (!shared.isNullOrEmpty()) {
                sharedImportTextState.value = shared
            }
        }
    }
}

@Composable
fun BoxBagKhataApp(
    sharedImportText: String? = null,
    onConsumeSharedText: () -> Unit = {},
    viewModel: KhataViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val securityState by viewModel.securityState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val saveableStateHolder = rememberSaveableStateHolder()
    val context = LocalContext.current

    var minSplashElapsed by rememberSaveable { mutableStateOf(false) }
    var splashDismissed by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!minSplashElapsed) {
            delay(900L)
            minSplashElapsed = true
        }
    }

    LaunchedEffect(minSplashElapsed, uiState.isInitialLoading, securityState.isChecking) {
        if (minSplashElapsed && !uiState.isInitialLoading && !securityState.isChecking) {
            splashDismissed = true
        }
    }

    var currentTab by rememberSaveable { mutableStateOf(KhataTab.HOME) }
    var selectedPartyName by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedTransporterName by rememberSaveable { mutableStateOf<String?>(null) }

    var showAddSheet by remember { mutableStateOf(false) }
    var addSheetInitialType by remember { mutableStateOf(MovementType.OUT) }
    var editingEntry by remember { mutableStateOf<StockEntry?>(null) }
    var prefilledParty by remember { mutableStateOf<PartySummary?>(null) }
    var prefilledTransporter by remember { mutableStateOf<String?>(null) }
    var inspectedEntry by remember { mutableStateOf<StockEntry?>(null) }
    var showResetSheet by remember { mutableStateOf(false) }

    var showImportSheet by remember { mutableStateOf(false) }
    var importInitialTarget by remember { mutableStateOf(DirectoryImportTarget.AUTO) }
    var importInitialText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    LaunchedEffect(uiState.profile.entryMode) {
        if (uiState.profile.entryMode == KhataEntryMode.TRANSPORTS_ONLY && currentTab == KhataTab.PARTIES) {
            selectedPartyName = null
            currentTab = KhataTab.TRANSPORTS
        }
    }

    val isDeviceAuthorized = securityState.deviceSnapshot?.isClonedEnvironment == false &&
        securityState.activation.isActivated

    LaunchedEffect(isDeviceAuthorized, sharedImportText) {
        if (isDeviceAuthorized && !sharedImportText.isNullOrBlank()) {
            importInitialTarget = if (uiState.profile.entryMode == KhataEntryMode.TRANSPORTS_ONLY) {
                DirectoryImportTarget.TRANSPORTS_ONLY
            } else {
                DirectoryImportTarget.AUTO
            }
            importInitialText = sharedImportText
            showImportSheet = true
            onConsumeSharedText()
        }
    }

    val visibleTabs = remember(uiState.profile.entryMode) {
        if (uiState.profile.entryMode == KhataEntryMode.TRANSPORTS_ONLY) {
            KhataTab.entries.filter { it != KhataTab.PARTIES }
        } else {
            KhataTab.entries
        }
    }

    // Pressing Back from secondary tabs returns to Home tab
    BackHandler(
        enabled = splashDismissed &&
            isDeviceAuthorized &&
            currentTab != KhataTab.HOME &&
            selectedPartyName == null &&
            selectedTransporterName == null
    ) {
        currentTab = KhataTab.HOME
    }

    val openAddEntry = remember {
        { type: MovementType, party: PartySummary?, transporter: String?, edit: StockEntry? ->
            addSheetInitialType = type
            prefilledParty = party
            prefilledTransporter = transporter
            editingEntry = edit
            showAddSheet = true
        }
    }
    val openEntryDetail = remember { { entry: StockEntry -> inspectedEntry = entry } }
    val openRegister = remember { { currentTab = KhataTab.REGISTER } }
    val openTransports = remember { { currentTab = KhataTab.TRANSPORTS } }
    val openParties = remember { { currentTab = KhataTab.PARTIES } }
    val openStorage = remember { { currentTab = KhataTab.STORAGE } }
    val openReset = remember { { showResetSheet = true } }
    val openImport = remember(uiState.profile.entryMode) {
        { target: DirectoryImportTarget ->
            importInitialTarget = if (
                target == DirectoryImportTarget.AUTO &&
                uiState.profile.entryMode == KhataEntryMode.TRANSPORTS_ONLY
            ) {
                DirectoryImportTarget.TRANSPORTS_ONLY
            } else {
                target
            }
            importInitialText = null
            showImportSheet = true
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val snapshot = securityState.deviceSnapshot
        if (snapshot?.isClonedEnvironment == true) {
            SecurityBlockedScreen(reason = snapshot.cloneReason)
        } else if (!securityState.isChecking && !securityState.activation.isActivated) {
            DeviceActivationScreen(
                securityState = securityState,
                onRequestActivationEmail = viewModel::requestDeviceActivation,
                onVerifyActivation = viewModel::verifyDeviceActivation
            )
        } else if (isDeviceAuthorized) {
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
                                visibleTabs.forEach { tab ->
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
                                visibleTabs.forEach { tab ->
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

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            saveableStateHolder.SaveableStateProvider(key = currentTab.route) {
                                when (currentTab) {
                                    KhataTab.HOME -> DashboardScreen(
                                        uiState = uiState,
                                        onQuickAdd = { type -> openAddEntry(type, null, null, null) },
                                        onEntryClick = openEntryDetail,
                                        onOpenRegister = openRegister,
                                        onOpenTransports = openTransports,
                                        onOpenParties = openParties,
                                        onOpenStorage = openStorage,
                                        onOpenReset = openReset,
                                        onEntryModeChange = viewModel::setEntryMode,
                                        onOpenImport = { openImport(DirectoryImportTarget.AUTO) }
                                    )

                                    KhataTab.TRANSPORTS -> TransportsScreen(
                                        uiState = uiState,
                                        selectedTransporterName = selectedTransporterName,
                                        onSelectTransporter = { selectedTransporterName = it },
                                        onQuickAddForTransporter = { transporter, type ->
                                            openAddEntry(type, null, transporter, null)
                                        },
                                        onEntryClick = openEntryDetail,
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
                                            context.startActivity(
                                                Intent.createChooser(sendIntent, "Share Monthly Transport Total")
                                            )
                                        },
                                        onOpenImport = { openImport(DirectoryImportTarget.TRANSPORTS_ONLY) }
                                    )

                                    KhataTab.PARTIES -> PartiesScreen(
                                        uiState = uiState,
                                        selectedPartyName = selectedPartyName,
                                        onSelectParty = { selectedPartyName = it },
                                        onQuickAddForParty = { party, type ->
                                            openAddEntry(type, party, null, null)
                                        },
                                        onEntryClick = openEntryDetail,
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
                                            context.startActivity(
                                                Intent.createChooser(sendIntent, "Share Monthly Total")
                                            )
                                        },
                                        onOpenImport = { openImport(DirectoryImportTarget.PARTIES_ONLY) }
                                    )

                                    KhataTab.REGISTER -> RegisterScreen(
                                        uiState = uiState,
                                        onSearchChange = viewModel::setSearchQuery,
                                        onMovementFilterChange = viewModel::setMovementFilter,
                                        onDateFilterChange = viewModel::setDateRangeFilter,
                                        onEntryClick = openEntryDetail
                                    )

                                    KhataTab.STORAGE -> StorageSettingsScreen(
                                        uiState = uiState,
                                        securityState = securityState,
                                        onFolderPicked = viewModel::onStorageFolderPicked,
                                        onSyncNow = viewModel::syncNowToLinkedFolder,
                                        onAutoSyncChanged = viewModel::setAutoSync,
                                        onUnlinkFolder = viewModel::unlinkStorageFolder,
                                        onExportCsv = viewModel::exportCsvToUri,
                                        onExportJson = viewModel::exportBackupJsonToUri,
                                        onRestoreFromFile = viewModel::restoreFromFileUri,
                                        onRestoreFromLinkedFolder = viewModel::restoreFromLinkedFolder,
                                        onSaveBusinessProfile = viewModel::updateBusinessProfile,
                                        onDeactivateDevice = viewModel::deactivateDevice,
                                        onOpenImport = { openImport(DirectoryImportTarget.AUTO) },
                                        onFormatAppData = viewModel::formatAppData
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Intercept Back on live screens to hide an open keyboard before navigating back
            KeyboardDismissOnBackHandler(
                enabled = splashDismissed &&
                    !showAddSheet &&
                    inspectedEntry == null &&
                    !showResetSheet &&
                    !showImportSheet
            )
        }

        AnimatedVisibility(
            visible = !splashDismissed,
            exit = fadeOut(animationSpec = tween(durationMillis = 260)) +
                scaleOut(targetScale = 1.04f, animationSpec = tween(durationMillis = 260))
        ) {
            BoxBagSplashScreen()
        }
    }

    // Modal Sheet: Add / Edit Dispatch or Stock Entry
    if (isDeviceAuthorized && showAddSheet) {
        AddEditEntrySheet(
            initialType = addSheetInitialType,
            existingEntry = editingEntry,
            prefilledParty = prefilledParty,
            prefilledTransporter = prefilledTransporter,
            rememberedParties = uiState.rememberedParties,
            rememberedTransporters = uiState.rememberedTransporters,
            profile = uiState.profile,
            onEntryModeChange = viewModel::setEntryMode,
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

    // Modal Sheet: Universal LLM / File Directory Importer
    if (isDeviceAuthorized && showImportSheet) {
        ImportDirectorySheet(
            initialTarget = importInitialTarget,
            initialSharedText = importInitialText,
            onDismiss = {
                showImportSheet = false
                importInitialText = null
            },
            onConfirmImport = { transportNames, parties ->
                showImportSheet = false
                importInitialText = null
                viewModel.importDirectoryNames(transportNames, parties)
            }
        )
    }

    // Modal Sheet: Inspect / Share / Edit / Delete Stock Entry
    if (isDeviceAuthorized) inspectedEntry?.let { entry ->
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
                val targetLabel = target.customerName.ifBlank { target.transportName.ifBlank { "Transport" } }
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Transport Slip - $targetLabel")
                    putExtra(Intent.EXTRA_TEXT, slipText)
                }
                context.startActivity(Intent.createChooser(sendIntent, "Share Transport Slip"))
            }
        )
    }

    // Modal Sheet: 1-Button Daily / Weekly / Monthly / Yearly Reset
    if (isDeviceAuthorized && showResetSheet) {
        ResetPeriodSheet(
            summaries = uiState.resetPeriodSummaries,
            profile = uiState.profile,
            onDismiss = { showResetSheet = false },
            onConfirmReset = { period ->
                showResetSheet = false
                viewModel.resetByPeriod(period)
            }
        )
    }
}
