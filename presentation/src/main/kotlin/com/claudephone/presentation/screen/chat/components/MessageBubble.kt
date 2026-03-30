package com.claudephone.presentation.screen.chat.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.claudephone.core.model.ContentBlock
import com.claudephone.core.model.MessageRole
import com.claudephone.core.model.SourceReference
import com.claudephone.presentation.screen.chat.UiMessage

@Composable
fun MessageBubble(
    message: UiMessage,
    modifier: Modifier = Modifier
) {
    val isUser = message.role == MessageRole.USER
    val alignment = if (isUser) Alignment.End else Alignment.Start
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = alignment
    ) {
        if (message.isStreaming && message.streamingText.isEmpty() && message.activeToolCalls.isEmpty()) {
            ThinkingIndicator()
        } else {
            val bubbleColor = if (isUser) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
            val textColor = if (isUser) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurface
            }

            Surface(
                color = bubbleColor,
                shape = RoundedCornerShape(
                    topStart = if (isUser) 18.dp else 4.dp,
                    topEnd = if (isUser) 4.dp else 18.dp,
                    bottomStart = 18.dp,
                    bottomEnd = 18.dp
                ),
                modifier = Modifier.widthIn(max = 320.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    val textToShow = if (message.isStreaming) {
                        message.streamingText
                    } else {
                        message.displayContent
                            .filterIsInstance<ContentBlock.Text>()
                            .joinToString("") { it.text }
                    }

                    if (textToShow.isNotEmpty()) {
                        MarkdownText(
                            text = textToShow,
                            color = textColor,
                            isStreaming = message.isStreaming
                        )
                    }

                    message.activeToolCalls.forEach { toolCall ->
                        Spacer(Modifier.height(8.dp))
                        ToolCallCard(toolCall = toolCall)
                    }

                    val sources = extractSources(message.displayContent)
                    if (!isUser && sources.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Sources",
                                style = MaterialTheme.typography.labelMedium,
                                color = textColor.copy(alpha = 0.8f)
                            )
                            sources.forEach { source ->
                                Text(
                                    text = "${source.label ?: "Source"}: ${source.title}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = textColor.copy(alpha = 0.9f),
                                    modifier = Modifier.clickable {
                                        runCatching { uriHandler.openUri(source.url) }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (!isUser && !message.isStreaming && message.outputTokens != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = buildString {
                        message.outputTokens?.let { append("${it}t") }
                        message.costUsd?.let {
                            if (it > 0) append(" | ${"$%.4f".format(it)}")
                        }
                        message.durationMs?.let { append(" | ${it / 1000.0}s") }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                    fontSize = 10.sp
                )
            }
        }
    }
}

private fun extractSources(content: List<ContentBlock>): List<SourceReference> {
    return buildList {
        content.filterIsInstance<ContentBlock.Text>().forEach { block ->
            block.citations.forEach { citation ->
                val url = citation.url ?: return@forEach
                add(
                    SourceReference(
                        title = citation.title ?: citation.documentTitle ?: url,
                        url = url,
                        label = "Citation"
                    )
                )
            }
        }
        content.filterIsInstance<ContentBlock.WebSearchToolResult>().forEach { block ->
            block.results.forEach { result ->
                add(SourceReference(title = result.title, url = result.url, label = "Search"))
            }
        }
        content.filterIsInstance<ContentBlock.WebFetchToolResult>().forEach { block ->
            val result = block.result ?: return@forEach
            add(
                SourceReference(
                    title = result.content.title ?: result.url,
                    url = result.url,
                    label = "Fetch"
                )
            )
        }
    }.distinctBy { "${it.label}:${it.url}" }
}

@Composable
private fun ThinkingIndicator() {
    val infiniteTransition = rememberInfiniteTransition(label = "thinking")

    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        repeat(3) { index ->
            val alpha by infiniteTransition.animateFloat(
                initialValue = 0.3f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = 600,
                        delayMillis = index * 150,
                        easing = LinearEasing
                    ),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "dot$index"
            )
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .alpha(alpha)
                    .background(
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        RoundedCornerShape(50)
                    )
            )
        }
    }
}

@Composable
private fun MarkdownText(
    text: String,
    color: Color,
    isStreaming: Boolean,
    modifier: Modifier = Modifier
) {
    val segments = parseSimpleMarkdown(text)
    Column(modifier = modifier) {
        segments.forEach { segment ->
            when (segment) {
                is MarkdownSegment.PlainText -> Text(
                    text = segment.text + if (isStreaming) " |" else "",
                    color = color,
                    style = MaterialTheme.typography.bodyMedium
                )

                is MarkdownSegment.CodeBlock -> {
                    Surface(
                        color = Color.Black.copy(alpha = 0.3f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = segment.code,
                            color = Color(0xFF90EE90),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }

                is MarkdownSegment.InlineCode -> Text(
                    text = segment.code,
                    color = Color(0xFFFFB74D),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp
                )
            }
        }
    }
}

sealed interface MarkdownSegment {
    data class PlainText(val text: String) : MarkdownSegment
    data class CodeBlock(val language: String, val code: String) : MarkdownSegment
    data class InlineCode(val code: String) : MarkdownSegment
}

fun parseSimpleMarkdown(text: String): List<MarkdownSegment> {
    val segments = mutableListOf<MarkdownSegment>()
    val codeBlockPattern = Regex("```(\\w*)\\n([\\s\\S]*?)```", RegexOption.MULTILINE)
    var lastEnd = 0

    for (match in codeBlockPattern.findAll(text)) {
        if (match.range.first > lastEnd) {
            val beforeText = text.substring(lastEnd, match.range.first)
            segments.addAll(parseInlineMarkdown(beforeText))
        }
        segments.add(
            MarkdownSegment.CodeBlock(
                language = match.groupValues[1],
                code = match.groupValues[2].trimEnd()
            )
        )
        lastEnd = match.range.last + 1
    }

    if (lastEnd < text.length) {
        segments.addAll(parseInlineMarkdown(text.substring(lastEnd)))
    }

    return segments.ifEmpty { listOf(MarkdownSegment.PlainText(text)) }
}

private fun parseInlineMarkdown(text: String): List<MarkdownSegment> {
    if (!text.contains('`')) return listOf(MarkdownSegment.PlainText(text))
    val segments = mutableListOf<MarkdownSegment>()
    val inlinePattern = Regex("`([^`]+)`")
    var lastEnd = 0
    for (match in inlinePattern.findAll(text)) {
        if (match.range.first > lastEnd) {
            segments.add(MarkdownSegment.PlainText(text.substring(lastEnd, match.range.first)))
        }
        segments.add(MarkdownSegment.InlineCode(match.groupValues[1]))
        lastEnd = match.range.last + 1
    }
    if (lastEnd < text.length) {
        segments.add(MarkdownSegment.PlainText(text.substring(lastEnd)))
    }
    return segments
}
