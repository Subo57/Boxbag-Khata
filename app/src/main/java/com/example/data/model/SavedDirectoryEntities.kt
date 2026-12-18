package com.example.data.model

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.PrimaryKey

@Immutable
@Entity(tableName = "saved_parties")
data class SavedParty(
    @PrimaryKey val normalizedKey: String,
    val displayName: String,
    val phone: String = "",
    val city: String = "",
    val lastUsedMillis: Long = System.currentTimeMillis()
) {
    companion object {
        fun normalize(name: String): String = name.trim().lowercase()

        fun create(
            name: String,
            phone: String = "",
            city: String = "",
            lastUsedMillis: Long = System.currentTimeMillis()
        ): SavedParty = SavedParty(
            normalizedKey = normalize(name),
            displayName = name.trim(),
            phone = phone.trim(),
            city = city.trim(),
            lastUsedMillis = lastUsedMillis
        )
    }
}

@Immutable
@Entity(tableName = "saved_transporters")
data class SavedTransporter(
    @PrimaryKey val normalizedKey: String,
    val displayName: String,
    val lastUsedMillis: Long = System.currentTimeMillis()
) {
    companion object {
        fun normalize(name: String): String = name.trim().lowercase()

        fun create(
            name: String,
            lastUsedMillis: Long = System.currentTimeMillis()
        ): SavedTransporter = SavedTransporter(
            normalizedKey = normalize(name),
            displayName = name.trim(),
            lastUsedMillis = lastUsedMillis
        )
    }
}
