package com.claudephone.domain.tool

import android.content.ContentResolver
import android.content.Context
import android.net.Uri

data class ToolContext(
    val workingDirectoryUri: Uri?,
    val appContext: Context,
    val maxOutputSizeBytes: Int = 100_000
) {
    val contentResolver: ContentResolver get() = appContext.contentResolver
}

sealed interface ToolExecutionResult {
    data class Success(val content: String, val truncated: Boolean = false) : ToolExecutionResult
    data class Error(val message: String) : ToolExecutionResult
}

interface Tool {
    val name: String
    val description: String
    val inputSchema: Map<String, Any>
    val requiresPermission: Boolean

    suspend fun execute(input: Map<String, Any?>, context: ToolContext): ToolExecutionResult
}
