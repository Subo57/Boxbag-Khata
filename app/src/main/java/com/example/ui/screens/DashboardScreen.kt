package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.BusinessProfile
import com.example.data.model.KhataEntryMode
import com.example.data.model.MovementType
import com.example.data.model.StockEntry
import com.example.data.model.StoreTotals
import com.example.ui.KhataUiState
import com.example.ui.components.StockEntryCard
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalKhataColors

@Composable
fun DashboardScreen(
    uiState: KhataUiState,
    onQuickAdd: (MovementType) -> Unit,
    onEntryClick: (StockEntry) -> Unit,
    onOpenRegister: () -> Unit,
    onOpenTransports: () -> Unit,
    onOpenParties: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenReset: () -> Unit,
    onEntryModeChange: (KhataEntryMode) -> Unit,
    onOpenImport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val khataColors = LocalKhataColors.current
    val recentEntries = remember(uiState.entries) { uiState.entries.take(8) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Store Header + Offline Pill
            item {
                StoreHeaderRow(
                    profile = uiState.profile,
                    hasFolder = uiState.profile.hasLinkedFolder && uiState.hasValidFolderPermission,
                    onOpenStorage = onOpenStorage
                )
            }

            // Total Movement Overview Hero Card (Given OUT vs Received IN - No Net Stock)
            item {
                StoreMovementOverviewCard(
                    totals = uiState.totals,
                    transporterCount = uiState.transporters.size,
                    profile = uiState.profile,
                    onOpenMonthlyTransports = onOpenTransports,
                    onOpenMonthlyParties = onOpenParties
                )
            }

            // Register Mode Selector: Transports Only vs Transports + Billing Parties
            item {
                EntryModeSelectorCard(
                    currentMode = uiState.profile.entryMode,
                    onModeSelected = onEntryModeChange,
                    onOpenImport = onOpenImport
                )
            }

            // Big Tactile Quick IN / Quick OUT Action Buttons
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = { onQuickAdd(MovementType.IN) },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = khataColors.stockIn,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(vertical = 15.dp, horizontal = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_stock_in_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowDownward,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_stock_in),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }

                    Button(
                        onClick = { onQuickAdd(MovementType.OUT) },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = khataColors.stockOut,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(vertical = 15.dp, horizontal = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_stock_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowUpward,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_stock_out),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }

            // Device Storage Folder Status / CTA Banner
            item {
                DeviceFolderStatusCard(
                    profile = uiState.profile,
                    hasPermission = uiState.hasValidFolderPermission,
                    onOpenStorage = onOpenStorage
                )
            }

            // Today's Movement Summary Header + Single Reset Button (Daily / Weekly / Monthly / Yearly)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Today's Summary",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        OutlinedButton(
                            onClick = onOpenReset,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("reset_period_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.RestartAlt,
                                contentDescription = "Reset options",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Reset",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    TodaySummaryRow(
                        totals = uiState.totals,
                        profile = uiState.profile
                    )
                }
            }

            // Recent Movements Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recent Movements",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (uiState.entries.isNotEmpty()) {
                        TextButton(
                            onClick = onOpenRegister,
                            modifier = Modifier.testTag("view_all_register_button")
                        ) {
                            Text("View All (${uiState.entries.size})")
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Empty State or Entries List
            if (recentEntries.isEmpty()) {
                item {
                    EmptyStoreWelcomeCard(
                        profile = uiState.profile,
                        onFirstEntry = { onQuickAdd(MovementType.IN) }
                    )
                }
            } else {
                items(
                    items = recentEntries,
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

@Composable
private fun StoreHeaderRow(
    profile: BusinessProfile,
    hasFolder: Boolean,
    onOpenStorage: () -> Unit
) {
    val khataColors = LocalKhataColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = profile.storeName,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildString {
                    append(profile.businessType)
                    if (profile.city.isNotBlank()) {
                        append(" · ")
                        append(profile.city)
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
            color = if (hasFolder) khataColors.stockInContainer else MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .clickable(onClick = onOpenStorage)
                .testTag("offline_status_pill")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(
                    imageVector = if (hasFolder) Icons.Default.Verified else Icons.Default.CloudOff,
                    contentDescription = stringResource(R.string.offline_badge),
                    tint = if (hasFolder) khataColors.stockIn else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = if (hasFolder) "Offline · Saved" else "100% Offline",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (hasFolder) khataColors.stockIn else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StoreMovementOverviewCard(
    totals: StoreTotals,
    transporterCount: Int,
    profile: BusinessProfile,
    onOpenMonthlyTransports: () -> Unit,
    onOpenMonthlyParties: () -> Unit
) {
    val khataColors = LocalKhataColors.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(khataColors.heroStart, khataColors.heroEnd)
                )
            )
            .drawWithCache {
                val lineColor = Color.White.copy(alpha = 0.05f)
                val step = 28.dp.toPx()
                onDrawBehind {
                    var y = step
                    while (y < size.height) {
                        drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                        y += step
                    }
                }
            }
            .padding(20.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "TOTAL MOVEMENT REGISTER",
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 1.1.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color.White.copy(alpha = 0.75f)
                )
                if (profile.entryMode == KhataEntryMode.TRANSPORTS_WITH_PARTIES) {
                    Surface(
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenMonthlyParties)
                            .testTag("hero_parties_chip")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.People,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${totals.uniqueParties} Parties",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MovementDirectionTile(
                    icon = Icons.Default.ArrowUpward,
                    title = "GIVEN (OUT)",
                    boxLabel = profile.boxLabel,
                    bagLabel = profile.bagLabel,
                    boxCount = totals.totalBoxesOut,
                    bagCount = totals.totalBagsOut,
                    accentTint = Color(0xFFFF9E7D),
                    modifier = Modifier.weight(1f)
                )
                MovementDirectionTile(
                    icon = Icons.Default.ArrowDownward,
                    title = "RECEIVED (IN)",
                    boxLabel = profile.boxLabel,
                    bagLabel = profile.bagLabel,
                    boxCount = totals.totalBoxesIn,
                    bagCount = totals.totalBagsIn,
                    accentTint = Color(0xFF69E6C0),
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = Color.White.copy(alpha = 0.13f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenMonthlyTransports)
                        .testTag("dashboard_monthly_transport_totals_cta")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Transports ($transporterCount)",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color(0xFFFFC266),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Open monthly transport totals",
                            tint = Color(0xFFFFC266),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (profile.entryMode == KhataEntryMode.TRANSPORTS_WITH_PARTIES) {
                    Surface(
                        color = Color.White.copy(alpha = 0.13f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenMonthlyParties)
                            .testTag("dashboard_monthly_party_totals_cta")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Party Totals",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Color(0xFF69E6C0),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Open monthly party totals",
                                tint = Color(0xFF69E6C0),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MovementDirectionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    boxLabel: String,
    bagLabel: String,
    boxCount: Int,
    bagCount: Int,
    accentTint: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(Color.White.copy(alpha = 0.09f), RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accentTint,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    ),
                    color = accentTint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Inventory2,
                        contentDescription = boxLabel,
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = boxLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = boxCount.toString(),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color.White
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.ShoppingBag,
                        contentDescription = bagLabel,
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = bagLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = bagCount.toString(),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color.White
                )
            }
        }
    }

@Composable
private fun DeviceFolderStatusCard(
    profile: BusinessProfile,
    hasPermission: Boolean,
    onOpenStorage: () -> Unit
) {
    val khataColors = LocalKhataColors.current
    val linked = profile.hasLinkedFolder && hasPermission

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (linked) khataColors.stockInContainer.copy(alpha = 0.65f) else khataColors.boxContainer.copy(alpha = 0.8f),
        border = BorderStroke(
            1.dp,
            if (linked) khataColors.stockIn.copy(alpha = 0.28f) else khataColors.boxAccent.copy(alpha = 0.35f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenStorage)
            .testTag("device_folder_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (linked) khataColors.stockIn else khataColors.boxAccent)
            ) {
                Icon(
                    imageVector = if (linked) Icons.Default.Folder else Icons.Default.FolderOpen,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (linked) "Saving to Your Device Folder" else "Choose Your Device Storage Folder",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (linked) {
                        profile.storageFolderDisplay
                    } else {
                        "Pick any folder on phone or SD card to auto-save CSV & JSON backup"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun TodaySummaryRow(
    totals: StoreTotals,
    profile: BusinessProfile
) {
    val khataColors = LocalKhataColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            Text(
                text = "TODAY IN",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = khataColors.stockIn
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "${totals.todayBoxesIn} ${profile.boxLabel}",
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "${totals.todayBagsIn} ${profile.bagLabel}",
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            Text(
                text = "TODAY OUT",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = khataColors.stockOut
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "${totals.todayBoxesOut} ${profile.boxLabel}",
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "${totals.todayBagsOut} ${profile.bagLabel}",
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EmptyStoreWelcomeCard(
    profile: BusinessProfile,
    onFirstEntry: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(16.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_store_banner_1797317545077),
                contentDescription = stringResource(R.string.cd_store_banner),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(175.dp)
                    .clip(RoundedCornerShape(14.dp))
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Your Offline Khata is Ready",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (profile.entryMode == KhataEntryMode.TRANSPORTS_ONLY) {
                    "Log ${profile.boxLabel.lowercase()} and ${profile.bagLabel.lowercase()} moving IN or OUT directly by transporter name. Works 100% without internet."
                } else {
                    "Log ${profile.boxLabel.lowercase()} and ${profile.bagLabel.lowercase()} moving IN or OUT with customer name and transport details. Works 100% without internet."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = onFirstEntry,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("empty_state_add_button")
            ) {
                Icon(Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Record First Stock IN Entry")
            }
        }
    }
}

@Composable
private fun EntryModeSelectorCard(
    currentMode: KhataEntryMode,
    onModeSelected: (KhataEntryMode) -> Unit,
    onOpenImport: () -> Unit
) {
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Register Mode",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(
                    onClick = onOpenImport,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("dashboard_import_names_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.UploadFile,
                        contentDescription = "Import transports or parties",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Import Names")
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModeOptionPill(
                    selected = currentMode == KhataEntryMode.TRANSPORTS_ONLY,
                    label = "Transports Only",
                    icon = Icons.Default.LocalShipping,
                    onClick = { onModeSelected(KhataEntryMode.TRANSPORTS_ONLY) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("dashboard_mode_transports_only")
                )
                ModeOptionPill(
                    selected = currentMode == KhataEntryMode.TRANSPORTS_WITH_PARTIES,
                    label = "Transports + Parties",
                    icon = Icons.Default.People,
                    onClick = { onModeSelected(KhataEntryMode.TRANSPORTS_WITH_PARTIES) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("dashboard_mode_transports_parties")
                )
            }
        }
    }
}

@Composable
private fun ModeOptionPill(
    selected: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
