package com.claudephone.presentation.navigation

import kotlinx.serialization.Serializable

@Serializable
data object ConversationList

@Serializable
data class Chat(val conversationId: String)

@Serializable
data object Settings
