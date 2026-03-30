package com.claudephone.data.remote.api.dto

import com.claudephone.core.model.Citation
import com.claudephone.core.model.ToolResultDocument
import com.claudephone.core.model.WebSearchResultItem

sealed interface StreamEvent {
    data class MessageStart(
        val messageId: String,
        val model: String,
        val inputTokens: Int
    ) : StreamEvent

    data class ContentBlockStart(
        val index: Int,
        val type: String,
        val toolId: String? = null,
        val toolName: String? = null
    ) : StreamEvent

    data class TextDelta(
        val index: Int,
        val text: String
    ) : StreamEvent

    data class TextCitationsReady(
        val index: Int,
        val citations: List<Citation>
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

    data class ToolInputReady(
        val index: Int,
        val toolId: String,
        val toolName: String,
        val inputJson: String,
        val isServerTool: Boolean = false
    ) : StreamEvent

    data class WebSearchResultReady(
        val index: Int,
        val toolUseId: String,
        val results: List<WebSearchResultItem>,
        val errorCode: String? = null
    ) : StreamEvent

    data class WebFetchResultReady(
        val index: Int,
        val toolUseId: String,
        val url: String? = null,
        val content: ToolResultDocument? = null,
        val retrievedAt: String? = null,
        val errorCode: String? = null
    ) : StreamEvent
}
