package com.example.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class MovementType(val code: String, val displayLabel: String) {
    IN("IN", "Stock IN"),
    OUT("OUT", "Stock OUT");

    companion object {
        fun fromCode(code: String): MovementType =
            if (code.equals("OUT", ignoreCase = true)) OUT else IN
    }
}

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
        val cal = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.YEAR, year)
            set(java.util.Calendar.MONTH, month)
            set(java.util.Calendar.DAY_OF_MONTH, 1)
        }
        return java.text.SimpleDateFormat("MMM yyyy", java.util.Locale.getDefault()).format(cal.time)
    }

    fun formatFullLabel(): String {
        val cal = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.YEAR, year)
            set(java.util.Calendar.MONTH, month)
            set(java.util.Calendar.DAY_OF_MONTH, 1)
        }
        return java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault()).format(cal.time)
    }

    companion object {
        fun current(): YearMonthKey {
            val cal = java.util.Calendar.getInstance()
            return YearMonthKey(
                year = cal.get(java.util.Calendar.YEAR),
                month = cal.get(java.util.Calendar.MONTH)
            )
        }

        fun fromMillis(millis: Long): YearMonthKey {
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = millis }
            return YearMonthKey(
                year = cal.get(java.util.Calendar.YEAR),
                month = cal.get(java.util.Calendar.MONTH)
            )
        }
    }
}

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

data class BusinessProfile(
    val storeName: String = "My Store / Godown",
    val businessType: String = "Wholesale & Transport",
    val city: String = "",
    val boxLabel: String = "Boxes",
    val bagLabel: String = "Bags",
    val storageTreeUri: String = "",
    val storageFolderDisplay: String = "",
    val autoSyncToFolder: Boolean = true,
    val lastSyncedMillis: Long = 0L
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
