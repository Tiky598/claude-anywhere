package com.claudephone.data.remote.api.dto

import com.claudephone.core.model.Citation
import com.claudephone.core.model.ToolResultDocument
import com.claudephone.core.model.WebSearchResultItem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class MessagesRequest(
    val model: String,
    @SerialName("max_tokens") val maxTokens: Int,
    val messages: List<MessageDto>,
    val system: String? = null,
    val tools: List<ToolDefinitionDto>? = null,
    val stream: Boolean = false,
    val temperature: Double? = null
)

@Serializable
data class MessageDto(
    val role: String,
    val content: List<ContentBlockDto>
)

@Serializable
sealed interface ContentBlockDto {
    @Serializable
    @SerialName("text")
    data class Text(
        val text: String,
        val citations: List<Citation> = emptyList()
    ) : ContentBlockDto

    @Serializable
    @SerialName("tool_use")
    data class ToolUse(
        val id: String,
        val name: String,
        val input: Map<String, JsonElement>
    ) : ContentBlockDto

    @Serializable
    @SerialName("tool_result")
    data class ToolResult(
        @SerialName("tool_use_id") val toolUseId: String,
        val content: String,
        @SerialName("is_error") val isError: Boolean = false
    ) : ContentBlockDto

    @Serializable
    @SerialName("server_tool_use")
    data class ServerToolUse(
        val id: String,
        val name: String,
        val input: Map<String, JsonElement>
    ) : ContentBlockDto

    @Serializable
    @SerialName("web_search_tool_result")
    data class WebSearchToolResult(
        @SerialName("tool_use_id") val toolUseId: String,
        val content: List<WebSearchResultItem> = emptyList(),
        @SerialName("error_code") val errorCode: String? = null
    ) : ContentBlockDto

    @Serializable
    @SerialName("web_fetch_tool_result")
    data class WebFetchToolResult(
        @SerialName("tool_use_id") val toolUseId: String,
        val url: String? = null,
        val content: ToolResultDocument? = null,
        @SerialName("retrieved_at") val retrievedAt: String? = null,
        @SerialName("error_code") val errorCode: String? = null
    ) : ContentBlockDto
}

@Serializable
data class ToolDefinitionDto(
    val type: String? = null,
    val name: String? = null,
    val description: String? = null,
    @SerialName("input_schema") val inputSchema: Map<String, JsonElement>? = null,
    @SerialName("max_uses") val maxUses: Int? = null
)

@Serializable
data class MessagesResponse(
    val id: String,
    val type: String,
    val role: String,
    val content: List<ResponseContentBlockDto>,
    val model: String,
    @SerialName("stop_reason") val stopReason: String?,
    val usage: UsageDto
)

@Serializable
data class UsageDto(
    @SerialName("input_tokens") val inputTokens: Int,
    @SerialName("output_tokens") val outputTokens: Int,
    @SerialName("cache_creation_input_tokens") val cacheCreationInputTokens: Int = 0,
    @SerialName("cache_read_input_tokens") val cacheReadInputTokens: Int = 0
)

@Serializable
sealed interface ResponseContentBlockDto {
    @Serializable
    @SerialName("text")
    data class Text(
        val text: String,
        val citations: List<Citation> = emptyList()
    ) : ResponseContentBlockDto

    @Serializable
    @SerialName("tool_use")
    data class ToolUse(
        val id: String,
        val name: String,
        val input: Map<String, JsonElement>
    ) : ResponseContentBlockDto

    @Serializable
    @SerialName("server_tool_use")
    data class ServerToolUse(
        val id: String,
        val name: String,
        val input: Map<String, JsonElement>
    ) : ResponseContentBlockDto

    @Serializable
    @SerialName("web_search_tool_result")
    data class WebSearchToolResult(
        @SerialName("tool_use_id") val toolUseId: String,
        val content: List<WebSearchResultItem> = emptyList(),
        @SerialName("error_code") val errorCode: String? = null
    ) : ResponseContentBlockDto

    @Serializable
    @SerialName("web_fetch_tool_result")
    data class WebFetchToolResult(
        @SerialName("tool_use_id") val toolUseId: String,
        val url: String? = null,
        val content: ToolResultDocument? = null,
        @SerialName("retrieved_at") val retrievedAt: String? = null,
        @SerialName("error_code") val errorCode: String? = null
    ) : ResponseContentBlockDto
}
