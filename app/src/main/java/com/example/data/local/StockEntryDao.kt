package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.StockEntry
import kotlinx.coroutines.flow.Flow

@Dao
interface StockEntryDao {

    @Query("SELECT * FROM stock_entries ORDER BY timestampMillis DESC, id DESC")
    fun observeAllEntries(): Flow<List<StockEntry>>

    @Query("SELECT * FROM stock_entries ORDER BY timestampMillis DESC, id DESC")
    suspend fun getAllEntriesOnce(): List<StockEntry>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: StockEntry): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<StockEntry>)

    @Delete
    suspend fun delete(entry: StockEntry)

    @Query("DELETE FROM stock_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM stock_entries WHERE timestampMillis >= :fromMillis")
    suspend fun deleteFromTimestamp(fromMillis: Long): Int

    @Query("DELETE FROM stock_entries")
    suspend fun deleteAll()

    @Query("UPDATE stock_entries SET customerName = '', customerPhone = '', customerCity = ''")
    suspend fun clearPartyDetailsFromEntries()

    @Query("UPDATE stock_entries SET transportName = '', vehicleNumber = '', lrNumber = ''")
    suspend fun clearTransportDetailsFromEntries()

    @Query("DELETE FROM stock_entries WHERE TRIM(customerName) = '' AND TRIM(transportName) = ''")
    suspend fun deleteOrphanEntries(): Int
}
