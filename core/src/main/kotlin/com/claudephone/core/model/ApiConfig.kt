package com.claudephone.core.model

data class ApiConfig(
    val baseUrl: String = "https://api.anthropic.com",
    val apiKey: String = "",
    val model: String = "claude-sonnet-4-5-20250514",
    val maxTokens: Int = 8192,
    val temperature: Double? = null,
    val apiVersion: String = "2023-06-01",
    val betaFlags: List<String> = emptyList(),
    val customHeaders: Map<String, String> = emptyMap(),
    val streamingEnabled: Boolean = true
) {
    val isConfigured: Boolean get() = apiKey.isNotBlank() && baseUrl.isNotBlank()

    companion object {
        val AVAILABLE_MODELS = listOf(
            "claude-opus-4-6" to "Claude Opus 4.6",
            "claude-sonnet-4-6" to "Claude Sonnet 4.6",
            "claude-haiku-4-5-20251001" to "Claude Haiku 4.5",
            "claude-sonnet-4-5-20250514" to "Claude Sonnet 4.5",
            "claude-3-5-sonnet-20241022" to "Claude 3.5 Sonnet",
            "claude-3-5-haiku-20241022" to "Claude 3.5 Haiku",
            "claude-3-opus-20240229" to "Claude 3 Opus",
        )
    }
}
