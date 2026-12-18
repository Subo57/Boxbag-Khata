package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.BusinessProfile
import com.example.data.model.MovementType
import com.example.data.model.SavedTransporter
import com.example.data.model.StockEntry
import com.example.data.model.TransporterMonthlySummary
import com.example.data.model.TransporterSummary
import com.example.data.model.YearMonthKey
import com.example.data.repository.KhataRepository
import com.example.ui.KhataUiState
import com.example.ui.components.AutocompleteSuggestion
import com.example.ui.components.SearchSuggestionsDropdown
import com.example.ui.components.StockEntryCard
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalKhataColors

@Composable
fun TransportsScreen(
    uiState: KhataUiState,
    selectedTransporterName: String?,
    onSelectTransporter: (String?) -> Unit,
    onQuickAddForTransporter: (String, MovementType) -> Unit,
    onEntryClick: (StockEntry) -> Unit,
    onShareTransporterMonthlyReport: (String, TransporterMonthlySummary, List<StockEntry>) -> Unit,
    onOpenImport: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedMonth by remember { mutableStateOf(YearMonthKey.current()) }

    val activeTransporter = remember(selectedTransporterName, uiState.transporters) {
        selectedTransporterName?.let { target ->
            uiState.transporters.firstOrNull { it.transportName.equals(target, ignoreCase = true) }
        }
    }

    LaunchedEffect(selectedTransporterName, activeTransporter) {
        if (selectedTransporterName != null && activeTransporter == null) {
            onSelectTransporter(null)
        }
    }

    if (activeTransporter != null) {
        BackHandler { onSelectTransporter(null) }
        val allTransporterEntries = remember(uiState.entries, activeTransporter.transportName) {
            uiState.entries.filter {
                it.transportName.trim().equals(activeTransporter.transportName.trim(), ignoreCase = true)
            }
        }
        TransporterDetailView(
            transporter = activeTransporter,
            allTransporterEntries = allTransporterEntries,
            selectedMonth = selectedMonth,
            onMonthChange = { selectedMonth = it },
            profile = uiState.profile,
            onBack = { onSelectTransporter(null) },
            onQuickAdd = { type -> onQuickAddForTransporter(activeTransporter.transportName, type) },
            onEntryClick = onEntryClick,
            onShareMonthlyReport = { summary, monthEntries ->
                onShareTransporterMonthlyReport(activeTransporter.transportName, summary, monthEntries)
            },
            modifier = modifier
        )
    } else {
        TransportsListView(
            allEntries = uiState.entries,
            allTransporters = uiState.transporters,
            rememberedTransporters = uiState.rememberedTransporters,
            selectedMonth = selectedMonth,
            onMonthChange = { selectedMonth = it },
            profile = uiState.profile,
            onTransporterClick = { onSelectTransporter(it.transportName) },
            onOpenImport = onOpenImport,
            modifier = modifier
        )
    }
}

