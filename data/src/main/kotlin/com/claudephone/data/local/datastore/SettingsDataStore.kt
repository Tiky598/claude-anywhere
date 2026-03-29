package com.claudephone.data.local.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.claudephone.core.constants.SystemPrompt
import com.claudephone.core.model.ApiConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Singleton
class SettingsDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val API_BASE_URL = stringPreferencesKey("api_base_url")
        val API_KEY = stringPreferencesKey("api_key")
        val API_MODEL = stringPreferencesKey("api_model")
        val API_MAX_TOKENS = stringPreferencesKey("api_max_tokens")
        val DARK_THEME = stringPreferencesKey("dark_theme")  // "true", "false", "system"
        val LANGUAGE = stringPreferencesKey("language")
        val SYSTEM_PROMPT = stringPreferencesKey("system_prompt")
        val AUTO_APPROVED_TOOLS = stringSetPreferencesKey("auto_approved_tools")
        val TRUST_ALL_TOOLS = booleanPreferencesKey("trust_all_tools")
    }

    fun getApiConfig(): Flow<ApiConfig> = context.dataStore.data.map { prefs ->
        ApiConfig(
            baseUrl = prefs[Keys.API_BASE_URL] ?: "https://api.anthropic.com",
            apiKey = prefs[Keys.API_KEY] ?: "",
            model = prefs[Keys.API_MODEL] ?: "claude-sonnet-4-5-20250514",
            maxTokens = prefs[Keys.API_MAX_TOKENS]?.toIntOrNull() ?: 8192
        )
    }

    suspend fun updateApiConfig(config: ApiConfig) {
        context.dataStore.edit { prefs ->
            prefs[Keys.API_BASE_URL] = config.baseUrl
            prefs[Keys.API_KEY] = config.apiKey
            prefs[Keys.API_MODEL] = config.model
            prefs[Keys.API_MAX_TOKENS] = config.maxTokens.toString()
        }
    }

    fun getDarkTheme(): Flow<Boolean?> = context.dataStore.data.map { prefs ->
        when (prefs[Keys.DARK_THEME]) {
            "true" -> true
            "false" -> false
            else -> null  // system
        }
    }

    suspend fun setDarkTheme(isDark: Boolean?) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DARK_THEME] = when (isDark) {
                true -> "true"
                false -> "false"
                null -> "system"
            }
        }
    }

    fun getLanguage(): Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.LANGUAGE] ?: "system"
    }

    suspend fun setLanguage(language: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LANGUAGE] = language
        }
    }

    fun getSystemPrompt(): Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.SYSTEM_PROMPT] ?: SystemPrompt.DEFAULT
    }

    suspend fun setSystemPrompt(prompt: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SYSTEM_PROMPT] = prompt
        }
    }

    fun getAutoApprovedTools(): Flow<Set<String>> = context.dataStore.data.map { prefs ->
        prefs[Keys.AUTO_APPROVED_TOOLS] ?: setOf("Read", "Glob", "Grep")
    }

    suspend fun setAutoApprovedTools(tools: Set<String>) {
        context.dataStore.edit { prefs ->
            prefs[Keys.AUTO_APPROVED_TOOLS] = tools
        }
    }

    fun isTrustAllTools(): Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.TRUST_ALL_TOOLS] ?: false
    }

    suspend fun setTrustAllTools(trust: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.TRUST_ALL_TOOLS] = trust
        }
    }
}
