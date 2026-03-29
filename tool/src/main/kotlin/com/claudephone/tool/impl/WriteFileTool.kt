package com.claudephone.tool.impl

import androidx.documentfile.provider.DocumentFile
import com.claudephone.domain.tool.Tool
import com.claudephone.domain.tool.ToolContext
import com.claudephone.domain.tool.ToolExecutionResult
import javax.inject.Inject

class WriteFileTool @Inject constructor() : Tool {
    override val name = "Write"
    override val description = "Creates a new file or completely replaces an existing file's content. Parent directories will be created if they don't exist."
    override val requiresPermission = true

    override val inputSchema: Map<String, Any> = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "file_path" to mapOf("type" to "string", "description" to "Path to the file to write"),
            "content" to mapOf("type" to "string", "description" to "Content to write to the file")
        ),
        "required" to listOf("file_path", "content")
    )

    override suspend fun execute(input: Map<String, Any?>, context: ToolContext): ToolExecutionResult {
        val filePath = input["file_path"] as? String
            ?: return ToolExecutionResult.Error("Missing required parameter: file_path")
        val content = input["content"] as? String
            ?: return ToolExecutionResult.Error("Missing required parameter: content")

        val workingDir = context.workingDirectoryUri
            ?: return ToolExecutionResult.Error("No working directory selected.")

        return try {
            val rootDoc = DocumentFile.fromTreeUri(context.appContext, workingDir)
                ?: return ToolExecutionResult.Error("Cannot access working directory")

            val parts = filePath.trimStart('/').split("/").filter { it.isNotBlank() }
            val fileName = parts.last()
            val dirParts = parts.dropLast(1)

            var currentDir = rootDoc
            for (dirName in dirParts) {
                currentDir = currentDir.findFile(dirName)
                    ?: currentDir.createDirectory(dirName)
                    ?: return ToolExecutionResult.Error("Failed to create directory: $dirName")
            }

            val existingFile = currentDir.findFile(fileName)
            val mimeType = getMimeType(fileName)

            val file = if (existingFile != null && existingFile.isFile) {
                existingFile
            } else {
                existingFile?.delete()
                currentDir.createFile(mimeType, fileName)
                    ?: return ToolExecutionResult.Error("Failed to create file: $filePath")
            }

            context.contentResolver.openOutputStream(file.uri, "wt")?.use { stream ->
                stream.write(content.toByteArray(Charsets.UTF_8))
            } ?: return ToolExecutionResult.Error("Cannot open file for writing: $filePath")

            val lines = content.lines().size
            ToolExecutionResult.Success("Successfully wrote $lines lines to $filePath")

        } catch (e: Exception) {
            ToolExecutionResult.Error("Failed to write file: ${e.message}")
        }
    }

    private fun getMimeType(fileName: String): String = when {
        fileName.endsWith(".kt") -> "text/x-kotlin"
        fileName.endsWith(".java") -> "text/x-java"
        fileName.endsWith(".py") -> "text/x-python"
        fileName.endsWith(".js") || fileName.endsWith(".ts") -> "text/javascript"
        fileName.endsWith(".json") -> "application/json"
        fileName.endsWith(".xml") -> "text/xml"
        fileName.endsWith(".md") -> "text/markdown"
        fileName.endsWith(".html") -> "text/html"
        fileName.endsWith(".css") -> "text/css"
        else -> "text/plain"
    }
}
