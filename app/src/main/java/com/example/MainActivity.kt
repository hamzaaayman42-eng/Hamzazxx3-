package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.firebase.ThemePreferences
import com.example.data.localization.AppLanguage
import com.example.ui.navigation.AppRoot
import com.example.ui.theme.ElAbTransferTheme
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val prefs = remember { ThemePreferences(applicationContext) }
            val scope = rememberCoroutineScope()
            val isDarkMode by prefs.darkModeFlow.collectAsStateWithLifecycle(initialValue = false)
            val appLanguage by prefs.languageFlow.collectAsStateWithLifecycle(initialValue = AppLanguage.AR)
            val biometricEnabled by prefs.biometricEnabledFlow.collectAsStateWithLifecycle(initialValue = true)
            val requireReauth by prefs.requireReauthFlow.collectAsStateWithLifecycle(initialValue = true)

            ElAbTransferTheme(darkTheme = isDarkMode, language = appLanguage) {
                AppRoot(
                    isDarkMode = isDarkMode,
                    appLanguage = appLanguage,
                    biometricEnabled = biometricEnabled,
                    requireReauthForSensitiveOps = requireReauth,
                    onToggleDarkMode = { enabled ->
                        scope.launch { prefs.setDarkMode(enabled) }
                    },
                    onToggleLanguage = { lang ->
                        scope.launch { prefs.setLanguage(lang) }
                    },
                    onToggleBiometric = { enabled ->
                        scope.launch { prefs.setBiometricEnabled(enabled) }
                    },
                    onToggleRequireReauth = { enabled ->
                        scope.launch { prefs.setRequireReauth(enabled) }
                    },
                )
            }
        }
    }
}
