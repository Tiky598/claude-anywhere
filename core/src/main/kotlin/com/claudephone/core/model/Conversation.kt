package com.claudephone.core.model

data class Conversation(
    val id: String,
    val title: String,
    val workingDirectoryUri: String? = null,
    val systemPrompt: String? = null,
    val model: String = "claude-sonnet-4-5-20250514",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val messageCount: Int = 0,
    val totalInputTokens: Long = 0,
    val totalOutputTokens: Long = 0,
    val totalCostUsd: Double = 0.0,
    val isPinned: Boolean = false
)
