package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.SavedParty
import com.example.data.model.SavedTransporter
import com.example.data.model.StockEntry

@Database(
    entities = [StockEntry::class, SavedParty::class, SavedTransporter::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun stockEntryDao(): StockEntryDao
    abstract fun directoryDao(): DirectoryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_parties` (
                        `normalizedKey` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `phone` TEXT NOT NULL,
                        `city` TEXT NOT NULL,
                        `lastUsedMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`normalizedKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_transporters` (
                        `normalizedKey` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `lastUsedMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`normalizedKey`)
                    )
                    """.trimIndent()
                )
                // Backfill all previously entered party names and transporter names losslessly
                db.execSQL(
                    """
                    INSERT OR REPLACE INTO `saved_parties` (`normalizedKey`, `displayName`, `phone`, `city`, `lastUsedMillis`)
                    SELECT LOWER(TRIM(customerName)), TRIM(customerName), MAX(customerPhone), MAX(customerCity), MAX(timestampMillis)
                    FROM `stock_entries`
                    WHERE TRIM(customerName) != ''
                    GROUP BY LOWER(TRIM(customerName))
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR REPLACE INTO `saved_transporters` (`normalizedKey`, `displayName`, `lastUsedMillis`)
                    SELECT LOWER(TRIM(transportName)), TRIM(transportName), MAX(timestampMillis)
                    FROM `stock_entries`
                    WHERE TRIM(transportName) != ''
                    GROUP BY LOWER(TRIM(transportName))
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "boxbag_khata.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
