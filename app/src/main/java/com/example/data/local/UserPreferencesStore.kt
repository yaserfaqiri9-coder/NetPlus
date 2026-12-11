package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.arianaPrefsDataStore by preferencesDataStore(name = "arianagame_prefs")

data class LocalPreferences(
    val currentUserId: String? = null,
    val selectedLanguage: String = "dari",
    val notificationsEnabled: Boolean = true,
    val lastSyncEpochMs: Long = 0L,
    val simulatedOffline: Boolean = false,
    val hasCompletedCurrencySetup: Boolean = false,
    val hostedCurrencyStateVerified: Boolean = false
)

class UserPreferencesStore(private val context: Context) {
    private object Keys {
        val CURRENT_USER_ID = stringPreferencesKey("current_user_id")
        val SELECTED_LANGUAGE = stringPreferencesKey("selected_language")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val LAST_SYNC_EPOCH_MS = longPreferencesKey("last_sync_epoch_ms")
        val SIMULATED_OFFLINE = booleanPreferencesKey("simulated_offline")
        val HAS_COMPLETED_CURRENCY_SETUP = booleanPreferencesKey("has_completed_currency_setup")
        val HOSTED_CURRENCY_STATE_VERIFIED = booleanPreferencesKey("hosted_currency_state_verified")
    }

    val preferences: Flow<LocalPreferences> = context.arianaPrefsDataStore.data.map { prefs ->
        LocalPreferences(
            currentUserId = prefs[Keys.CURRENT_USER_ID],
            selectedLanguage = prefs[Keys.SELECTED_LANGUAGE] ?: "dari",
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            lastSyncEpochMs = prefs[Keys.LAST_SYNC_EPOCH_MS] ?: 0L,
            simulatedOffline = prefs[Keys.SIMULATED_OFFLINE] ?: false,
            hasCompletedCurrencySetup = prefs[Keys.HAS_COMPLETED_CURRENCY_SETUP] ?: false,
            hostedCurrencyStateVerified = prefs[Keys.HOSTED_CURRENCY_STATE_VERIFIED] ?: false
        )
    }

    suspend fun setCurrentUser(userId: String?, currencySetupDone: Boolean = true, hostedCurrencyStateVerified: Boolean = false) {
        context.arianaPrefsDataStore.edit { prefs ->
            if (userId == null) {
                prefs.remove(Keys.CURRENT_USER_ID)
            } else {
                prefs[Keys.CURRENT_USER_ID] = userId
            }
            prefs[Keys.HAS_COMPLETED_CURRENCY_SETUP] = currencySetupDone
            prefs[Keys.HOSTED_CURRENCY_STATE_VERIFIED] = userId != null && hostedCurrencyStateVerified
        }
    }

    suspend fun updateVerifiedHostedCurrencyState(userId: String, completion: Boolean): Boolean {
        var matched = false
        context.arianaPrefsDataStore.edit { prefs ->
            if (prefs[Keys.CURRENT_USER_ID] == userId) {
                prefs[Keys.HAS_COMPLETED_CURRENCY_SETUP] = completion
                prefs[Keys.HOSTED_CURRENCY_STATE_VERIFIED] = true
                matched = true
            }
        }
        return matched
    }

    suspend fun setCurrencySetupDone(done: Boolean) {
        context.arianaPrefsDataStore.edit { prefs ->
            prefs[Keys.HAS_COMPLETED_CURRENCY_SETUP] = done
        }
    }

    suspend fun setLanguage(lang: String) {
        context.arianaPrefsDataStore.edit { prefs ->
            prefs[Keys.SELECTED_LANGUAGE] = lang
        }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.arianaPrefsDataStore.edit { prefs ->
            prefs[Keys.NOTIFICATIONS_ENABLED] = enabled
        }
    }

    suspend fun setLastSync(epochMs: Long) {
        context.arianaPrefsDataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_EPOCH_MS] = epochMs
        }
    }

    suspend fun setSimulatedOffline(offline: Boolean) {
        context.arianaPrefsDataStore.edit { prefs ->
            prefs[Keys.SIMULATED_OFFLINE] = offline
        }
    }
}
