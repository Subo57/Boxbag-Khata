package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.SavedParty
import com.example.data.model.SavedTransporter
import kotlinx.coroutines.flow.Flow

@Dao
interface DirectoryDao {

    @Query("SELECT * FROM saved_parties ORDER BY lastUsedMillis DESC, displayName COLLATE NOCASE ASC")
    fun observeAllParties(): Flow<List<SavedParty>>

    @Query("SELECT * FROM saved_parties ORDER BY lastUsedMillis DESC, displayName COLLATE NOCASE ASC")
    suspend fun getAllPartiesOnce(): List<SavedParty>

    @Query("SELECT * FROM saved_parties WHERE normalizedKey = :key LIMIT 1")
    suspend fun getPartyByKey(key: String): SavedParty?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertParty(party: SavedParty)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertParties(parties: List<SavedParty>)

    @Query("SELECT * FROM saved_transporters ORDER BY lastUsedMillis DESC, displayName COLLATE NOCASE ASC")
    fun observeAllTransporters(): Flow<List<SavedTransporter>>

    @Query("SELECT * FROM saved_transporters ORDER BY lastUsedMillis DESC, displayName COLLATE NOCASE ASC")
    suspend fun getAllTransportersOnce(): List<SavedTransporter>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransporter(transporter: SavedTransporter)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransporters(transporters: List<SavedTransporter>)

    @Query("DELETE FROM saved_parties")
    suspend fun deleteAllParties(): Int

    @Query("DELETE FROM saved_transporters")
    suspend fun deleteAllTransporters(): Int
}
