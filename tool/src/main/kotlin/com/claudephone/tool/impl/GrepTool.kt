package com.claudephone.tool.impl

import androidx.documentfile.provider.DocumentFile
import com.claudephone.core.constants.ApiConstants
import com.claudephone.domain.tool.Tool
import com.claudephone.domain.tool.ToolContext
import com.claudephone.domain.tool.ToolExecutionResult
import com.claudephone.tool.search.GrepEngine
import com.claudephone.tool.search.GrepFileContent
import com.claudephone.tool.search.GrepRequest
import com.claudephone.tool.util.findRelative
import com.claudephone.tool.util.walkFiles
import javax.inject.Inject

class GrepTool @Inject constructor() : Tool {
    private val grepEngine = GrepEngine()
    override val name = "Grep"
    override val description = """
        Search file contents with a regular expression inside the working directory.
        Use this to find symbols, strings, error messages, or repeated code patterns.
    """.trimIndent()

    override val inputSchema: Map<String, Any> = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "pattern" to mapOf("type" to "string", "description" to "Regular expression to search for"),
            "path" to mapOf("type" to "string", "description" to "Subdirectory to search in"),
            "glob" to mapOf("type" to "string", "description" to "Optional glob file filter such as '*.kt'"),
            "output_mode" to mapOf(
                "type" to "string",
                "enum" to listOf("files_with_matches", "content", "count"),
                "description" to "How to format results"
            ),
            "-B" to mapOf("type" to "integer", "description" to "Context lines before matches"),
            "-A" to mapOf("type" to "integer", "description" to "Context lines after matches"),
            "-C" to mapOf("type" to "integer", "description" to "Context lines before and after matches"),
            "-n" to mapOf("type" to "boolean", "description" to "Show line numbers in content output"),
            "-i" to mapOf("type" to "boolean", "description" to "Case-insensitive search"),
            "head_limit" to mapOf("type" to "integer", "description" to "Max number of result rows"),
            "offset" to mapOf("type" to "integer", "description" to "Skip this many result rows"),
            "multiline" to mapOf("type" to "boolean", "description" to "Enable multiline matching")
        ),
        "required" to listOf("pattern")
    )

    override val requiresPermission = false

    override suspend fun execute(input: Map<String, Any?>, context: ToolContext): ToolExecutionResult {
        val pattern = input["pattern"] as? String
            ?: return ToolExecutionResult.Error("Missing required parameter: pattern")

        val workingDir = context.workingDirectoryUri
            ?: return ToolExecutionResult.Error("No working directory selected.")

        return try {
            val rootDoc = DocumentFile.fromTreeUri(context.appContext, workingDir)
                ?: return ToolExecutionResult.Error("Cannot access working directory")
            val path = input["path"] as? String
            val searchRoot = if (path.isNullOrBlank()) rootDoc else {
                rootDoc.findRelative(path)
                    ?: return ToolExecutionResult.Error("Path not found: $path")
            }

            val files = mutableListOf<GrepFileContent>()
            walkFiles(searchRoot) { file, filePath ->
                val text = readText(file, context) ?: return@walkFiles
                files += GrepFileContent(path = filePath, content = text)
            }

            val contextLines = (input["-C"] as? Number)?.toInt()
            val request = GrepRequest(
                pattern = pattern,
                glob = input["glob"] as? String,
                outputMode = input["output_mode"] as? String ?: "files_with_matches",
                beforeContext = contextLines ?: (input["-B"] as? Number)?.toInt() ?: 0,
                afterContext = contextLines ?: (input["-A"] as? Number)?.toInt() ?: 0,
                showLineNumbers = input["-n"] as? Boolean ?: true,
                caseInsensitive = input["-i"] as? Boolean ?: false,
                headLimit = (input["head_limit"] as? Number)?.toInt() ?: ApiConstants.MAX_GREP_RESULTS,
                offset = (input["offset"] as? Number)?.toInt() ?: 0,
                multiline = input["multiline"] as? Boolean ?: false
            )
            val response = grepEngine.search(files, request)
            ToolExecutionResult.Success(
                content = response.content,
                truncated = response.truncated
            )
        } catch (e: IllegalArgumentException) {
            ToolExecutionResult.Error("Invalid regular expression: ${e.message}")
        } catch (e: Exception) {
            ToolExecutionResult.Error("Grep failed: ${e.message}")
        }
    }

    private fun readText(file: DocumentFile, context: ToolContext): String? {
        return try {
            context.contentResolver.openInputStream(file.uri)?.use { stream ->
                val bytes = stream.readBytes()
                if (bytes.any { it == 0.toByte() }) return null
                bytes.toString(Charsets.UTF_8)
            }
        } catch (_: Exception) {
            null
        }
    }
}
