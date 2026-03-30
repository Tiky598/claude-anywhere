package com.claudephone.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
sealed interface ContentBlock {

    @Serializable
    @SerialName("text")
    data class Text(
        val text: String,
        val citations: List<Citation> = emptyList()
    ) : ContentBlock

    @Serializable
    @SerialName("tool_use")
    data class ToolUse(
        val id: String,
        val name: String,
        val input: Map<String, JsonElement>
    ) : ContentBlock

    @Serializable
    @SerialName("tool_result")
    data class ToolResult(
        @SerialName("tool_use_id") val toolUseId: String,
        val content: String,
        @SerialName("is_error") val isError: Boolean = false
    ) : ContentBlock

    @Serializable
    @SerialName("server_tool_use")
    data class ServerToolUse(
        val id: String,
        val name: String,
        val input: Map<String, kotlinx.serialization.json.JsonElement>
    ) : ContentBlock

    @Serializable
    @SerialName("web_search_tool_result")
    data class WebSearchToolResult(
        @SerialName("tool_use_id") val toolUseId: String,
        val results: List<WebSearchResultItem> = emptyList(),
        @SerialName("error_code") val errorCode: String? = null
    ) : ContentBlock

    @Serializable
    @SerialName("web_fetch_tool_result")
    data class WebFetchToolResult(
        @SerialName("tool_use_id") val toolUseId: String,
        val result: WebFetchResultContent? = null,
        @SerialName("error_code") val errorCode: String? = null
    ) : ContentBlock

    @Serializable
    @SerialName("thinking")
    data class Thinking(
        val thinking: String,
        val signature: String
    ) : ContentBlock

    @Serializable
    @SerialName("image")
    data class Image(
        @SerialName("media_type") val mediaType: String,
        @SerialName("base64_data") val base64Data: String
    ) : ContentBlock
}
