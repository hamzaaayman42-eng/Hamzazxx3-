package com.example.data.firebase

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.localization.AppLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.themeDataStore by preferencesDataStore(name = "elab_transfer_prefs")

class ThemePreferences(private val context: Context) {
    private val darkModeKey = booleanPreferencesKey("dark_mode_enabled")
    private val languageKey = stringPreferencesKey("app_language")
    private val biometricEnabledKey = booleanPreferencesKey("biometric_unlock_enabled")
    private val requireReauthKey = booleanPreferencesKey("require_reauth_sensitive_ops")

    val darkModeFlow: Flow<Boolean> = context.themeDataStore.data.map { prefs ->
        prefs[darkModeKey] ?: false
    }

    val languageFlow: Flow<AppLanguage> = context.themeDataStore.data.map { prefs ->
        AppLanguage.fromCode(prefs[languageKey])
    }

    val biometricEnabledFlow: Flow<Boolean> = context.themeDataStore.data.map { prefs ->
        prefs[biometricEnabledKey] ?: true
    }

    val requireReauthFlow: Flow<Boolean> = context.themeDataStore.data.map { prefs ->
        prefs[requireReauthKey] ?: true
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.themeDataStore.edit { prefs ->
            prefs[darkModeKey] = enabled
        }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.themeDataStore.edit { prefs ->
            prefs[languageKey] = language.code
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.themeDataStore.edit { prefs ->
            prefs[biometricEnabledKey] = enabled
        }
    }

    suspend fun setRequireReauth(enabled: Boolean) {
        context.themeDataStore.edit { prefs ->
            prefs[requireReauthKey] = enabled
        }
    }
}
