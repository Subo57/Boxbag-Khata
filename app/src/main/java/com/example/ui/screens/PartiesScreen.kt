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
import androidx.compose.material.icons.filled.PeopleOutline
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
import com.example.data.model.PartyMonthlySummary
import com.example.data.model.PartySummary
import com.example.data.model.SavedParty
import com.example.data.model.StockEntry
import com.example.data.model.YearMonthKey
import com.example.data.repository.KhataRepository
import com.example.ui.KhataUiState
import com.example.ui.components.AutocompleteSuggestion
import com.example.ui.components.KhataDateFormatter
import com.example.ui.components.PartyAvatar
import com.example.ui.components.SearchSuggestionsDropdown
import com.example.ui.components.StockEntryCard
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalKhataColors

@Composable
fun PartiesScreen(
    uiState: KhataUiState,
    selectedPartyName: String?,
    onSelectParty: (String?) -> Unit,
    onQuickAddForParty: (PartySummary, MovementType) -> Unit,
    onEntryClick: (StockEntry) -> Unit,
    onShareMonthlyReport: (String, PartyMonthlySummary, List<StockEntry>) -> Unit,
    onOpenImport: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedMonth by remember { mutableStateOf(YearMonthKey.current()) }

    val activeParty = remember(selectedPartyName, uiState.parties) {
        selectedPartyName?.let { target ->
            uiState.parties.firstOrNull { it.customerName.equals(target, ignoreCase = true) }
        }
    }

    LaunchedEffect(selectedPartyName, activeParty) {
        if (selectedPartyName != null && activeParty == null) {
            onSelectParty(null)
        }
    }

    if (activeParty != null) {
        BackHandler { onSelectParty(null) }
        val allPartyEntries = remember(uiState.entries, activeParty.customerName) {
            uiState.entries.filter {
                it.customerName.trim().equals(activeParty.customerName.trim(), ignoreCase = true)
            }
        }
        PartyDetailView(
            party = activeParty,
            allPartyEntries = allPartyEntries,
            selectedMonth = selectedMonth,
            onMonthChange = { selectedMonth = it },
            profile = uiState.profile,
            onBack = { onSelectParty(null) },
            onQuickAdd = { type -> onQuickAddForParty(activeParty, type) },
            onEntryClick = onEntryClick,
            onShareMonthlyReport = { summary, monthEntries ->
                onShareMonthlyReport(activeParty.customerName, summary, monthEntries)
            },
            modifier = modifier
        )
    } else {
        PartiesListView(
            allEntries = uiState.entries,
            allParties = uiState.parties,
            rememberedParties = uiState.rememberedParties,
            selectedMonth = selectedMonth,
            onMonthChange = { selectedMonth = it },
            profile = uiState.profile,
            onPartyClick = { onSelectParty(it.customerName) },
            onOpenImport = onOpenImport,
            modifier = modifier
        )
    }
}

