package com.claudephone.presentation.screen.chat

import com.claudephone.core.model.ContentBlock
import com.claudephone.core.model.Message
import com.claudephone.core.model.MessageRole

/** A UI-level message that may be partially streamed */
data class UiMessage(
    val id: String,
    val role: MessageRole,
    val content: List<ContentBlock>,
    val isStreaming: Boolean = false,
    val streamingText: String = "",         // accumulated text during streaming
    val activeToolCalls: List<UiToolCall> = emptyList(),
    val inputTokens: Int? = null,
    val outputTokens: Int? = null,
    val costUsd: Double? = null,
    val durationMs: Long? = null
) {
    val displayContent: List<ContentBlock>
        get() = if (isStreaming && streamingText.isNotEmpty()) {
            listOf(ContentBlock.Text(streamingText))
        } else {
            content
        }
}

data class UiToolCall(
    val id: String,
    val toolName: String,
    val inputJson: String,
    val status: UiToolCallStatus,
    val result: String? = null,
    val isError: Boolean = false,
    val executionMs: Long? = null
)

enum class UiToolCallStatus {
    PENDING,        // Waiting to start
    EXECUTING,      // Running
    COMPLETED,      // Done successfully
    FAILED,         // Error
    AWAITING_PERMISSION  // Waiting for user to approve
}

data class ChatUiState(
    val conversationId: String = "",
    val conversationTitle: String = "New Chat",
    val workingDirUri: String? = null,
    val messages: List<UiMessage> = emptyList(),
    val inputText: String = "",
    val isLoading: Boolean = false,
    val isSending: Boolean = false,
    val error: String? = null,
    // Context window info
    val estimatedTokens: Int = 0,
    val maxTokens: Int = 200_000,
    val currentModel: String = "claude-sonnet-4-5-20250514",
    // Permission dialog
    val pendingPermission: PermissionRequest? = null
)

data class PermissionRequest(
    val toolName: String,
    val toolDescription: String,
    val inputSummary: String,
    val onApprove: () -> Unit,
    val onDeny: () -> Unit
)
