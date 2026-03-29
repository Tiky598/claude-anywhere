package com.claudephone.tool.impl

import androidx.documentfile.provider.DocumentFile
import com.claudephone.domain.tool.Tool
import com.claudephone.domain.tool.ToolContext
import com.claudephone.domain.tool.ToolExecutionResult
import javax.inject.Inject

class GlobTool @Inject constructor() : Tool {
    override val name = "Glob"
    override val description = """
        Find files matching a glob pattern in the working directory.
        Returns matching paths sorted by modification time (newest first).
        Supports * (any chars except /), ** (any path segments), ? (single char).
    """.trimIndent()

    override val inputSchema: Map<String, Any> = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "pattern" to mapOf("type" to "string", "description" to "Glob pattern, e.g. '**/*.kt', 'src/*.ts'"),
            "path" to mapOf("type" to "string", "description" to "Subdirectory to search in (optional)")
        ),
        "required" to listOf("pattern")
    )

    override val requiresPermission = false

    override suspend fun execute(input: Map<String, Any?>, context: ToolContext): ToolExecutionResult {
        val pattern = input["pattern"] as? String
            ?: return ToolExecutionResult.Error("Missing required parameter: pattern")
        val subPath = input["path"] as? String

        val workingDir = context.workingDirectoryUri
            ?: return ToolExecutionResult.Error("No working directory selected.")

        return try {
            val rootDoc = DocumentFile.fromTreeUri(context.appContext, workingDir)
                ?: return ToolExecutionResult.Error("Cannot access working directory")

            val searchRoot = if (subPath != null) {
                findDocumentFile(rootDoc, subPath)
                    ?: return ToolExecutionResult.Error("Path not found: $subPath")
            } else rootDoc

            val regex = globToRegex(pattern)
            val matches = mutableListOf<Pair<String, Long>>()
            collectMatches(searchRoot, "", regex, matches)

            if (matches.isEmpty()) {
                return ToolExecutionResult.Success("No files found matching: $pattern")
            }

            val sorted = matches.sortedByDescending { it.second }
            val truncated = sorted.size > 500
            val displayList = if (truncated) sorted.take(500) else sorted
            val result = displayList.joinToString("\n") { it.first }

            ToolExecutionResult.Success(
                if (truncated) "$result\n\n[Showing 500 of ${sorted.size} matches]" else result,
                truncated
            )
        } catch (e: Exception) {
            ToolExecutionResult.Error("Glob failed: ${e.message}")
        }
    }

    private fun collectMatches(
        dir: DocumentFile,
        currentPath: String,
        regex: Regex,
        results: MutableList<Pair<String, Long>>
    ) {
        if (results.size > 1000) return
        for (child in dir.listFiles()) {
            val name = child.name ?: continue
            val childPath = if (currentPath.isEmpty()) name else "$currentPath/$name"
            if (child.isDirectory) {
                collectMatches(child, childPath, regex, results)
            } else if (regex.matches(childPath)) {
                results.add(childPath to child.lastModified())
            }
        }
    }

    private fun globToRegex(glob: String): Regex {
        val sb = StringBuilder("^")
        var i = 0
        while (i < glob.length) {
            when {
                glob[i] == '*' && i + 1 < glob.length && glob[i + 1] == '*' -> {
                    sb.append(".*")
                    i += 2
                    if (i < glob.length && glob[i] == '/') i++
                }
                glob[i] == '*' -> { sb.append("[^/]*"); i++ }
                glob[i] == '?' -> { sb.append("[^/]"); i++ }
                glob[i] == '.' -> { sb.append("\\."); i++ }
                else -> { sb.append(Regex.escape(glob[i].toString())); i++ }
            }
        }
        sb.append("$")
        return Regex(sb.toString())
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
