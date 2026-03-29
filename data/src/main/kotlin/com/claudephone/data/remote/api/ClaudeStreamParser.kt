package com.claudephone.data.remote.api

import com.claudephone.data.remote.api.dto.StreamEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import timber.log.Timber

/**
 * Parses Claude API SSE events into typed StreamEvent objects.
 * Handles partial JSON accumulation for tool_use input.
 */
class ClaudeStreamParser {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    // Accumulated partial JSON for tool inputs, keyed by block index
    private val jsonAccumulators = mutableMapOf<Int, StringBuilder>()
    // Block type tracking (text vs tool_use), keyed by index
    private val blockTypes = mutableMapOf<Int, String>()
    // Tool metadata per block index
    private val toolMetadata = mutableMapOf<Int, Pair<String, String>>() // index -> (id, name)

    fun reset() {
        jsonAccumulators.clear()
        blockTypes.clear()
        toolMetadata.clear()
    }

    fun parse(eventName: String, data: String): StreamEvent? {
        if (data.isBlank() || data == "[DONE]") return null
        return try {
            val obj = json.parseToJsonElement(data).jsonObject
            when (eventName) {
                "message_start" -> parseMessageStart(obj)
                "content_block_start" -> parseContentBlockStart(obj)
                "content_block_delta" -> parseContentBlockDelta(obj)
                "content_block_stop" -> parseContentBlockStop(obj)
                "message_delta" -> parseMessageDelta(obj)
                "message_stop" -> StreamEvent.MessageStop
                "ping" -> StreamEvent.Ping
                "error" -> parseError(obj)
                else -> null
            }
        } catch (e: Exception) {
            Timber.w(e, "Failed to parse SSE event: $eventName $data")
            null
        }
    }

    private fun parseMessageStart(obj: JsonObject): StreamEvent {
        val message = obj["message"]?.jsonObject ?: return StreamEvent.Ping
        val usage = message["usage"]?.jsonObject
        return StreamEvent.MessageStart(
            messageId = message["id"]?.jsonPrimitive?.content ?: "",
            model = message["model"]?.jsonPrimitive?.content ?: "",
            inputTokens = usage?.get("input_tokens")?.jsonPrimitive?.int ?: 0
        )
    }

    private fun parseContentBlockStart(obj: JsonObject): StreamEvent {
        val index = obj["index"]?.jsonPrimitive?.int ?: 0
        val block = obj["content_block"]?.jsonObject ?: return StreamEvent.Ping
        val type = block["type"]?.jsonPrimitive?.content ?: "text"
        blockTypes[index] = type

        return if (type == "tool_use") {
            val toolId = block["id"]?.jsonPrimitive?.content ?: ""
            val toolName = block["name"]?.jsonPrimitive?.content ?: ""
            toolMetadata[index] = toolId to toolName
            jsonAccumulators[index] = StringBuilder()
            StreamEvent.ContentBlockStart(index, type, toolId, toolName)
        } else {
            StreamEvent.ContentBlockStart(index, type)
        }
    }

    private fun parseContentBlockDelta(obj: JsonObject): StreamEvent {
        val index = obj["index"]?.jsonPrimitive?.int ?: 0
        val delta = obj["delta"]?.jsonObject ?: return StreamEvent.Ping
        val type = delta["type"]?.jsonPrimitive?.content ?: ""

        return when (type) {
            "text_delta" -> {
                val text = delta["text"]?.jsonPrimitive?.content ?: ""
                StreamEvent.TextDelta(index, text)
            }
            "input_json_delta" -> {
                val partialJson = delta["partial_json"]?.jsonPrimitive?.content ?: ""
                jsonAccumulators.getOrPut(index) { StringBuilder() }.append(partialJson)
                StreamEvent.InputJsonDelta(index, partialJson)
            }
            else -> StreamEvent.Ping
        }
    }

    private fun parseContentBlockStop(obj: JsonObject): StreamEvent {
        val index = obj["index"]?.jsonPrimitive?.int ?: 0
        return StreamEvent.ContentBlockStop(index)
    }

    private fun parseMessageDelta(obj: JsonObject): StreamEvent {
        val delta = obj["delta"]?.jsonObject
        val usage = obj["usage"]?.jsonObject
        return StreamEvent.MessageDelta(
            stopReason = delta?.get("stop_reason")?.jsonPrimitive?.content,
            outputTokens = usage?.get("output_tokens")?.jsonPrimitive?.int ?: 0
        )
    }

    private fun parseError(obj: JsonObject): StreamEvent {
        val error = obj["error"]?.jsonObject ?: obj
        return StreamEvent.ApiError(
            type = error["type"]?.jsonPrimitive?.content ?: "error",
            message = error["message"]?.jsonPrimitive?.content ?: "Unknown error"
        )
    }

    /** Get accumulated tool input JSON for a given block index, as a parsed map */
    fun getAccumulatedToolInput(index: Int): String? =
        jsonAccumulators[index]?.toString()?.takeIf { it.isNotBlank() }

    fun getToolMetadata(index: Int): Pair<String, String>? = toolMetadata[index]
}
