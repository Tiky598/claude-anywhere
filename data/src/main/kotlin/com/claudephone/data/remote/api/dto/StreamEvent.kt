package com.claudephone.data.remote.api.dto

import kotlinx.serialization.json.JsonElement

sealed interface StreamEvent {
    data class MessageStart(
        val messageId: String,
        val model: String,
        val inputTokens: Int
    ) : StreamEvent

    data class ContentBlockStart(
        val index: Int,
        val type: String,   // "text" or "tool_use"
        val toolId: String? = null,
        val toolName: String? = null
    ) : StreamEvent

    data class TextDelta(
        val index: Int,
        val text: String
    ) : StreamEvent

    data class InputJsonDelta(
        val index: Int,
        val partialJson: String
    ) : StreamEvent

    data class ContentBlockStop(
        val index: Int
    ) : StreamEvent

    data class MessageDelta(
        val stopReason: String?,
        val outputTokens: Int
    ) : StreamEvent

    data object MessageStop : StreamEvent

    data object Ping : StreamEvent

    data class ApiError(
        val type: String,
        val message: String
    ) : StreamEvent

    /** Synthetic event emitted after ContentBlockStop when a tool_use block is complete */
    data class ToolInputReady(
        val index: Int,
        val toolId: String,
        val toolName: String,
        val inputJson: String  // Complete JSON string of the tool input
    ) : StreamEvent
}
