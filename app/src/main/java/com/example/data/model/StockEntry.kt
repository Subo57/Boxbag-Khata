package com.example.data.model

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

enum class MovementType(val code: String, val displayLabel: String) {
    IN("IN", "Stock IN"),
    OUT("OUT", "Stock OUT");

    companion object {
        fun fromCode(code: String): MovementType =
            if (code.equals("OUT", ignoreCase = true)) OUT else IN
    }
}

enum class KhataEntryMode(
    val code: String,
    val label: String,
    val shortLabel: String,
    val description: String
) {
    TRANSPORTS_WITH_PARTIES(
        code = "TRANSPORTS_WITH_PARTIES",
        label = "Transports + Billing Parties",
        shortLabel = "Transports + Parties",
        description = "Record transporter along with one or more billing parties"
    ),
    TRANSPORTS_ONLY(
        code = "TRANSPORTS_ONLY",
        label = "Transports Only",
        shortLabel = "Transports Only",
        description = "Fast register tracking boxes & bags directly by transporter"
    );

    companion object {
        fun fromCode(code: String?): KhataEntryMode =
            if (code.equals(TRANSPORTS_ONLY.code, ignoreCase = true)) TRANSPORTS_ONLY
            else TRANSPORTS_WITH_PARTIES
    }
}

@Immutable
@Entity(
    tableName = "stock_entries",
    indices = [
        Index(value = ["customerName"]),
        Index(value = ["timestampMillis"])
    ]
)
data class StockEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val customerName: String,
    val customerPhone: String = "",
    val customerCity: String = "",
    val movementType: String = MovementType.IN.code,
    val boxCount: Int = 0,
    val bagCount: Int = 0,
    val vehicleNumber: String = "",
    val lrNumber: String = "",
    val transportName: String = "",
    val notes: String = "",
    val timestampMillis: Long = System.currentTimeMillis()
) {
    val type: MovementType
        get() = MovementType.fromCode(movementType)

    val totalUnits: Int
        get() = boxCount + bagCount
}

@Immutable
data class StoreTotals(
    val totalBoxesIn: Int = 0,
    val totalBoxesOut: Int = 0,
    val totalBagsIn: Int = 0,
    val totalBagsOut: Int = 0,
    val todayBoxesIn: Int = 0,
    val todayBoxesOut: Int = 0,
    val todayBagsIn: Int = 0,
    val todayBagsOut: Int = 0,
    val totalEntries: Int = 0,
    val uniqueParties: Int = 0
) {
    val totalGivenUnits: Int get() = totalBoxesOut + totalBagsOut
    val totalReceivedUnits: Int get() = totalBoxesIn + totalBagsIn
}

@Immutable
data class PartySummary(
    val customerName: String,
    val customerPhone: String,
    val customerCity: String,
    val boxesIn: Int,
    val boxesOut: Int,
    val bagsIn: Int,
    val bagsOut: Int,
    val entryCount: Int,
    val lastActivityMillis: Long
) {
    val totalInUnits: Int get() = boxesIn + bagsIn
    val totalOutUnits: Int get() = boxesOut + bagsOut
}

@Immutable
data class YearMonthKey(
    val year: Int,
    val month: Int // 0-indexed (Calendar.JANUARY = 0 .. Calendar.DECEMBER = 11)
) : Comparable<YearMonthKey> {

    override fun compareTo(other: YearMonthKey): Int {
        return if (year != other.year) year.compareTo(other.year) else month.compareTo(other.month)
    }

    fun previous(): YearMonthKey {
        return if (month == 0) YearMonthKey(year - 1, 11) else YearMonthKey(year, month - 1)
    }

    fun next(): YearMonthKey {
        return if (month == 11) YearMonthKey(year + 1, 0) else YearMonthKey(year, month + 1)
    }

    fun formatLabel(): String {
        val cal = calendarThreadLocal.get()!!
        cal.set(year, month, 1, 0, 0, 0)
        return getFormatter(shortMonthFmtThreadLocal, "MMM yyyy").format(cal.time)
    }

    fun formatFullLabel(): String {
        val cal = calendarThreadLocal.get()!!
        cal.set(year, month, 1, 0, 0, 0)
        return getFormatter(fullMonthFmtThreadLocal, "MMMM yyyy").format(cal.time)
    }

    companion object {
        private val calendarThreadLocal = ThreadLocal.withInitial { Calendar.getInstance() }
        private val shortMonthFmtThreadLocal = ThreadLocal<Pair<Locale, SimpleDateFormat>>()
        private val fullMonthFmtThreadLocal = ThreadLocal<Pair<Locale, SimpleDateFormat>>()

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

        fun current(): YearMonthKey {
            val cal = calendarThreadLocal.get()!!
            cal.timeInMillis = System.currentTimeMillis()
            return YearMonthKey(
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH)
            )
        }

        fun fromMillis(millis: Long): YearMonthKey {
            val cal = calendarThreadLocal.get()!!
            cal.timeInMillis = millis
            return YearMonthKey(
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH)
            )
        }
    }
}

@Immutable
data class PartyMonthlySummary(
    val yearMonth: YearMonthKey,
    val boxesOut: Int = 0,
    val bagsOut: Int = 0,
    val boxesIn: Int = 0,
    val bagsIn: Int = 0,
    val outEntryCount: Int = 0,
    val inEntryCount: Int = 0
) {
    val totalGivenUnits: Int get() = boxesOut + bagsOut
    val totalReceivedUnits: Int get() = boxesIn + bagsIn
    val totalEntryCount: Int get() = outEntryCount + inEntryCount
}