@Composable
private fun TransportsListView(
    allEntries: List<StockEntry>,
    allTransporters: List<TransporterSummary>,
    rememberedTransporters: List<SavedTransporter>,
    selectedMonth: YearMonthKey,
    onMonthChange: (YearMonthKey) -> Unit,
    profile: BusinessProfile,
    onTransporterClick: (TransporterSummary) -> Unit,
    onOpenImport: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchText by remember { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    var filterByMonth by remember { mutableStateOf(true) }
    val focusManager = LocalFocusManager.current

    val transporterSuggestions = remember(searchText, rememberedTransporters) {
        if (searchText.isBlank()) {
            emptyList()
        } else {
            KhataRepository.searchTransporters(
                transporters = rememberedTransporters,
                query = searchText,
                limit = 6,
                excludeExactMatch = true
            ).map { transporter ->
                AutocompleteSuggestion(
                    title = transporter.displayName,
                    badge = "Transport",
                    isTransporter = true
                )
            }
        }
    }

    val displayedTransporters = remember(allEntries, allTransporters, filterByMonth, selectedMonth, searchText) {
        val baseList = if (!filterByMonth) {
            allTransporters
        } else {
            val monthMap = KhataRepository.computeTransporterSummaryForMonth(allEntries, selectedMonth)
                .associateBy { it.transportName.trim().lowercase() }
            allTransporters.map { t ->
                monthMap[t.transportName.trim().lowercase()] ?: t.copy(
                    boxesOut = 0,
                    bagsOut = 0,
                    boxesIn = 0,
                    bagsIn = 0,
                    outEntryCount = 0,
                    inEntryCount = 0,
                    partyCount = 0
                )
            }.sortedWith(
                compareByDescending<TransporterSummary> { it.totalUnits }
                    .thenByDescending { it.entryCount }
                    .thenBy { it.transportName.lowercase() }
            )
        }
        val q = searchText.trim().lowercase()
        if (q.isEmpty()) baseList
        else baseList.filter { it.transportName.lowercase().contains(q) }
    }

    val totalBoxesInView = remember(displayedTransporters) { displayedTransporters.sumOf { it.totalBoxes } }
    val totalBagsInView = remember(displayedTransporters) { displayedTransporters.sumOf { it.totalBags } }
    val periodLabel = remember(filterByMonth, selectedMonth) {
        if (filterByMonth) selectedMonth.formatLabel() else "All Time"
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Monthly Transport Totals",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Monthly ${profile.boxLabel.lowercase()} & ${profile.bagLabel.lowercase()} handled by every specific transporter",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onOpenImport,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("transports_import_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.UploadFile,
                            contentDescription = "Import transports",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Import")
                    }
                }
            }

            // Month vs All-Time Selector
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = filterByMonth,
                                onClick = { filterByMonth = true },
                                label = { Text("By Month") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.CalendarMonth,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier.testTag("transports_filter_monthly")
                            )
                            FilterChip(
                                selected = !filterByMonth,
                                onClick = { filterByMonth = false },
                                label = { Text("All Time") },
                                modifier = Modifier.testTag("transports_filter_all_time")
                            )
                        }

                        if (filterByMonth) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { onMonthChange(selectedMonth.previous()) },
                                    modifier = Modifier.testTag("transports_prev_month")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                        contentDescription = "Previous month"
                                    )
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = selectedMonth.formatFullLabel(),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Total: $totalBoxesInView ${profile.boxLabel} · $totalBagsInView ${profile.bagLabel}",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = JetBrainsMonoFamily,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(
                                    onClick = { onMonthChange(selectedMonth.next()) },
                                    modifier = Modifier.testTag("transports_next_month")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = "Next month"
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        placeholder = { Text("Search transporter name...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = stringResource(R.string.cd_search)) },
                        trailingIcon = {
                            if (searchText.isNotEmpty()) {
                                IconButton(onClick = { searchText = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_clear_search))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { searchFocused = it.isFocused }
                            .testTag("transport_search_input")
                    )
                    SearchSuggestionsDropdown(
                        visible = searchFocused && searchText.isNotBlank(),
                        query = searchText,
                        suggestions = transporterSuggestions,
                        onSelect = { selected ->
                            searchText = selected.title
                            searchFocused = false
                            focusManager.clearFocus()
                        }
                    )
                }
            }

            if (displayedTransporters.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocalShipping,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = if (allTransporters.isEmpty()) "No Transporters Added Yet" else "No Matching Transporters",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (allTransporters.isEmpty()) {
                                    "Enter a Transporter Name when adding a Stock OUT or Stock IN entry to automatically track monthly totals per transport."
                                } else {
                                    "Try searching with a different transporter name."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(
                    items = displayedTransporters,
                    key = { it.transportName.lowercase() },
                    contentType = { "transporter_card" }
                ) { transporter ->
                    TransporterSummaryCard(
                        transporter = transporter,
                        periodLabel = periodLabel,
                        profile = profile,
                        onClick = { onTransporterClick(transporter) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }
}

@Composable
private fun TransporterSummaryCard(
    transporter: TransporterSummary,
    periodLabel: String,
    profile: BusinessProfile,
    onClick: () -> Unit
) {
    val khataColors = LocalKhataColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
            .testTag("transporter_card_${transporter.transportName}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
            ) {
                Icon(
                    imageVector = Icons.Default.LocalShipping,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = transporter.transportName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$periodLabel · ${transporter.entryCount} slips · ${transporter.partyCount} parties",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "View monthly transport statement",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .background(khataColors.boxContainer.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                    .padding(10.dp)
            ) {
                Text(
                    text = "TOTAL ${profile.boxLabel.uppercase()}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = khataColors.boxAccent
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${transporter.totalBoxes}",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "OUT ${transporter.boxesOut} · IN ${transporter.boxesIn}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .background(khataColors.bagContainer.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                    .padding(10.dp)
            ) {
                Text(
                    text = "TOTAL ${profile.bagLabel.uppercase()}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = khataColors.bagAccent
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${transporter.totalBags}",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "OUT ${transporter.bagsOut} · IN ${transporter.bagsIn}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TransporterDetailView(
    transporter: TransporterSummary,
    allTransporterEntries: List<StockEntry>,
    selectedMonth: YearMonthKey,
    onMonthChange: (YearMonthKey) -> Unit,
    profile: BusinessProfile,
    onBack: () -> Unit,
    onQuickAdd: (MovementType) -> Unit,
    onEntryClick: (StockEntry) -> Unit,
    onShareMonthlyReport: (TransporterMonthlySummary, List<StockEntry>) -> Unit,
    modifier: Modifier = Modifier
) {
    val khataColors = LocalKhataColors.current

    val monthlyBreakdowns = remember(allTransporterEntries, transporter.transportName) {
        KhataRepository.computeTransporterMonthlySummaries(allTransporterEntries, transporter.transportName)
    }

    val selectedSummary = remember(monthlyBreakdowns, selectedMonth) {
        monthlyBreakdowns.firstOrNull { it.yearMonth == selectedMonth }
            ?: TransporterMonthlySummary(yearMonth = selectedMonth)
    }

    val selectedMonthEntries = remember(allTransporterEntries, selectedMonth) {
        allTransporterEntries.filter { YearMonthKey.fromMillis(it.timestampMillis) == selectedMonth }
    }

    val partyBreakdownsInMonth = remember(allTransporterEntries, transporter.transportName, selectedMonth) {
        KhataRepository.computePartiesForTransporterMonth(
            entries = allTransporterEntries,
            transportName = transporter.transportName,
            yearMonth = selectedMonth
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("transporter_detail_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = transporter.transportName,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${transporter.entryCount} total slips · ${transporter.partyCount} billing parties",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Monthly Transport Total Hero Card
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(khataColors.heroStart, khataColors.heroEnd)
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { onMonthChange(selectedMonth.previous()) },
                                modifier = Modifier.testTag("transporter_detail_prev_month")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "Previous month",
                                    tint = Color.White
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "MONTHLY TRANSPORT TOTAL",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        letterSpacing = 1.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = Color(0xFFFFC266)
                                )
                                Text(
                                    text = selectedMonth.formatFullLabel(),
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                            IconButton(
                                onClick = { onMonthChange(selectedMonth.next()) },
                                modifier = Modifier.testTag("transporter_detail_next_month")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Next month",
                                    tint = Color.White
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TransporterHeroBox(
                                icon = Icons.Default.Inventory2,
                                label = "Total ${profile.boxLabel}",
                                count = selectedSummary.totalBoxes,
                                breakdown = "OUT ${selectedSummary.boxesOut} · IN ${selectedSummary.boxesIn}",
                                tint = Color(0xFFFFC266),
                                modifier = Modifier.weight(1f)
                            )
                            TransporterHeroBox(
                                icon = Icons.Default.ShoppingBag,
                                label = "Total ${profile.bagLabel}",
                                count = selectedSummary.totalBags,
                                breakdown = "OUT ${selectedSummary.bagsOut} · IN ${selectedSummary.bagsIn}",
                                tint = Color(0xFF69E6C0),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "Total Packages: ${selectedSummary.totalUnits} (${selectedSummary.totalEntryCount} slips · ${selectedSummary.partyCount} parties)",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color.White
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        OutlinedButton(
                            onClick = { onShareMonthlyReport(selectedSummary, selectedMonthEntries) },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("share_transport_monthly_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Share ${selectedMonth.formatLabel()} Transport Total")
                        }
                    }
                }
            }

            // Quick Actions for this Transporter
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onQuickAdd(MovementType.OUT) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = khataColors.stockOut,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("transporter_quick_out")
                    ) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Dispatch (OUT)")
                    }
                    Button(
                        onClick = { onQuickAdd(MovementType.IN) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = khataColors.stockIn,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("transporter_quick_in")
                    ) {
                        Icon(Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Receive (IN)")
                    }
                }
            }

            // Billing Party Breakdown inside this Transporter for the Selected Month
            if (partyBreakdownsInMonth.isNotEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Billing Parties via ${transporter.transportName} (${selectedMonth.formatLabel()})",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            partyBreakdownsInMonth.forEach { pb ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pb.partyName,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${pb.entryCount} slips",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = "${pb.totalBoxes} ${profile.boxLabel} · ${pb.totalBags} ${profile.bagLabel}",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontFamily = JetBrainsMonoFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Month-by-Month Totals for this Specific Transporter
            if (monthlyBreakdowns.isNotEmpty()) {
                item {
                    Text(
                        text = "Month-by-Month Transport Totals",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                items(monthlyBreakdowns, key = { "${it.yearMonth.year}-${it.yearMonth.month}" }) { monthRow ->
                    val isSelected = monthRow.yearMonth == selectedMonth
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onMonthChange(monthRow.yearMonth) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = monthRow.yearMonth.formatFullLabel(),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${monthRow.totalEntryCount} slips · ${monthRow.partyCount} parties",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "${monthRow.totalBoxes} ${profile.boxLabel} · ${monthRow.totalBags} ${profile.bagLabel}",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "OUT ${monthRow.totalOutUnits} · IN ${monthRow.totalInUnits}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Entries in Selected Month
            item {
                Text(
                    text = "${selectedMonth.formatLabel()} Slips (${selectedMonthEntries.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            if (selectedMonthEntries.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(20.dp)
                        ) {
                            Text(
                                text = "No dispatches in ${selectedMonth.formatFullLabel()}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Use the < > arrows above to view another month.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(
                    items = selectedMonthEntries,
                    key = { it.id },
                    contentType = { "entry_card" }
                ) { entry ->
                    StockEntryCard(
                        entry = entry,
                        profile = profile,
                        onClick = { onEntryClick(entry) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }
}

@Composable
private fun TransporterHeroBox(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    count: Int,
    breakdown: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color.White.copy(alpha = 0.09f),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.displaySmall.copy(
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = Color.White
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = breakdown,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                color = tint.copy(alpha = 0.9f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
