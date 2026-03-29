package com.claudephone.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
sealed interface ContentBlock {

    @Serializable
    @SerialName("text")
    data class Text(
        val text: String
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