@Immutable
data class TransporterSummary(
    val transportName: String,
    val boxesOut: Int,
    val bagsOut: Int,
    val boxesIn: Int,
    val bagsIn: Int,
    val outEntryCount: Int,
    val inEntryCount: Int,
    val partyCount: Int,
    val lastActivityMillis: Long
) {
    val totalBoxes: Int get() = boxesOut + boxesIn
    val totalBags: Int get() = bagsOut + bagsIn
    val totalOutUnits: Int get() = boxesOut + bagsOut
    val totalInUnits: Int get() = boxesIn + bagsIn
    val totalUnits: Int get() = totalBoxes + totalBags
    val entryCount: Int get() = outEntryCount + inEntryCount
}

@Immutable
data class TransporterMonthlySummary(
    val yearMonth: YearMonthKey,
    val boxesOut: Int = 0,
    val bagsOut: Int = 0,
    val boxesIn: Int = 0,
    val bagsIn: Int = 0,
    val outEntryCount: Int = 0,
    val inEntryCount: Int = 0,
    val partyCount: Int = 0
) {
    val totalBoxes: Int get() = boxesOut + boxesIn
    val totalBags: Int get() = bagsOut + bagsIn
    val totalOutUnits: Int get() = boxesOut + bagsOut
    val totalInUnits: Int get() = boxesIn + bagsIn
    val totalUnits: Int get() = totalBoxes + totalBags
    val totalEntryCount: Int get() = outEntryCount + inEntryCount
}

@Immutable
data class TransporterPartyBreakdown(
    val partyName: String,
    val boxesOut: Int,
    val bagsOut: Int,
    val boxesIn: Int,
    val bagsIn: Int,
    val entryCount: Int
) {
    val totalBoxes: Int get() = boxesOut + boxesIn
    val totalBags: Int get() = bagsOut + bagsIn
}

@Immutable
data class BusinessProfile(
    val storeName: String = "My Store / Godown",
    val businessType: String = "Wholesale & Transport",
    val city: String = "",
    val boxLabel: String = "Boxes",
    val bagLabel: String = "Bags",
    val storageTreeUri: String = "",
    val storageFolderDisplay: String = "",
    val autoSyncToFolder: Boolean = true,
    val lastSyncedMillis: Long = 0L,
    val entryMode: KhataEntryMode = KhataEntryMode.TRANSPORTS_WITH_PARTIES
) {
    val hasLinkedFolder: Boolean
        get() = storageTreeUri.isNotBlank()
}

object IndianBusinessPresets {
    val businessTypes = listOf(
        "Transport & Logistics Hub",
        "Wholesale / Kirana Mandi",
        "Textile & Garment Market",
        "Agro & Grain Mandi",
        "Hardware & Auto Parts",
        "Cold Storage & Dairy",
        "Pharma & Medical Stockist",
        "FMCG & General Godown"
    )

    val unitPresets = listOf(
        "Boxes" to "Bags",
        "Cartons" to "Boras",
        "Petis" to "Kattas",
        "Crates" to "Sacks",
        "Parcels" to "Bundles"
    )
}

enum class ResetPeriod(
    val label: String,
    val title: String,
    val description: String
) {
    DAILY(
        label = "Daily",
        title = "Daily Reset",
        description = "Clear entries from today (since 12:00 AM)"
    ),
    WEEKLY(
        label = "Weekly",
        title = "Weekly Reset",
        description = "Clear entries from this week (from Monday)"
    ),
    MONTHLY(
        label = "Monthly",
        title = "Monthly Reset",
        description = "Clear entries from this calendar month"
    ),
    YEARLY(
        label = "Yearly",
        title = "Yearly Reset",
        description = "Clear entries from this calendar year"
    );

    fun startTimestampMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        when (this) {
            DAILY -> Unit
            WEEKLY -> {
                val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
                val daysSinceMonday = if (dayOfWeek == Calendar.SUNDAY) 6 else dayOfWeek - Calendar.MONDAY
                if (daysSinceMonday > 0) {
                    cal.add(Calendar.DAY_OF_YEAR, -daysSinceMonday)
                }
            }
            MONTHLY -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
            }
            YEARLY -> {
                cal.set(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return cal.timeInMillis
    }
}

@Immutable
data class ResetPeriodSummary(
    val period: ResetPeriod,
    val entryCount: Int = 0,
    val totalBoxes: Int = 0,
    val totalBags: Int = 0
)

@Immutable
data class FormatAppOptions(
    val formatBillingParties: Boolean = false,
    val formatTransports: Boolean = false,
    val formatStockEntries: Boolean = false,
    val formatBusinessSettings: Boolean = false
) {
    val hasSelection: Boolean
        get() = formatBillingParties || formatTransports || formatStockEntries || formatBusinessSettings

    val isAllSelected: Boolean
        get() = formatBillingParties && formatTransports && formatStockEntries && formatBusinessSettings

    companion object {
        fun allData(): FormatAppOptions = FormatAppOptions(
            formatBillingParties = true,
            formatTransports = true,
            formatStockEntries = true,
            formatBusinessSettings = true
        )
    }
}
