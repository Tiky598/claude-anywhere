package com.claudephone.data.remote.api

import com.claudephone.core.model.Citation
import com.claudephone.core.model.ToolResultDocument
import com.claudephone.core.model.WebSearchResultItem
import com.claudephone.data.remote.api.dto.StreamEvent
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import timber.log.Timber

class ClaudeStreamParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = false
        explicitNulls = false
    }

    private val jsonAccumulators = mutableMapOf<Int, StringBuilder>()
    private val blockTypes = mutableMapOf<Int, String>()
    private val toolMetadata = mutableMapOf<Int, Triple<String, String, Boolean>>()
    private val textCitations = mutableMapOf<Int, List<Citation>>()
    private val webSearchResults = mutableMapOf<Int, StreamEvent.WebSearchResultReady>()
    private val webFetchResults = mutableMapOf<Int, StreamEvent.WebFetchResultReady>()

    fun reset() {
        jsonAccumulators.clear()
        blockTypes.clear()
        toolMetadata.clear()
        textCitations.clear()
        webSearchResults.clear()
        webFetchResults.clear()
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

        when (type) {
            "tool_use" -> {
                val toolId = block["id"]?.jsonPrimitive?.content ?: ""
                val toolName = block["name"]?.jsonPrimitive?.content ?: ""
                toolMetadata[index] = Triple(toolId, toolName, false)
                jsonAccumulators[index] = StringBuilder()
                return StreamEvent.ContentBlockStart(index, type, toolId, toolName)
            }

            "server_tool_use" -> {
                val toolId = block["id"]?.jsonPrimitive?.content ?: ""
                val toolName = block["name"]?.jsonPrimitive?.content ?: ""
                toolMetadata[index] = Triple(toolId, toolName, true)
                val input = block["input"]
                if (input != null) {
                    jsonAccumulators[index] = StringBuilder(json.encodeToString(input))
                }
                return StreamEvent.ContentBlockStart(index, type, toolId, toolName)
            }

            "text" -> {
                block["citations"]?.jsonArray?.let { citations ->
                    textCitations[index] = decodeCitations(citations)
                }
            }

            "web_search_tool_result" -> {
                webSearchResults[index] = StreamEvent.WebSearchResultReady(
                    index = index,
                    toolUseId = block["tool_use_id"]?.jsonPrimitive?.content ?: "",
                    results = decodeWebSearchResults(block["content"]?.jsonArray),
                    errorCode = block["error_code"]?.jsonPrimitive?.content
                )
            }

            "web_fetch_tool_result" -> {
                webFetchResults[index] = StreamEvent.WebFetchResultReady(
                    index = index,
                    toolUseId = block["tool_use_id"]?.jsonPrimitive?.content ?: "",
                    url = block["url"]?.jsonPrimitive?.contentOrNull,
                    content = block["content"]?.let { json.decodeFromJsonElement<ToolResultDocument>(it) },
                    retrievedAt = block["retrieved_at"]?.jsonPrimitive?.contentOrNull,
                    errorCode = block["error_code"]?.jsonPrimitive?.contentOrNull
                )
            }
        }

        return StreamEvent.ContentBlockStart(index, type)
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

            "citations_delta" -> {
                val citations = when {
                    delta["citation"] != null -> listOf(
                        json.decodeFromJsonElement<Citation>(delta.getValue("citation"))
                    )
                    delta["citations"] != null -> decodeCitations(delta.getValue("citations").jsonArray)
                    else -> emptyList()
                }
                if (citations.isNotEmpty()) {
                    textCitations[index] = textCitations[index].orEmpty() + citations
                    StreamEvent.TextCitationsReady(index, textCitations[index].orEmpty())
                } else {
                    StreamEvent.Ping
                }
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

    fun getAccumulatedToolInput(index: Int): String? =
        jsonAccumulators[index]?.toString()?.takeIf { it.isNotBlank() }

    fun getToolMetadata(index: Int): Triple<String, String, Boolean>? = toolMetadata[index]

    fun getTextCitations(index: Int): List<Citation>? = textCitations[index]

    fun getWebSearchResult(index: Int): StreamEvent.WebSearchResultReady? = webSearchResults[index]

    fun getWebFetchResult(index: Int): StreamEvent.WebFetchResultReady? = webFetchResults[index]

    private fun decodeCitations(array: JsonArray): List<Citation> =
        array.mapNotNull { element ->
            runCatching { json.decodeFromJsonElement<Citation>(element) }.getOrNull()
        }

    private fun decodeWebSearchResults(array: JsonArray?): List<WebSearchResultItem> {
        if (array == null) return emptyList()
        return array.mapNotNull { element ->
            runCatching { json.decodeFromJsonElement<WebSearchResultItem>(element) }.getOrNull()
        }
    }
}
