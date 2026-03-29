package com.claudephone.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

enum class ToolCallStatus {
    PENDING, AWAITING_PERMISSION, EXECUTING, COMPLETED, FAILED
}

@Serializable
data class ToolCallResult(
    val content: String,
    val isError: Boolean,
    val truncated: Boolean = false
)

data class ToolCall(
    val id: String,
    val messageId: String,
    val toolName: String,
    val input: Map<String, JsonElement>,
    val result: ToolCallResult? = null,
    val status: ToolCallStatus = ToolCallStatus.PENDING,
    val executionTimeMs: Long? = null,
    val requiresPermission: Boolean = false,
    val permissionGranted: Boolean? = null
)
