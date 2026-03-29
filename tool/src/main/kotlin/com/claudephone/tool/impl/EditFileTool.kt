package com.claudephone.tool.impl

import androidx.documentfile.provider.DocumentFile
import com.claudephone.domain.tool.Tool
import com.claudephone.domain.tool.ToolContext
import com.claudephone.domain.tool.ToolExecutionResult
import javax.inject.Inject

class EditFileTool @Inject constructor() : Tool {
    override val name = "Edit"
    override val description = "Edits a file by replacing an exact string with new content. old_string must match exactly (including whitespace). Fails safely if old_string is not found or has multiple occurrences."
    override val requiresPermission = true

    override val inputSchema: Map<String, Any> = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "file_path" to mapOf("type" to "string", "description" to "Path to the file to edit"),
            "old_string" to mapOf("type" to "string", "description" to "The exact string to find and replace"),
            "new_string" to mapOf("type" to "string", "description" to "The string to replace it with")
        ),
        "required" to listOf("file_path", "old_string", "new_string")
    )

    override suspend fun execute(input: Map<String, Any?>, context: ToolContext): ToolExecutionResult {
        val filePath = input["file_path"] as? String
            ?: return ToolExecutionResult.Error("Missing required parameter: file_path")
        val oldString = input["old_string"] as? String
            ?: return ToolExecutionResult.Error("Missing required parameter: old_string")
        val newString = input["new_string"] as? String
            ?: return ToolExecutionResult.Error("Missing required parameter: new_string")

        val workingDir = context.workingDirectoryUri
            ?: return ToolExecutionResult.Error("No working directory selected.")

        return try {
            val rootDoc = DocumentFile.fromTreeUri(context.appContext, workingDir)
                ?: return ToolExecutionResult.Error("Cannot access working directory")

            val file = findDocumentFile(rootDoc, filePath)
                ?: return ToolExecutionResult.Error("File not found: $filePath")

            if (!file.isFile) return ToolExecutionResult.Error("$filePath is not a file")

            val currentContent = context.contentResolver.openInputStream(file.uri)?.use { stream ->
                stream.bufferedReader().readText()
            } ?: return ToolExecutionResult.Error("Cannot read file: $filePath")

            val occurrences = currentContent.split(oldString).size - 1
            when {
                occurrences == 0 -> return ToolExecutionResult.Error(
                    "old_string not found in $filePath. Make sure it matches exactly (including whitespace and indentation)."
                )
                occurrences > 1 -> return ToolExecutionResult.Error(
                    "old_string appears $occurrences times in $filePath. Provide a longer, unique old_string."
                )
            }

            val newContent = currentContent.replaceFirst(oldString, newString)

            context.contentResolver.openOutputStream(file.uri, "wt")?.use { stream ->
                stream.write(newContent.toByteArray(Charsets.UTF_8))
            } ?: return ToolExecutionResult.Error("Cannot write to file: $filePath")

            ToolExecutionResult.Success("Successfully edited $filePath")

        } catch (e: Exception) {
            ToolExecutionResult.Error("Edit failed: ${e.message}")
        }
    }

    private fun findDocumentFile(root: DocumentFile, path: String): DocumentFile? {
        val parts = path.trimStart('/').split("/").filter { it.isNotBlank() }
        var current = root
        for (part in parts) {
            current = current.findFile(part) ?: return null
        }
        return current
    }
}
