package com.claudephone.data.remote.api.dto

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
    val role: String,  // "user" or "assistant"
    val content: List<ContentBlockDto>
)

@Serializable
sealed interface ContentBlockDto {
    @Serializable
    @SerialName("text")
    data class Text(val text: String) : ContentBlockDto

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
}

@Serializable
data class ToolDefinitionDto(
    val name: String,
    val description: String,
    @SerialName("input_schema") val inputSchema: Map<String, JsonElement>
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
    data class Text(val text: String) : ResponseContentBlockDto

    @Serializable
    @SerialName("tool_use")
    data class ToolUse(
        val id: String,
        val name: String,
        val input: Map<String, JsonElement>
    ) : ResponseContentBlockDto
}
