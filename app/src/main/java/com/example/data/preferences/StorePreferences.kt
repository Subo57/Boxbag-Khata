package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.BusinessProfile
import com.example.data.model.KhataEntryMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.storePrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "boxbag_khata_prefs"
)

class StorePreferences(private val context: Context) {

    private object Keys {
        val STORE_NAME = stringPreferencesKey("store_name")
        val BUSINESS_TYPE = stringPreferencesKey("business_type")
        val CITY = stringPreferencesKey("city")
        val BOX_LABEL = stringPreferencesKey("box_label")
        val BAG_LABEL = stringPreferencesKey("bag_label")
        val STORAGE_TREE_URI = stringPreferencesKey("storage_tree_uri")
        val STORAGE_FOLDER_DISPLAY = stringPreferencesKey("storage_folder_display")
        val AUTO_SYNC = booleanPreferencesKey("auto_sync")
        val LAST_SYNCED_MILLIS = longPreferencesKey("last_synced_millis")
        val ENTRY_MODE = stringPreferencesKey("entry_mode")
    }

    val profileFlow: Flow<BusinessProfile> = context.storePrefsDataStore.data.map { prefs ->
        BusinessProfile(
            storeName = prefs[Keys.STORE_NAME]?.ifBlank { "My Store / Godown" } ?: "My Store / Godown",
            businessType = prefs[Keys.BUSINESS_TYPE]?.ifBlank { "Wholesale & Transport" } ?: "Wholesale & Transport",
            city = prefs[Keys.CITY] ?: "",
            boxLabel = prefs[Keys.BOX_LABEL]?.ifBlank { "Boxes" } ?: "Boxes",
            bagLabel = prefs[Keys.BAG_LABEL]?.ifBlank { "Bags" } ?: "Bags",
            storageTreeUri = prefs[Keys.STORAGE_TREE_URI] ?: "",
            storageFolderDisplay = prefs[Keys.STORAGE_FOLDER_DISPLAY] ?: "",
            autoSyncToFolder = prefs[Keys.AUTO_SYNC] ?: true,
            lastSyncedMillis = prefs[Keys.LAST_SYNCED_MILLIS] ?: 0L,
            entryMode = KhataEntryMode.fromCode(prefs[Keys.ENTRY_MODE])
        )
    }

    suspend fun getProfileOnce(): BusinessProfile = profileFlow.first()

    suspend fun updateBusinessDetails(
        storeName: String,
        businessType: String,
        city: String,
        boxLabel: String,
        bagLabel: String
    ) {
        context.storePrefsDataStore.edit { prefs ->
            prefs[Keys.STORE_NAME] = storeName.trim().ifBlank { "My Store / Godown" }
            prefs[Keys.BUSINESS_TYPE] = businessType.trim().ifBlank { "Wholesale & Transport" }
            prefs[Keys.CITY] = city.trim()
            prefs[Keys.BOX_LABEL] = boxLabel.trim().ifBlank { "Boxes" }
            prefs[Keys.BAG_LABEL] = bagLabel.trim().ifBlank { "Bags" }
        }
    }

    suspend fun setStorageFolder(treeUri: String, displayPath: String) {
        context.storePrefsDataStore.edit { prefs ->
            prefs[Keys.STORAGE_TREE_URI] = treeUri
            prefs[Keys.STORAGE_FOLDER_DISPLAY] = displayPath
        }
    }

    suspend fun clearStorageFolder() {
        context.storePrefsDataStore.edit { prefs ->
            prefs[Keys.STORAGE_TREE_URI] = ""
            prefs[Keys.STORAGE_FOLDER_DISPLAY] = ""
            prefs[Keys.LAST_SYNCED_MILLIS] = 0L
        }
    }

    suspend fun setAutoSync(enabled: Boolean) {
        context.storePrefsDataStore.edit { prefs ->
            prefs[Keys.AUTO_SYNC] = enabled
        }
    }

    suspend fun updateLastSynced(timestampMillis: Long) {
        context.storePrefsDataStore.edit { prefs ->
            prefs[Keys.LAST_SYNCED_MILLIS] = timestampMillis
        }
    }

    suspend fun setEntryMode(mode: KhataEntryMode) {
        context.storePrefsDataStore.edit { prefs ->
            prefs[Keys.ENTRY_MODE] = mode.code
        }
    }

    suspend fun resetAllToDefaults() {
        context.storePrefsDataStore.edit { prefs ->
            prefs.clear()
        }
    }
}
