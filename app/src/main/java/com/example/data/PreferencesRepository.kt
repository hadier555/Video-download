package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.clipFetchDataStore by preferencesDataStore(name = "clipfetch_prefs")

data class AppPreferences(
    val darkMode: Boolean = false,
    val wifiOnlyDownloads: Boolean = false,
    val browserAutoSniff: Boolean = true,
    val autoPlayNext: Boolean = true,
    val customFolderUri: String? = null,
    val customFolderLabel: String? = null
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val DARK_MODE = booleanPreferencesKey("theme_dark_mode_v2")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only_downloads")
        val AUTO_SNIFF = booleanPreferencesKey("browser_auto_sniff")
        val AUTO_PLAY = booleanPreferencesKey("auto_play_next")
        val CUSTOM_FOLDER_URI = stringPreferencesKey("custom_folder_uri")
        val CUSTOM_FOLDER_LABEL = stringPreferencesKey("custom_folder_label")
    }

    val preferencesFlow: Flow<AppPreferences> = context.clipFetchDataStore.data.map { prefs ->
        AppPreferences(
            darkMode = prefs[Keys.DARK_MODE] ?: false,
            wifiOnlyDownloads = prefs[Keys.WIFI_ONLY] ?: false,
            browserAutoSniff = prefs[Keys.AUTO_SNIFF] ?: true,
            autoPlayNext = prefs[Keys.AUTO_PLAY] ?: true,
            customFolderUri = prefs[Keys.CUSTOM_FOLDER_URI],
            customFolderLabel = prefs[Keys.CUSTOM_FOLDER_LABEL]
        )
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.DARK_MODE] = enabled }
    }

    suspend fun setWifiOnlyDownloads(enabled: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun setBrowserAutoSniff(enabled: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.AUTO_SNIFF] = enabled }
    }

    suspend fun setAutoPlayNext(enabled: Boolean) {
        context.clipFetchDataStore.edit { it[Keys.AUTO_PLAY] = enabled }
    }

    suspend fun setCustomFolder(uri: String?, label: String?) {
        context.clipFetchDataStore.edit {
            if (uri.isNullOrBlank()) {
                it.remove(Keys.CUSTOM_FOLDER_URI)
                it.remove(Keys.CUSTOM_FOLDER_LABEL)
            } else {
                it[Keys.CUSTOM_FOLDER_URI] = uri
                it[Keys.CUSTOM_FOLDER_LABEL] = label ?: "Custom Folder"
            }
        }
    }
}
