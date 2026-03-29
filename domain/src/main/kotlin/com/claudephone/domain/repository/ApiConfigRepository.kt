package com.claudephone.domain.repository

import com.claudephone.core.model.ApiConfig
import kotlinx.coroutines.flow.Flow

interface ApiConfigRepository {
    fun getApiConfig(): Flow<ApiConfig>
    suspend fun updateApiConfig(config: ApiConfig)
}

interface SettingsRepository {
    fun isDarkTheme(): Flow<Boolean?>  // null = system
    suspend fun setDarkTheme(isDark: Boolean?)
    fun getLanguage(): Flow<String>  // "zh", "en", "system"
    suspend fun setLanguage(language: String)
    fun getDefaultSystemPrompt(): Flow<String>
    suspend fun setDefaultSystemPrompt(prompt: String)
    fun getAutoApprovedTools(): Flow<Set<String>>
    suspend fun setAutoApprovedTools(toolNames: Set<String>)
    fun isTrustAllToolsInSession(): Flow<Boolean>
    suspend fun setTrustAllToolsInSession(trust: Boolean)
}
