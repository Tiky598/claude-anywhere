package com.claudephone.presentation.screen.chat.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.claudephone.presentation.screen.chat.UiToolCall
import com.claudephone.presentation.screen.chat.UiToolCallStatus

@Composable
fun ToolCallCard(
    toolCall: UiToolCall,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            // Header row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                // Status icon
                ToolStatusIcon(toolCall.status)
                Spacer(Modifier.width(8.dp))

                // Tool name + icon
                Icon(
                    imageVector = Icons.Default.Build,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = toolCall.toolName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontFamily = FontFamily.Monospace
                )

                Spacer(Modifier.weight(1f))

                // Execution time
                toolCall.executionMs?.let {
                    Text(
                        text = "${it}ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                        fontSize = 10.sp
                    )
                    Spacer(Modifier.width(4.dp))
                }

                // Expand/collapse icon
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp
                    else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                )
            }

            // Expanded content: input + result
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp)
                        )
                        .padding(10.dp)
                ) {
                    // Input
                    if (toolCall.inputJson.isNotEmpty()) {
                        Text(
                            text = "Input",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = formatJson(toolCall.inputJson),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                            maxLines = 20,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Result
                    toolCall.result?.let { result ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (toolCall.isError) "Error" else "Result",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (toolCall.isError) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = result,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = if (toolCall.isError) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                            maxLines = 30,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolStatusIcon(status: UiToolCallStatus) {
    when (status) {
        UiToolCallStatus.EXECUTING -> {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary
            )
        }
        UiToolCallStatus.COMPLETED -> {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Completed",
                tint = Color(0xFF4CAF50),
                modifier = Modifier.size(14.dp)
            )
        }
        UiToolCallStatus.FAILED -> {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Failed",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(14.dp)
            )
        }
        UiToolCallStatus.AWAITING_PERMISSION -> {
            Icon(
                imageVector = Icons.Default.Build,
                contentDescription = "Awaiting permission",
                tint = Color(0xFFFF9800),
                modifier = Modifier.size(14.dp)
            )
        }
        UiToolCallStatus.PENDING -> {
            val infiniteTransition = rememberInfiniteTransition(label = "pending")
            val rotation by infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1500, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "rotation"
            )
            Icon(
                imageVector = Icons.Default.Build,
                contentDescription = "Pending",
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                modifier = Modifier.size(14.dp).rotate(rotation)
            )
        }
    }
}

private fun formatJson(json: String): String {
    return try {
        // Simple pretty-print: add newlines after { [ , }
        var indent = 0
        val result = StringBuilder()
        var inString = false
        for (char in json) {
            when {
                char == '"' && (result.isEmpty() || result.last() != '\\') -> {
                    inString = !inString
                    result.append(char)
                }
                inString -> result.append(char)
                char == '{' || char == '[' -> {
                    indent++
                    result.append(char)
                    result.append('\n')
                    result.append("  ".repeat(indent))
                }
                char == '}' || char == ']' -> {
                    indent--
                    result.append('\n')
                    result.append("  ".repeat(indent))
                    result.append(char)
                }
                char == ',' -> {
                    result.append(char)
                    result.append('\n')
                    result.append("  ".repeat(indent))
                }
                char == ':' -> result.append(": ")
                else -> result.append(char)
            }
        }
        result.toString()
    } catch (e: Exception) {
        json
    }
}
