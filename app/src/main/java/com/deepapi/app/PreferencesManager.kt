package com.deepapi.app

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class PreferencesManager(private val context: Context) {

    companion object {
        private val KEY_API_KEY = stringPreferencesKey("api_key")
        private val KEY_BALANCE_WARN = floatPreferencesKey("balance_warn_threshold")
    }

    val apiKey: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_API_KEY] ?: ""
    }

    /** 余额预警阈值，默认 5 元 */
    val balanceWarnThreshold: Flow<Float> = context.dataStore.data.map { prefs ->
        prefs[KEY_BALANCE_WARN] ?: 5f
    }

    suspend fun saveApiKey(key: String) {
        context.dataStore.edit { prefs -> prefs[KEY_API_KEY] = key }
    }

    suspend fun saveBalanceWarnThreshold(value: Float) {
        context.dataStore.edit { prefs -> prefs[KEY_BALANCE_WARN] = value }
    }
}
