package com.claudephone.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import com.claudephone.presentation.navigation.ClaudePhoneNavHost
import com.claudephone.presentation.screen.settings.SettingsViewModel
import com.claudephone.presentation.theme.ClaudePhoneTheme

@Composable
fun ClaudePhoneApp() {
    // Read dark theme preference
    // For simplicity, using system theme for now; can be driven by SettingsViewModel later
    ClaudePhoneTheme {
        ClaudePhoneNavHost()
    }
}
