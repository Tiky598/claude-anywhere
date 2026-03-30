package com.claudephone.tool.search

import com.claudephone.core.constants.ApiConstants

data class GrepFileContent(
    val path: String,
    val content: String
)

data class GrepRequest(
    val pattern: String,
    val glob: String? = null,
    val outputMode: String = "files_with_matches",
    val beforeContext: Int = 0,
    val afterContext: Int = 0,
    val showLineNumbers: Boolean = true,
    val caseInsensitive: Boolean = false,
    val headLimit: Int = ApiConstants.MAX_GREP_RESULTS,
    val offset: Int = 0,
    val multiline: Boolean = false
)

data class GrepResponse(
    val content: String,
    val truncated: Boolean
)

class GrepEngine {

    fun search(files: List<GrepFileContent>, request: GrepRequest): GrepResponse {
        val globRegex = request.glob?.let(::globToRegex)
        val options = buildSet {
            if (request.caseInsensitive) add(RegexOption.IGNORE_CASE)
            if (request.multiline) add(RegexOption.DOT_MATCHES_ALL)
            add(RegexOption.MULTILINE)
        }
        val regex = Regex(request.pattern, options)

        val matchedFiles = files.filter { file ->
            (globRegex == null || globRegex.matches(file.path)) && regex.containsMatchIn(file.content)
        }

        if (matchedFiles.isEmpty()) {
            return GrepResponse("No matches found.", truncated = false)
        }

        val rawItems = when (request.outputMode) {
            "count" -> matchedFiles.map { file ->
                val count = regex.findAll(file.content).count()
                "${file.path}:$count"
            }
            "content" -> matchedFiles.flatMap { file ->
                renderContentMatches(file, regex, request)
            }
            else -> matchedFiles.map { it.path }
        }

        val effectiveOffset = request.offset.coerceAtLeast(0)
        val sliced = rawItems.drop(effectiveOffset)
        val limited = if (request.headLimit == 0) sliced else sliced.take(request.headLimit)
        val truncated = limited.size < sliced.size

        return GrepResponse(
            content = limited.joinToString("\n").ifBlank { "No matches found." },
            truncated = truncated
        )
    }

    private fun renderContentMatches(
        file: GrepFileContent,
        regex: Regex,
        request: GrepRequest
    ): List<String> {
        if (request.multiline) {
            return regex.findAll(file.content).mapIndexed { index, match ->
                val preview = match.value.replace("\n", "\\n")
                "${file.path}:${index + 1}:${preview.take(200)}"
            }.toList()
        }

        val lines = file.content.lines()
        val matches = mutableListOf<String>()
        var lastEnd = -1

        lines.forEachIndexed { index, line ->
            if (!regex.containsMatchIn(line)) return@forEachIndexed

            val start = (index - request.beforeContext).coerceAtLeast(0)
            val end = (index + request.afterContext).coerceAtMost(lines.lastIndex)
            if (start <= lastEnd) return@forEachIndexed
            lastEnd = end

            for (lineIndex in start..end) {
                val prefix = if (request.showLineNumbers) "${file.path}:${lineIndex + 1}:" else "${file.path}:"
                matches += prefix + lines[lineIndex]
            }
        }

        return matches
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
                glob[i] == '*' -> {
                    sb.append("[^/]*")
                    i++
                }
                glob[i] == '?' -> {
                    sb.append("[^/]")
                    i++
                }
                glob[i] == '.' -> {
                    sb.append("\\.")
                    i++
                }
                else -> {
                    sb.append(Regex.escape(glob[i].toString()))
                    i++
                }
            }
        }
        sb.append("$")
        return Regex(sb.toString())
    }
}
