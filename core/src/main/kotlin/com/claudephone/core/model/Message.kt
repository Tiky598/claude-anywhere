package com.claudephone.core.model

import kotlinx.serialization.Serializable

enum class MessageRole {
    USER, ASSISTANT, SYSTEM
}

enum class StopReason {
    END_TURN, TOOL_USE, MAX_TOKENS, STOP_SEQUENCE, PAUSE_TURN
}

@Serializable
data class MessageMetadata(
    val model: String? = null,
    val stopReason: StopReason? = null,
    val inputTokens: Int? = null,
    val outputTokens: Int? = null,
    val cacheCreationInputTokens: Int? = null,
    val cacheReadInputTokens: Int? = null,
    val durationMs: Long? = null
)

data class Message(
    val id: String,
    val conversationId: String,
    val role: MessageRole,
    val content: List<ContentBlock>,
    val tokenCount: Int? = null,
    val costUsd: Double? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val sortOrder: Int = 0,
    val metadata: MessageMetadata? = null
) {
    val textContent: String
        get() = content.filterIsInstance<ContentBlock.Text>().joinToString("") { it.text }

    val sourceReferences: List<SourceReference>
        get() = buildList {
            content.filterIsInstance<ContentBlock.Text>().forEach { block ->
                block.citations
                    .mapNotNull { citation ->
                        val url = citation.url ?: return@mapNotNull null
                        val title = citation.title
                            ?: citation.documentTitle
                            ?: url
                        SourceReference(title = title, url = url, label = "Citation")
                    }
                    .forEach(::add)
            }
            content.filterIsInstance<ContentBlock.WebSearchToolResult>().forEach { block ->
                block.results.forEach { result ->
                    add(
                        SourceReference(
                            title = result.title,
                            url = result.url,
                            label = "Search"
                        )
                    )
                }
            }
            content.filterIsInstance<ContentBlock.WebFetchToolResult>().forEach { block ->
                val fetchResult = block.result ?: return@forEach
                add(
                    SourceReference(
                        title = fetchResult.content.title ?: fetchResult.url,
                        url = fetchResult.url,
                        label = "Fetch"
                    )
                )
            }
        }.distinctBy { "${it.label}:${it.url}" }
}
