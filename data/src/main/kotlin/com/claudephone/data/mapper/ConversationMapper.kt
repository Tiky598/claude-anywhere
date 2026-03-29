package com.claudephone.data.mapper

import com.claudephone.core.model.Conversation
import com.claudephone.core.model.ContentBlock
import com.claudephone.core.model.Message
import com.claudephone.core.model.MessageMetadata
import com.claudephone.core.model.MessageRole
import com.claudephone.core.model.StopReason
import com.claudephone.data.local.db.entity.ConversationEntity
import com.claudephone.data.local.db.entity.MessageEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

fun ConversationEntity.toDomain() = Conversation(
    id = id,
    title = title,
    workingDirectoryUri = workingDirUri,
    systemPrompt = systemPrompt,
    model = model,
    createdAt = createdAt,
    updatedAt = updatedAt,
    totalInputTokens = totalInputTokens,
    totalOutputTokens = totalOutputTokens,
    totalCostUsd = totalCostUsd,
    isPinned = isPinned
)

fun Conversation.toEntity() = ConversationEntity(
    id = id,
    title = title,
    workingDirUri = workingDirectoryUri,
    systemPrompt = systemPrompt,
    model = model,
    isPinned = isPinned,
    totalInputTokens = totalInputTokens,
    totalOutputTokens = totalOutputTokens,
    totalCostUsd = totalCostUsd,
    createdAt = createdAt,
    updatedAt = updatedAt
)

fun MessageEntity.toDomain(): Message {
    val contentBlocks = try {
        json.decodeFromString<List<ContentBlock>>(contentJson)
    } catch (e: Exception) {
        listOf(ContentBlock.Text(contentJson))
    }
    return Message(
        id = id,
        conversationId = conversationId,
        role = when (role) {
            "user" -> MessageRole.USER
            "assistant" -> MessageRole.ASSISTANT
            else -> MessageRole.SYSTEM
        },
        content = contentBlocks,
        tokenCount = (inputTokens ?: 0) + (outputTokens ?: 0),
        costUsd = costUsd,
        createdAt = createdAt,
        sortOrder = sortOrder,
        metadata = MessageMetadata(
            model = model,
            stopReason = stopReason?.let {
                runCatching { StopReason.valueOf(it.uppercase()) }.getOrNull()
            },
            inputTokens = inputTokens,
            outputTokens = outputTokens,
            durationMs = durationMs
        )
    )
}

fun Message.toEntity() = MessageEntity(
    id = id,
    conversationId = conversationId,
    role = when (role) {
        MessageRole.USER -> "user"
        MessageRole.ASSISTANT -> "assistant"
        MessageRole.SYSTEM -> "system"
    },
    contentJson = json.encodeToString(content),
    inputTokens = metadata?.inputTokens,
    outputTokens = metadata?.outputTokens,
    costUsd = costUsd,
    model = metadata?.model,
    stopReason = metadata?.stopReason?.name?.lowercase(),
    durationMs = metadata?.durationMs,
    createdAt = createdAt,
    sortOrder = sortOrder
)
