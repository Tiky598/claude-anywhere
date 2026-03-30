package com.claudephone.data.remote.api

import com.claudephone.core.constants.ApiConstants
import com.claudephone.data.remote.api.dto.MessagesRequest
import com.claudephone.data.remote.api.dto.MessagesResponse
import com.claudephone.data.remote.api.dto.ResponseContentBlockDto
import com.claudephone.data.remote.api.dto.StreamEvent
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import timber.log.Timber
import java.io.IOException

class ClaudeApiService(
    private val httpClient: OkHttpClient,
    private val sseClient: OkHttpClient,
    private val baseUrlProvider: () -> String
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = false
        explicitNulls = false
    }

    @Volatile
    private var preferNonStreamingBaseUrl: String? = null

    fun streamMessage(request: MessagesRequest): Flow<StreamEvent> = callbackFlow {
        val baseUrl = normalizedBaseUrl()
        val streamRequest = request.copy(stream = true)

        if (preferNonStreamingBaseUrl == baseUrl) {
            launchNonStreamingFallback(
                scope = this,
                baseUrl = baseUrl,
                request = streamRequest,
                reason = "streaming was previously rejected by this endpoint"
            )
            awaitClose {}
            return@callbackFlow
        }

        val body = json.encodeToString(streamRequest)
            .toRequestBody("application/json".toMediaType())

        val httpRequest = Request.Builder()
            .url(resolveMessagesUrl(baseUrl))
            .post(body)
            .applyRequestHeaders(streamRequest)
            .build()

        Timber.tag("ClaudeApi").d("Starting SSE request to %s", httpRequest.url)

        val parser = ClaudeStreamParser()
        var fallbackStarted = false
        lateinit var eventSource: EventSource

        val listener = object : EventSourceListener() {
            override fun onEvent(
                eventSource: EventSource,
                id: String?,
                type: String?,
                data: String
            ) {
                val event = parser.parse(type ?: "message", data) ?: return
                trySend(event)

                if (event is StreamEvent.ContentBlockStop) {
                    parser.getAccumulatedToolInput(event.index)?.let { toolInput ->
                        parser.getToolMetadata(event.index)?.let { meta ->
                            trySend(
                                StreamEvent.ToolInputReady(
                                    index = event.index,
                                    toolId = meta.first,
                                    toolName = meta.second,
                                    inputJson = toolInput,
                                    isServerTool = meta.third
                                )
                            )
                        }
                    }
                    parser.getTextCitations(event.index)?.takeIf { it.isNotEmpty() }?.let {
                        trySend(StreamEvent.TextCitationsReady(event.index, it))
                    }
                    parser.getWebSearchResult(event.index)?.let { trySend(it) }
                    parser.getWebFetchResult(event.index)?.let { trySend(it) }
                }

                if (event is StreamEvent.MessageStop) {
                    close()
                }
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                val responseBody = response?.let {
                    try {
                        it.body?.string()?.trim().orEmpty().take(500)
                    } catch (_: Exception) {
                        ""
                    }
                }

                val message = when {
                    response != null && !responseBody.isNullOrBlank() ->
                        "HTTP ${response.code}: $responseBody"
                    response != null ->
                        "HTTP ${response.code}: ${response.message}"
                    t != null ->
                        t.message ?: "Unknown error"
                    else ->
                        "Unknown SSE failure"
                }

                Timber.e(t, "SSE failure: $message")

                if (!fallbackStarted && shouldFallbackToNonStreaming(response, responseBody)) {
                    fallbackStarted = true
                    eventSource.cancel()
                    launchNonStreamingFallback(
                        scope = this@callbackFlow,
                        baseUrl = baseUrl,
                        request = streamRequest,
                        reason = message
                    )
                    return
                }

                close(IOException(message, t))
            }

            override fun onClosed(eventSource: EventSource) {
                close()
            }
        }

        eventSource = EventSources.createFactory(sseClient)
            .newEventSource(httpRequest, listener)

        awaitClose {
            eventSource.cancel()
            parser.reset()
        }
    }

    suspend fun sendMessage(request: MessagesRequest): Result<MessagesResponse> {
        val baseUrl = normalizedBaseUrl()
        return sendMessageInternal(baseUrl, request.copy(stream = false))
    }

    fun currentBaseUrl(): String = normalizedBaseUrl()

    private fun normalizedBaseUrl(): String = baseUrlProvider().trim().trimEnd('/')

    private fun resolveMessagesUrl(baseUrl: String): String = when {
        baseUrl.endsWith("/v1/messages") -> baseUrl
        baseUrl.endsWith("/v1") -> "$baseUrl/messages"
        else -> "$baseUrl${ApiConstants.MESSAGES_ENDPOINT}"
    }

    private fun shouldFallbackToNonStreaming(
        response: Response?,
        responseBody: String?
    ): Boolean {
        val code = response?.code ?: return false
        if (code == 401 || code == 403) return false
        if (code in setOf(400, 404, 405, 415, 422, 429, 500, 502, 503, 504)) return true

        val body = responseBody.orEmpty().lowercase()
        return listOf("stream", "sse", "event-stream", "proxy", "gateway").any { it in body }
    }

    private fun launchNonStreamingFallback(
        scope: ProducerScope<StreamEvent>,
        baseUrl: String,
        request: MessagesRequest,
        reason: String
    ) {
        scope.launch {
            Timber.tag("ClaudeApi").w(
                "Retrying request without SSE for %s because: %s",
                baseUrl,
                reason
            )

            val fallback = sendMessageInternal(baseUrl, request.copy(stream = false))
            if (fallback.isSuccess) {
                preferNonStreamingBaseUrl = baseUrl
                scope.emitSyntheticResponse(fallback.getOrThrow())
                scope.close()
            } else {
                val error = fallback.exceptionOrNull()
                val detail = error?.message?.takeIf { it.isNotBlank() }
                    ?: error?.cause?.message?.takeIf { it.isNotBlank() }
                    ?: error?.javaClass?.simpleName
                    ?: "unknown fallback failure"
                scope.close(
                    IOException(
                        "Streaming failed and fallback also failed: $detail",
                        error
                    )
                )
            }
        }
    }

    private suspend fun ProducerScope<StreamEvent>.emitSyntheticResponse(
        response: MessagesResponse
    ) {
        trySend(
            StreamEvent.MessageStart(
                messageId = response.id,
                model = response.model,
                inputTokens = response.usage.inputTokens
            )
        )

        response.content.forEachIndexed { index, block ->
            when (block) {
                is ResponseContentBlockDto.Text -> {
                    trySend(StreamEvent.ContentBlockStart(index, "text"))
                    trySend(StreamEvent.TextDelta(index, block.text))
                    if (block.citations.isNotEmpty()) {
                        trySend(StreamEvent.TextCitationsReady(index, block.citations))
                    }
                    trySend(StreamEvent.ContentBlockStop(index))
                }

                is ResponseContentBlockDto.ToolUse -> {
                    trySend(
                        StreamEvent.ContentBlockStart(
                            index = index,
                            type = "tool_use",
                            toolId = block.id,
                            toolName = block.name
                        )
                    )
                    trySend(
                        StreamEvent.ToolInputReady(
                            index = index,
                            toolId = block.id,
                            toolName = block.name,
                            inputJson = json.encodeToString(block.input),
                            isServerTool = false
                        )
                    )
                    trySend(StreamEvent.ContentBlockStop(index))
                }

                is ResponseContentBlockDto.ServerToolUse -> {
                    trySend(
                        StreamEvent.ContentBlockStart(
                            index = index,
                            type = "server_tool_use",
                            toolId = block.id,
                            toolName = block.name
                        )
                    )
                    trySend(
                        StreamEvent.ToolInputReady(
                            index = index,
                            toolId = block.id,
                            toolName = block.name,
                            inputJson = json.encodeToString(block.input),
                            isServerTool = true
                        )
                    )
                    trySend(StreamEvent.ContentBlockStop(index))
                }

                is ResponseContentBlockDto.WebSearchToolResult -> {
                    trySend(StreamEvent.ContentBlockStart(index, "web_search_tool_result"))
                    trySend(
                        StreamEvent.WebSearchResultReady(
                            index = index,
                            toolUseId = block.toolUseId,
                            results = block.content,
                            errorCode = block.errorCode
                        )
                    )
                    trySend(StreamEvent.ContentBlockStop(index))
                }

                is ResponseContentBlockDto.WebFetchToolResult -> {
                    trySend(StreamEvent.ContentBlockStart(index, "web_fetch_tool_result"))
                    trySend(
                        StreamEvent.WebFetchResultReady(
                            index = index,
                            toolUseId = block.toolUseId,
                            url = block.url,
                            content = block.content,
                            retrievedAt = block.retrievedAt,
                            errorCode = block.errorCode
                        )
                    )
                    trySend(StreamEvent.ContentBlockStop(index))
                }
            }
        }

        trySend(
            StreamEvent.MessageDelta(
                stopReason = response.stopReason,
                outputTokens = response.usage.outputTokens
            )
        )
        trySend(StreamEvent.MessageStop)
    }

    private suspend fun sendMessageInternal(
        baseUrl: String,
        request: MessagesRequest
    ): Result<MessagesResponse> {
        return try {
            val body = json.encodeToString(request.copy(stream = false))
                .toRequestBody("application/json".toMediaType())

            val httpRequest = Request.Builder()
                .url(resolveMessagesUrl(baseUrl))
                .post(body)
                .applyRequestHeaders(request)
                .build()

            httpClient.newCall(httpRequest).execute().use { response ->
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string() ?: ""
                    val detail = errorBody.ifBlank { response.message.ifBlank { "Empty error body" } }
                    return Result.failure(IOException("HTTP ${response.code}: $detail"))
                }

                val responseBody = response.body?.string()
                    ?: return Result.failure(IOException("Empty response body"))
                val parsed = json.decodeFromString<MessagesResponse>(responseBody)
                Result.success(parsed)
            }
        } catch (e: Exception) {
            Timber.e(e, "sendMessage failed")
            Result.failure(e)
        }
    }

    private fun Request.Builder.applyRequestHeaders(request: MessagesRequest): Request.Builder {
        if (request.tools.orEmpty().any { it.type == "web_fetch_20250910" }) {
            header(ApiConstants.HEADER_BETA, "web-fetch-2025-09-10")
        }
        return this
    }
}
