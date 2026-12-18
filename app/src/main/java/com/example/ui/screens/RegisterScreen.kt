package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.MovementType
import com.example.data.model.StockEntry
import com.example.data.repository.KhataRepository
import com.example.ui.DateRangeFilter
import com.example.ui.KhataUiState
import com.example.ui.MovementFilter
import com.example.ui.components.AutocompleteSuggestion
import com.example.ui.components.SearchSuggestionsDropdown
import com.example.ui.components.StockEntryCard
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalKhataColors

@Composable
fun RegisterScreen(
    uiState: KhataUiState,
    onSearchChange: (String) -> Unit,
    onMovementFilterChange: (MovementFilter) -> Unit,
    onDateFilterChange: (DateRangeFilter) -> Unit,
    onEntryClick: (StockEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val khataColors = LocalKhataColors.current
    val focusManager = LocalFocusManager.current
    var searchFocused by remember { mutableStateOf(false) }

    val searchSuggestions = remember(
        uiState.searchQuery,
        uiState.rememberedParties,
        uiState.rememberedTransporters
    ) {
        if (uiState.searchQuery.isBlank()) {
            emptyList()
        } else {
            val partyMatches = KhataRepository.searchParties(
                parties = uiState.rememberedParties,
                query = uiState.searchQuery,
                limit = 4,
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
            val transporterMatches = KhataRepository.searchTransporters(
                transporters = uiState.rememberedTransporters,
                query = uiState.searchQuery,
                limit = 4,
                excludeExactMatch = true
            ).map { transporter ->
                AutocompleteSuggestion(
                    title = transporter.displayName,
                    badge = "Transport",
                    isTransporter = true
                )
            }
            partyMatches + transporterMatches
        }
    }

    val filteredTotals = remember(uiState.filteredEntries) {
        var bIn = 0
        var bOut = 0
        var bagIn = 0
        var bagOut = 0
        uiState.filteredEntries.forEach { e ->
            if (e.type == MovementType.IN) {
                bIn += e.boxCount
                bagIn += e.bagCount
            } else {
                bOut += e.boxCount
                bagOut += e.bagCount
            }
        }
        intArrayOf(bIn, bOut, bagIn, bagOut)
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
                Column {
                    Text(
                        text = "Stock Register",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Showing ${uiState.filteredEntries.size} of ${uiState.entries.size} recorded slips",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Search Field with live remembered Party & Transporter autocomplete
            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text("Search party, transporter, vehicle, LR no...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = stringResource(R.string.cd_search)) },
                        trailingIcon = {
                            if (uiState.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_clear_search))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { searchFocused = it.isFocused }
                            .testTag("register_search_input")
                    )
                    SearchSuggestionsDropdown(
                        visible = searchFocused && uiState.searchQuery.isNotBlank(),
                        query = uiState.searchQuery,
                        suggestions = searchSuggestions,
                        onSelect = { selected ->
                            onSearchChange(selected.title)
                            searchFocused = false
                            focusManager.clearFocus()
                        }
                    )
                }
            }

            // Filter Chips Row (Movement + Date)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MovementFilter.entries.forEach { filter ->
                            FilterChip(
                                selected = uiState.movementFilter == filter,
                                onClick = { onMovementFilterChange(filter) },
                                label = { Text(filter.label) },
                                modifier = Modifier.testTag("filter_movement_${filter.name.lowercase()}")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DateRangeFilter.entries.forEach { range ->
                            FilterChip(
                                selected = uiState.dateRangeFilter == range,
                                onClick = { onDateFilterChange(range) },
                                label = { Text(range.label) },
                                modifier = Modifier.testTag("filter_date_${range.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // Dynamic Filtered Summary Strip
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "FILTERED IN",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = khataColors.stockIn
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${filteredTotals[0]} ${uiState.profile.boxLabel} · ${filteredTotals[2]} ${uiState.profile.bagLabel}",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                text = "FILTERED OUT",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = khataColors.stockOut
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${filteredTotals[1]} ${uiState.profile.boxLabel} · ${filteredTotals[3]} ${uiState.profile.bagLabel}",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Entries List or Empty State
            if (uiState.filteredEntries.isEmpty()) {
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
                                imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "No Entries Match",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Clear filters or tap + to add a new box & bag transport entry.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(
                    items = uiState.filteredEntries,
                    key = { it.id },
                    contentType = { "entry_card" }
                ) { entry ->
                    StockEntryCard(
                        entry = entry,
                        profile = uiState.profile,
                        onClick = { onEntryClick(entry) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }
}
