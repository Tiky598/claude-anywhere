package com.claudephone.data.repository

import com.claudephone.core.model.ApiConfig
import com.claudephone.data.local.datastore.SettingsDataStore
import com.claudephone.domain.repository.ApiConfigRepository
import com.claudephone.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ApiConfigRepositoryImpl @Inject constructor(
    private val settingsDataStore: SettingsDataStore
) : ApiConfigRepository {
    override fun getApiConfig(): Flow<ApiConfig> = settingsDataStore.getApiConfig()
    override suspend fun updateApiConfig(config: ApiConfig) = settingsDataStore.updateApiConfig(config)
}

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val settingsDataStore: SettingsDataStore
) : SettingsRepository {
    override fun isDarkTheme(): Flow<Boolean?> = settingsDataStore.getDarkTheme()
    override suspend fun setDarkTheme(isDark: Boolean?) = settingsDataStore.setDarkTheme(isDark)
    override fun getLanguage(): Flow<String> = settingsDataStore.getLanguage()
    override suspend fun setLanguage(language: String) = settingsDataStore.setLanguage(language)
    override fun getDefaultSystemPrompt(): Flow<String> = settingsDataStore.getSystemPrompt()
    override suspend fun setDefaultSystemPrompt(prompt: String) = settingsDataStore.setSystemPrompt(prompt)
    override fun getAutoApprovedTools(): Flow<Set<String>> = settingsDataStore.getAutoApprovedTools()
    override suspend fun setAutoApprovedTools(toolNames: Set<String>) = settingsDataStore.setAutoApprovedTools(toolNames)
    override fun isTrustAllToolsInSession(): Flow<Boolean> = settingsDataStore.isTrustAllTools()
    override suspend fun setTrustAllToolsInSession(trust: Boolean) = settingsDataStore.setTrustAllTools(trust)
}
