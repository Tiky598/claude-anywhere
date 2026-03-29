package com.claudephone.tool.impl

import androidx.documentfile.provider.DocumentFile
import com.claudephone.core.constants.ApiConstants
import com.claudephone.domain.tool.Tool
import com.claudephone.domain.tool.ToolContext
import com.claudephone.domain.tool.ToolExecutionResult
import javax.inject.Inject

class ReadFileTool @Inject constructor() : Tool {
    override val name = "Read"
    override val description = """
        Reads the content of a file in the working directory.
        Returns lines with line numbers (like cat -n).
        Use offset and limit to read specific sections of large files.
    """.trimIndent()

    override val inputSchema: Map<String, Any> = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "file_path" to mapOf("type" to "string", "description" to "Relative path to the file"),
            "offset" to mapOf("type" to "integer", "description" to "Line number to start reading from (1-indexed). Default: 1"),
            "limit" to mapOf("type" to "integer", "description" to "Max number of lines to read. Default: ${ApiConstants.MAX_FILE_READ_LINES}")
        ),
        "required" to listOf("file_path")
    )

    override val requiresPermission = false

    override suspend fun execute(input: Map<String, Any?>, context: ToolContext): ToolExecutionResult {
        val filePath = input["file_path"] as? String
            ?: return ToolExecutionResult.Error("Missing required parameter: file_path")
        val offset = (input["offset"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 1
        val limit = (input["limit"] as? Number)?.toInt()?.coerceAtLeast(1)
            ?: ApiConstants.MAX_FILE_READ_LINES

        val workingDir = context.workingDirectoryUri
            ?: return ToolExecutionResult.Error(
                "No working directory selected. Tap the folder icon to select one."
            )

        return try {
            val rootDoc = DocumentFile.fromTreeUri(context.appContext, workingDir)
                ?: return ToolExecutionResult.Error("Cannot access working directory")

            val file = findFile(rootDoc, filePath)
                ?: return ToolExecutionResult.Error("File not found: $filePath")

            if (!file.isFile) return ToolExecutionResult.Error("$filePath is not a file")

            val lines = context.contentResolver.openInputStream(file.uri)?.use { stream ->
                stream.bufferedReader().readLines()
            } ?: return ToolExecutionResult.Error("Cannot open file: $filePath")

            val totalLines = lines.size
            val startLine = offset
            val endLine = minOf(offset + limit - 1, totalLines)

            if (startLine > totalLines) {
                return ToolExecutionResult.Success(
                    "[File has $totalLines lines. Offset $offset is beyond end of file.]"
                )
            }

            val selectedLines = lines.subList(startLine - 1, endLine)
            val content = selectedLines.mapIndexed { idx, line ->
                "${startLine + idx}\t$line"
            }.joinToString("\n")

            val truncated = endLine < totalLines
            val footer = if (truncated) {
                "\n\n[Lines ${startLine}-${endLine} of $totalLines total. Use offset=${endLine + 1} to read more.]"
            } else if (offset > 1) {
                "\n\n[Lines ${startLine}-${endLine} of $totalLines total.]"
            } else ""

            ToolExecutionResult.Success(content + footer, truncated)

        } catch (e: Exception) {
            ToolExecutionResult.Error("Failed to read file: ${e.message}")
        }
    }

    internal fun findFile(root: DocumentFile, path: String): DocumentFile? {
        val parts = path.trimStart('/').split("/").filter { it.isNotBlank() }
        var current: DocumentFile = root
        for (part in parts) {
            current = current.findFile(part) ?: return null
        }
        return current
    }
}
