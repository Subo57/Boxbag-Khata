package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.BusinessProfile
import com.example.data.model.MovementType
import com.example.data.model.PartySummary
import com.example.data.model.StockEntry
import com.example.data.model.TransporterSummary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalKhataColors

private data class PartyRowDraft(
    val rowId: Int,
    val partyName: String = "",
    val partyPhone: String = "",
    val partyCity: String = "",
    val boxText: String = "",
    val bagText: String = ""
) {
    val boxCount: Int get() = boxText.toIntOrNull()?.coerceAtLeast(0) ?: 0
    val bagCount: Int get() = bagText.toIntOrNull()?.coerceAtLeast(0) ?: 0
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditEntrySheet(
    initialType: MovementType,
    existingEntry: StockEntry?,
    prefilledParty: PartySummary?,
    prefilledTransporter: String?,
    existingParties: List<PartySummary>,
    existingTransporters: List<TransporterSummary>,
    profile: BusinessProfile,
    onDismiss: () -> Unit,
    onSaveEntries: (List<StockEntry>) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val khataColors = LocalKhataColors.current

    var movementType by remember(existingEntry, initialType) {
        mutableStateOf(existingEntry?.type ?: initialType)
    }
    var transportName by remember(existingEntry, prefilledTransporter) {
        mutableStateOf(existingEntry?.transportName ?: prefilledTransporter ?: "")
    }

    var nextRowId by remember { mutableIntStateOf(2) }
    var partyRows by remember(existingEntry, prefilledParty) {
        mutableStateOf(
            listOf(
                PartyRowDraft(
                    rowId = 1,
                    partyName = existingEntry?.customerName ?: prefilledParty?.customerName ?: "",
                    partyPhone = existingEntry?.customerPhone ?: prefilledParty?.customerPhone ?: "",
                    partyCity = existingEntry?.customerCity ?: prefilledParty?.customerCity ?: "",
                    boxText = existingEntry?.boxCount?.takeIf { it > 0 }?.toString() ?: "",
                    bagText = existingEntry?.bagCount?.takeIf { it > 0 }?.toString() ?: ""
                )
            )
        )
    }
    var activeRowId by remember { mutableIntStateOf(1) }

    var vehicleNumber by remember(existingEntry) {
        mutableStateOf(existingEntry?.vehicleNumber ?: "")
    }
    var lrNumber by remember(existingEntry) {
        mutableStateOf(existingEntry?.lrNumber ?: "")
    }
    var notes by remember(existingEntry) {
        mutableStateOf(existingEntry?.notes ?: "")
    }
    var showMoreDetails by remember(existingEntry) {
        mutableStateOf(
            existingEntry != null && (
                existingEntry.customerPhone.isNotBlank() ||
                    existingEntry.customerCity.isNotBlank() ||
                    existingEntry.vehicleNumber.isNotBlank() ||
                    existingEntry.lrNumber.isNotBlank() ||
                    existingEntry.notes.isNotBlank()
                )
        )
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    val totalBoxes = partyRows.sumOf { it.boxCount }
    val totalBags = partyRows.sumOf { it.bagCount }
    val totalUnits = totalBoxes + totalBags

    val matchingTransporters = remember(transportName, existingTransporters) {
        val q = transportName.trim().lowercase()
        if (q.isEmpty()) {
            existingTransporters.take(6)
        } else {
            existingTransporters.filter {
                it.transportName.lowercase().contains(q) &&
                    !it.transportName.equals(transportName.trim(), ignoreCase = true)
            }.take(5)
        }
    }

    val activeRow = partyRows.firstOrNull { it.rowId == activeRowId } ?: partyRows.first()
    val matchingParties = remember(activeRow.partyName, existingParties) {
        val q = activeRow.partyName.trim().lowercase()
        if (q.isEmpty()) {
            existingParties.take(6)
        } else {
            existingParties.filter {
                it.customerName.lowercase().contains(q) &&
                    !it.customerName.equals(activeRow.partyName.trim(), ignoreCase = true)
            }.take(5)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Sheet Title Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (existingEntry != null) "Edit Dispatch / Entry" else "New Dispatch / Stock Entry",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.cd_close)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // OUT vs IN Segmented Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MovementToggleOption(
                    selected = movementType == MovementType.OUT,
                    label = "Stock OUT (Given)",
                    icon = Icons.Default.ArrowUpward,
                    activeColor = khataColors.stockOut,
                    activeContainer = khataColors.stockOutContainer,
                    onClick = { movementType = MovementType.OUT },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("toggle_stock_out")
                )
                MovementToggleOption(
                    selected = movementType == MovementType.IN,
                    label = "Stock IN (Received)",
                    icon = Icons.Default.ArrowDownward,
                    activeColor = khataColors.stockIn,
                    activeContainer = khataColors.stockInContainer,
                    onClick = { movementType = MovementType.IN },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("toggle_stock_in")
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Transporter Name (Always Visible First-Class Field)
            OutlinedTextField(
                value = transportName,
                onValueChange = {
                    transportName = it
                    validationError = null
                },
                label = { Text("Transporter Name") },
                placeholder = { Text("e.g. VRL Transport, Patel Roadways, Local Tempo") },
                leadingIcon = {
                    Icon(
                        Icons.Default.LocalShipping,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("transporter_name_input")
            )

            if (matchingTransporters.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    matchingTransporters.forEach { t ->
                        SuggestionChip(
                            onClick = { transportName = t.transportName },
                            icon = {
                                Icon(
                                    Icons.Default.LocalShipping,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            label = { Text(t.transportName) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Billing Party | Boxes | Bags Inline Table Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Column Headers matching "Billing Party -> Boxes | Bags" in a row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "BILLING PARTY *",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1.75f)
                        )
                        Row(
                            modifier = Modifier.weight(0.75f),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Inventory2,
                                contentDescription = null,
                                tint = khataColors.boxAccent,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = profile.boxLabel.uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = khataColors.boxAccent,
                                maxLines = 1
                            )
                        }
                        Row(
                            modifier = Modifier.weight(0.75f),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.ShoppingBag,
                                contentDescription = null,
                                tint = khataColors.bagAccent,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = profile.bagLabel.uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = khataColors.bagAccent,
                                maxLines = 1
                            )
                        }
                        if (partyRows.size > 1) {
                            Spacer(modifier = Modifier.width(32.dp))
                        }
                    }

                    partyRows.forEachIndexed { index, row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = row.partyName,
                                onValueChange = { updated ->
                                    activeRowId = row.rowId
                                    partyRows = partyRows.map {
                                        if (it.rowId == row.rowId) it.copy(partyName = updated) else it
                                    }
                                    validationError = null
                                },
                                placeholder = { Text("Party name") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1.75f)
                                    .testTag(if (index == 0) "customer_name_input" else "customer_name_input_$index")
                            )

                            OutlinedTextField(
                                value = row.boxText,
                                onValueChange = { raw ->
                                    activeRowId = row.rowId
                                    val digits = raw.filter { it.isDigit() }.take(5)
                                    partyRows = partyRows.map {
                                        if (it.rowId == row.rowId) it.copy(boxText = digits) else it
                                    }
                                    validationError = null
                                },
                                placeholder = {
                                    Text(
                                        text = "0",
                                        fontFamily = JetBrainsMonoFamily,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                ),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(0.75f)
                                    .testTag(if (index == 0) "box_qty_input" else "box_qty_input_$index")
                            )

                            OutlinedTextField(
                                value = row.bagText,
                                onValueChange = { raw ->
                                    activeRowId = row.rowId
                                    val digits = raw.filter { it.isDigit() }.take(5)
                                    partyRows = partyRows.map {
                                        if (it.rowId == row.rowId) it.copy(bagText = digits) else it
                                    }
                                    validationError = null
                                },
                                placeholder = {
                                    Text(
                                        text = "0",
                                        fontFamily = JetBrainsMonoFamily,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                ),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(0.75f)
                                    .testTag(if (index == 0) "bag_qty_input" else "bag_qty_input_$index")
                            )

                            if (partyRows.size > 1) {
                                IconButton(
                                    onClick = {
                                        val remaining = partyRows.filterNot { it.rowId == row.rowId }
                                        partyRows = remaining
                                        if (activeRowId == row.rowId) {
                                            activeRowId = remaining.first().rowId
                                        }
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Remove party row",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Quick saved Billing Party chips for the currently edited row
                    if (matchingParties.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            matchingParties.forEach { party ->
                                SuggestionChip(
                                    onClick = {
                                        partyRows = partyRows.map {
                                            if (it.rowId == activeRow.rowId) {
                                                it.copy(
                                                    partyName = party.customerName,
                                                    partyPhone = it.partyPhone.ifBlank { party.customerPhone },
                                                    partyCity = it.partyCity.ifBlank { party.customerCity }
                                                )
                                            } else {
                                                it
                                            }
                                        }
                                        validationError = null
                                    },
                                    label = { Text(party.customerName) }
                                )
                            }
                        }
                    }

                    // Add Another Billing Party Row under the same Transporter (for new entries)
                    if (existingEntry == null) {
                        OutlinedButton(
                            onClick = {
                                val newId = nextRowId++
                                partyRows = partyRows + PartyRowDraft(rowId = newId)
                                activeRowId = newId
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(vertical = 8.dp, horizontal = 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("add_party_row_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Another Billing Party (Same Transporter)")
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Live Grand Total Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Total: $totalBoxes ${profile.boxLabel} · $totalBags ${profile.bagLabel}",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "$totalUnits units",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Expandable Optional Details (Vehicle No, LR/Bilty, Phone, City, Remarks)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { showMoreDetails = !showMoreDetails }
                    .testTag("toggle_transport_details")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Notes,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Vehicle No., LR / Bilty, City & Notes (Optional)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Icon(
                        imageVector = if (showMoreDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null
                    )
                }
            }

            AnimatedVisibility(visible = showMoreDetails) {
                val firstRow = partyRows.first()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = vehicleNumber,
                            onValueChange = { vehicleNumber = it.uppercase() },
                            label = { Text("Vehicle No.") },
                            placeholder = { Text("MH-12-AB-1234") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = lrNumber,
                            onValueChange = { lrNumber = it },
                            label = { Text("LR / Bilty No.") },
                            placeholder = { Text("LR-4082") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (partyRows.size == 1) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = firstRow.partyPhone,
                                onValueChange = { phone ->
                                    partyRows = listOf(firstRow.copy(partyPhone = phone.take(15)))
                                },
                                label = { Text("Party Phone") },
                                placeholder = { Text("98XXXXXXXX") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = firstRow.partyCity,
                                onValueChange = { city ->
                                    partyRows = listOf(firstRow.copy(partyCity = city))
                                },
                                label = { Text("City / Mandi") },
                                placeholder = { Text("Surat, Indore...") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Goods / Remarks") },
                        placeholder = { Text("e.g. Cotton bales, Hardware cartons, Fragile") },
                        maxLines = 2,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (validationError != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = validationError!!,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            val saveColor = if (movementType == MovementType.IN) khataColors.stockIn else khataColors.stockOut
            Button(
                onClick = {
                    val invalidNameRow = partyRows.indexOfFirst { it.partyName.trim().isEmpty() }
                    val zeroQtyRow = partyRows.indexOfFirst { it.boxCount == 0 && it.bagCount == 0 }
                    when {
                        invalidNameRow >= 0 -> {
                            validationError = "Please enter the Billing Party Name for row ${invalidNameRow + 1}."
                        }
                        zeroQtyRow >= 0 -> {
                            validationError = "Enter at least 1 ${profile.boxLabel} or ${profile.bagLabel} for ${partyRows[zeroQtyRow].partyName.trim()}."
                        }
                        else -> {
                            val now = existingEntry?.timestampMillis ?: System.currentTimeMillis()
                            val entriesToSave = partyRows.mapIndexed { idx, row ->
                                StockEntry(
                                    id = if (idx == 0) existingEntry?.id ?: 0L else 0L,
                                    customerName = row.partyName.trim(),
                                    customerPhone = row.partyPhone.trim(),
                                    customerCity = row.partyCity.trim(),
                                    movementType = movementType.code,
                                    boxCount = row.boxCount,
                                    bagCount = row.bagCount,
                                    vehicleNumber = vehicleNumber.trim().uppercase(),
                                    lrNumber = lrNumber.trim(),
                                    transportName = transportName.trim(),
                                    notes = notes.trim(),
                                    timestampMillis = now
                                )
                            }
                            onSaveEntries(entriesToSave)
                        }
                    }
                },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = saveColor,
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(vertical = 15.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_entry_button")
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        existingEntry != null -> "Update ${movementType.displayLabel}"
                        partyRows.size > 1 -> "Save ${partyRows.size} Party Rows (${movementType.displayLabel})"
                        else -> "Save ${movementType.displayLabel}"
                    },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun MovementToggleOption(
    selected: Boolean,
    label: String,
    icon: ImageVector,
    activeColor: Color,
    activeContainer: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) activeContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) activeColor else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) activeColor else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
