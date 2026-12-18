package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.BusinessProfile
import com.example.data.model.MovementType
import com.example.data.model.StockEntry
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalKhataColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val CardShape16 = RoundedCornerShape(16.dp)
private val CardShape14 = RoundedCornerShape(14.dp)
private val ChipShape10 = RoundedCornerShape(10.dp)
private val BadgeShape8 = RoundedCornerShape(8.dp)
private val TagShape6 = RoundedCornerShape(6.dp)

object KhataDateFormatter {
    private val nowCalThreadLocal = ThreadLocal.withInitial { Calendar.getInstance() }
    private val targetCalThreadLocal = ThreadLocal.withInitial { Calendar.getInstance() }
    private val timeFmtThreadLocal = ThreadLocal<Pair<Locale, SimpleDateFormat>>()
    private val dateTimeFmtThreadLocal = ThreadLocal<Pair<Locale, SimpleDateFormat>>()
    private val shortFmtThreadLocal = ThreadLocal<Pair<Locale, SimpleDateFormat>>()
    private val dateOnlyFmtThreadLocal = ThreadLocal<Pair<Locale, SimpleDateFormat>>()

    private fun getFormatter(
        holder: ThreadLocal<Pair<Locale, SimpleDateFormat>>,
        pattern: String
    ): SimpleDateFormat {
        val locale = Locale.getDefault()
        val cached = holder.get()
        if (cached != null && cached.first == locale) return cached.second
        val created = SimpleDateFormat(pattern, locale)
        holder.set(locale to created)
        return created
    }

    fun formatEntryTimestamp(millis: Long): String {
        val now = nowCalThreadLocal.get()!!.apply { timeInMillis = System.currentTimeMillis() }
        val target = targetCalThreadLocal.get()!!.apply { timeInMillis = millis }
        val isSameDay = now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
        val date = Date(millis)
        return if (isSameDay) {
            "Today, ${getFormatter(timeFmtThreadLocal, "hh:mm a").format(date)}"
        } else {
            getFormatter(dateTimeFmtThreadLocal, "dd MMM, hh:mm a").format(date)
        }
    }

    fun formatShortDate(millis: Long): String {
        if (millis <= 0L) return "Never"
        return getFormatter(shortFmtThreadLocal, "dd MMM yyyy, hh:mm a").format(Date(millis))
    }

    fun formatDateOnly(millis: Long): String {
        return getFormatter(dateOnlyFmtThreadLocal, "dd MMM yyyy").format(Date(millis))
    }
}

@Composable
fun MovementBadge(
    type: MovementType,
    modifier: Modifier = Modifier
) {
    val khataColors = LocalKhataColors.current
    val isIn = type == MovementType.IN
    val accent = if (isIn) khataColors.stockIn else khataColors.stockOut
    val container = if (isIn) khataColors.stockInContainer else khataColors.stockOutContainer

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .background(container, BadgeShape8)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = if (isIn) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
            contentDescription = type.displayLabel,
            tint = accent,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(3.dp))
        Text(
            text = if (isIn) "IN" else "OUT",
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                fontFamily = JetBrainsMonoFamily
            ),
            color = accent
        )
    }
}