@Composable
private fun PartiesListView(
    allEntries: List<StockEntry>,
    allParties: List<PartySummary>,
    rememberedParties: List<SavedParty>,
    selectedMonth: YearMonthKey,
    onMonthChange: (YearMonthKey) -> Unit,
    profile: BusinessProfile,
    onPartyClick: (PartySummary) -> Unit,
    onOpenImport: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchText by remember { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    var filterByMonth by remember { mutableStateOf(true) }
    val focusManager = LocalFocusManager.current

    val partySuggestions = remember(searchText, rememberedParties) {
        if (searchText.isBlank()) {
            emptyList()
        } else {
            KhataRepository.searchParties(
                parties = rememberedParties,
                query = searchText,
                limit = 6,
                excludeExactMatch = true
            ).map { party ->
                AutocompleteSuggestion(
                    title = party.displayName,
                    subtitle = listOfNotNull(
                        party.city.takeIf { it.isNotBlank() },
                        party.phone.takeIf { it.isNotBlank() }
                    ).joinToString(" · "),
                    badge = "Party",
                    isTransporter = false
                )
            }
        }
    }

    val displayedParties = remember(allEntries, allParties, filterByMonth, selectedMonth, searchText) {
        val baseList = if (!filterByMonth) {
            allParties
        } else {
            val monthMap = KhataRepository.computePartySummaryForMonth(allEntries, selectedMonth)
                .associateBy { it.customerName.trim().lowercase() }
            allParties.map { p ->
                monthMap[p.customerName.trim().lowercase()] ?: p.copy(
                    boxesIn = 0,
                    boxesOut = 0,
                    bagsIn = 0,
                    bagsOut = 0,
                    entryCount = 0
                )
            }.sortedWith(
                compareByDescending<PartySummary> { it.totalOutUnits }
                    .thenByDescending { it.entryCount }
                    .thenBy { it.customerName.lowercase() }
            )
        }
        val q = searchText.trim().lowercase()
        if (q.isEmpty()) baseList
        else baseList.filter {
            it.customerName.lowercase().contains(q) ||
                it.customerCity.lowercase().contains(q) ||
                it.customerPhone.lowercase().contains(q)
        }
    }

    val totalBoxesGivenInView = remember(displayedParties) { displayedParties.sumOf { it.boxesOut } }
    val totalBagsGivenInView = remember(displayedParties) { displayedParties.sumOf { it.bagsOut } }
    val periodLabel = remember(filterByMonth, selectedMonth) {
        if (filterByMonth) selectedMonth.formatLabel() else "All Time"
    }
    val khataColors = LocalKhataColors.current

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
                            text = "Party Monthly Totals",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Tap any party to view & share monthly ${profile.boxLabel.lowercase()} & ${profile.bagLabel.lowercase()} given",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onOpenImport,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("parties_import_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.UploadFile,
                            contentDescription = "Import parties",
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
                                modifier = Modifier.testTag("parties_filter_monthly")
                            )
                            FilterChip(
                                selected = !filterByMonth,
                                onClick = { filterByMonth = false },
                                label = { Text("All Time") },
                                modifier = Modifier.testTag("parties_filter_all_time")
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
                                    modifier = Modifier.testTag("parties_prev_month")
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
                                        text = "Given: $totalBoxesGivenInView ${profile.boxLabel} · $totalBagsGivenInView ${profile.bagLabel}",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = JetBrainsMonoFamily,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = khataColors.stockOut
                                    )
                                }
                                IconButton(
                                    onClick = { onMonthChange(selectedMonth.next()) },
                                    modifier = Modifier.testTag("parties_next_month")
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
                        placeholder = { Text("Search party name, city, or phone...") },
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
                            .testTag("party_search_input")
                    )
                    SearchSuggestionsDropdown(
                        visible = searchFocused && searchText.isNotBlank(),
                        query = searchText,
                        suggestions = partySuggestions,
                        onSelect = { selected ->
                            searchText = selected.title
                            searchFocused = false
                            focusManager.clearFocus()
                        }
                    )
                }
            }

            if (displayedParties.isEmpty()) {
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
                                imageVector = Icons.Default.PeopleOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = if (allParties.isEmpty()) "No Parties Recorded Yet" else "No Matching Parties",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (allParties.isEmpty()) {
                                    "Parties automatically appear here whenever you record a Stock IN or Stock OUT entry."
                                } else {
                                    "Try searching with a different customer name or city."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(
                    items = displayedParties,
                    key = { it.customerName.lowercase() },
                    contentType = { "party_card" }
                ) { party ->
                    PartySummaryCard(
                        party = party,
                        periodLabel = periodLabel,
                        profile = profile,
                        onClick = { onPartyClick(party) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }
}

@Composable
private fun PartySummaryCard(
    party: PartySummary,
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
            .testTag("party_card_${party.customerName}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PartyAvatar(name = party.customerName)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = party.customerName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append("$periodLabel · ${party.entryCount} slips")
                        if (party.customerCity.isNotBlank()) append(" · ${party.customerCity}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "View monthly details",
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
            PartyDirectionBox(
                title = "GIVEN (OUT)",
                boxLabel = profile.boxLabel,
                bagLabel = profile.bagLabel,
                boxCount = party.boxesOut,
                bagCount = party.bagsOut,
                accentColor = khataColors.stockOut,
                containerColor = khataColors.stockOutContainer.copy(alpha = 0.7f),
                modifier = Modifier.weight(1f)
            )
            PartyDirectionBox(
                title = "RECEIVED (IN)",
                boxLabel = profile.boxLabel,
                bagLabel = profile.bagLabel,
                boxCount = party.boxesIn,
                bagCount = party.bagsIn,
                accentColor = khataColors.stockIn,
                containerColor = khataColors.stockInContainer.copy(alpha = 0.65f),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun PartyDirectionBox(
    title: String,
    boxLabel: String,
    bagLabel: String,
    boxCount: Int,
    bagCount: Int,
    accentColor: Color,
    containerColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(containerColor, RoundedCornerShape(12.dp))
            .padding(10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = accentColor
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "$boxCount $boxLabel · $bagCount $bagLabel",
            style = MaterialTheme.typography.titleSmall.copy(
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PartyDetailView(
    party: PartySummary,
    allPartyEntries: List<StockEntry>,
    selectedMonth: YearMonthKey,
    onMonthChange: (YearMonthKey) -> Unit,
    profile: BusinessProfile,
    onBack: () -> Unit,
    onQuickAdd: (MovementType) -> Unit,
    onEntryClick: (StockEntry) -> Unit,
    onShareMonthlyReport: (PartyMonthlySummary, List<StockEntry>) -> Unit,
    modifier: Modifier = Modifier
) {
    val khataColors = LocalKhataColors.current

    val monthlyBreakdowns = remember(allPartyEntries, party.customerName) {
        KhataRepository.computePartyMonthlySummaries(allPartyEntries, party.customerName)
    }

    var showOnlyOutInHistory by remember { mutableStateOf(false) }

    val selectedMonthSummary = remember(monthlyBreakdowns, selectedMonth) {
        monthlyBreakdowns.firstOrNull { it.yearMonth == selectedMonth }
            ?: PartyMonthlySummary(yearMonth = selectedMonth)
    }

    val selectedMonthEntries = remember(allPartyEntries, selectedMonth) {
        allPartyEntries.filter { YearMonthKey.fromMillis(it.timestampMillis) == selectedMonth }
    }

    val displayedMonthEntries = remember(selectedMonthEntries, showOnlyOutInHistory) {
        if (showOnlyOutInHistory) {
            selectedMonthEntries.filter { it.type == MovementType.OUT }
        } else {
            selectedMonthEntries
        }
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
            // Top Bar with Back Arrow + Party Info
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("party_detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = party.customerName,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sub = listOfNotNull(
                            party.customerCity.takeIf { it.isNotBlank() },
                            party.customerPhone.takeIf { it.isNotBlank() }
                        ).joinToString(" · ")
                        if (sub.isNotBlank()) {
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Monthly Given (OUT) Total Hero Card for this Specific Party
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
                        // Month Switcher Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { onMonthChange(selectedMonth.previous()) },
                                modifier = Modifier.testTag("party_detail_prev_month")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "Previous month",
                                    tint = Color.White
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "MONTHLY GIVEN (OUT) TOTAL",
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
                                modifier = Modifier.testTag("party_detail_next_month")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Next month",
                                    tint = Color.White
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Big Boxes Given & Bags Given Counters
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MonthlyHeroStatBox(
                                icon = Icons.Default.Inventory2,
                                label = "${profile.boxLabel} Given",
                                count = selectedMonthSummary.boxesOut,
                                tint = Color(0xFFFFC266),
                                modifier = Modifier.weight(1f)
                            )
                            MonthlyHeroStatBox(
                                icon = Icons.Default.ShoppingBag,
                                label = "${profile.bagLabel} Given",
                                count = selectedMonthSummary.bagsOut,
                                tint = Color(0xFFFF9E7D),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Total Given: ${selectedMonthSummary.totalGivenUnits} units (${selectedMonthSummary.outEntryCount} slips)",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = Color.White
                                )
                                Text(
                                    text = "Received (IN) in ${selectedMonth.formatLabel()}: ${selectedMonthSummary.boxesIn} ${profile.boxLabel}, ${selectedMonthSummary.bagsIn} ${profile.bagLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF69E6C0)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        OutlinedButton(
                            onClick = {
                                onShareMonthlyReport(selectedMonthSummary, selectedMonthEntries)
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("share_monthly_statement_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Share ${selectedMonth.formatLabel()} Total Statement")
                        }
                    }
                }
            }

            // Quick Actions for this Party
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
                            .testTag("party_quick_out")
                    ) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Give (OUT)")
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
                            .testTag("party_quick_in")
                    ) {
                        Icon(Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Receive (IN)")
                    }
                }
            }

            // Month-by-Month Breakdown for this Party
            if (monthlyBreakdowns.isNotEmpty()) {
                item {
                    Text(
                        text = "Month-by-Month Given Totals",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                items(monthlyBreakdowns, key = { "${it.yearMonth.year}-${it.yearMonth.month}" }) { monthRow ->
                    val isSelected = monthRow.yearMonth == selectedMonth
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) khataColors.stockOutContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) khataColors.stockOut else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onMonthChange(monthRow.yearMonth) }
                            .testTag("month_row_${monthRow.yearMonth.year}_${monthRow.yearMonth.month}")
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
                                    text = "${monthRow.outEntryCount} OUT slips · ${monthRow.inEntryCount} IN slips",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "${monthRow.boxesOut} ${profile.boxLabel} · ${monthRow.bagsOut} ${profile.bagLabel}",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = khataColors.stockOut
                                )
                                Text(
                                    text = "${monthRow.totalGivenUnits} total given",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Entries Header for Selected Month
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${selectedMonth.formatLabel()} Entries (${displayedMonthEntries.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    FilterChip(
                        selected = showOnlyOutInHistory,
                        onClick = { showOnlyOutInHistory = !showOnlyOutInHistory },
                        label = { Text("Only Given (OUT)") },
                        modifier = Modifier.testTag("party_only_out_chip")
                    )
                }
            }

            if (displayedMonthEntries.isEmpty()) {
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
                                text = "No entries for ${selectedMonth.formatFullLabel()}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Use the < > arrows above to check another month or tap Give (OUT) to record a dispatch.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(
                    items = displayedMonthEntries,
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
private fun MonthlyHeroStatBox(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    count: Int,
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
        }
    }
}