@Composable
fun QuantityChip(
    label: String,
    count: Int,
    accentColor: Color,
    containerColor: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .background(containerColor, ChipShape10)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accentColor,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleSmall.copy(
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold
            ),
            color = accentColor
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = accentColor.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StockEntryCard(
    entry: StockEntry,
    profile: BusinessProfile,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val khataColors = LocalKhataColors.current
    val isIn = entry.type == MovementType.IN
    val stripeColor = if (isIn) khataColors.stockIn else khataColors.stockOut
    val formattedTime = remember(entry.timestampMillis) {
        KhataDateFormatter.formatEntryTimestamp(entry.timestampMillis)
    }
    val vehicleUpper = remember(entry.vehicleNumber) {
        entry.vehicleNumber.uppercase()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape16)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CardShape16)
            .clickable(onClick = onClick)
            .drawWithCache {
                val stripeWidthPx = 5.dp.toPx()
                onDrawBehind {
                    drawRect(
                        color = stripeColor,
                        size = Size(width = stripeWidthPx, height = size.height)
                    )
                }
            }
            .padding(start = 19.dp, end = 14.dp, top = 12.dp, bottom = 12.dp)
            .testTag("stock_entry_card_${entry.id}")
    ) {
        // Row 1: Billing Party + Transporter badge on left, IN/OUT badge on right
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val isTransportOnly = entry.customerName.isBlank()
                Text(
                    text = if (isTransportOnly) {
                        entry.transportName.ifBlank { "Direct Transport" }
                    } else {
                        entry.customerName
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isTransportOnly) {
                        Text(
                            text = "Transport Only",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.secondaryContainer, TagShape6)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    } else if (entry.transportName.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.primaryContainer, TagShape6)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocalShipping,
                                contentDescription = "Transporter",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = entry.transportName,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Text(
                        text = formattedTime,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            MovementBadge(type = entry.type)
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Row 2: Forward Quantities -> Boxes | Bags | Total
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            QuantityChip(
                label = profile.boxLabel,
                count = entry.boxCount,
                accentColor = khataColors.boxAccent,
                containerColor = khataColors.boxContainer,
                icon = Icons.Default.Inventory2
            )
            QuantityChip(
                label = profile.bagLabel,
                count = entry.bagCount,
                accentColor = khataColors.bagAccent,
                containerColor = khataColors.bagContainer,
                icon = Icons.Default.ShoppingBag
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "${entry.totalUnits} total",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        val hasExtraMeta = entry.vehicleNumber.isNotBlank() ||
            entry.lrNumber.isNotBlank() ||
            entry.customerCity.isNotBlank() ||
            entry.notes.isNotBlank()

        if (hasExtraMeta) {
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (entry.vehicleNumber.isNotBlank()) {
                    MetaTag(
                        icon = Icons.Default.LocalShipping,
                        text = vehicleUpper
                    )
                }
                if (entry.lrNumber.isNotBlank()) {
                    MetaTag(
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        text = "LR: ${entry.lrNumber}"
                    )
                }
                if (entry.customerCity.isNotBlank()) {
                    MetaTag(
                        icon = null,
                        text = entry.customerCity
                    )
                }
                if (entry.notes.isNotBlank()) {
                    Text(
                        text = entry.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun MetaTag(icon: ImageVector?, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceVariant, TagShape6)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = if (icon != null) JetBrainsMonoFamily else MaterialTheme.typography.labelSmall.fontFamily,
                fontSize = 11.sp
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun PartyAvatar(
    name: String,
    modifier: Modifier = Modifier
) {
    val initials = remember(name) {
        name.trim()
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "P" }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
    ) {
        Text(
            text = initials,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

@Immutable
data class AutocompleteSuggestion(
    val title: String,
    val subtitle: String = "",
    val badge: String = "",
    val isTransporter: Boolean = false
)

@Composable
fun SearchSuggestionsDropdown(
    visible: Boolean,
    query: String,
    suggestions: List<AutocompleteSuggestion>,
    onSelect: (AutocompleteSuggestion) -> Unit,
    modifier: Modifier = Modifier
) {
    val khataColors = LocalKhataColors.current
    AnimatedVisibility(
        visible = visible && suggestions.isNotEmpty(),
        modifier = modifier.fillMaxWidth()
    ) {
        Surface(
            shape = CardShape14,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .testTag("autocomplete_suggestions_dropdown")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                suggestions.forEachIndexed { index, item ->
                    val iconTint = if (item.isTransporter) MaterialTheme.colorScheme.primary else khataColors.stockOut
                    val badgeContainer = if (item.isTransporter) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        khataColors.boxContainer
                    }
                    val badgeTextColor = if (item.isTransporter) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        khataColors.boxAccent
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onSelect(item) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("suggestion_item_${item.title}")
                    ) {
                        Icon(
                            imageVector = if (item.isTransporter) Icons.Default.LocalShipping else Icons.Default.Person,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            HighlightedMatchText(
                                fullText = item.title,
                                query = query
                            )
                            if (item.subtitle.isNotBlank()) {
                                Text(
                                    text = item.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (item.badge.isNotBlank()) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = badgeContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = item.badge,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = badgeTextColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Default.NorthWest,
                            contentDescription = "Select ${item.title}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    if (index < suggestions.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun HighlightedMatchText(
    fullText: String,
    query: String
) {
    val trimmed = query.trim()
    val primaryColor = MaterialTheme.colorScheme.primary
    val annotated = buildAnnotatedString {
        if (trimmed.isEmpty()) {
            append(fullText)
        } else {
            val matchIndex = fullText.lowercase().indexOf(trimmed.lowercase())
            if (matchIndex < 0) {
                append(fullText)
            } else {
                append(fullText.substring(0, matchIndex))
                withStyle(
                    SpanStyle(
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryColor
                    )
                ) {
                    append(fullText.substring(matchIndex, matchIndex + trimmed.length))
                }
                append(fullText.substring(matchIndex + trimmed.length))
            }
        }
    }
    Text(
        text = annotated,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}
