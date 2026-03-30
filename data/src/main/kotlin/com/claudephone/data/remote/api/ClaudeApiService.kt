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
    private data class CompatibilityResponse(
        val response: MessagesResponse,
        val usedToollessRequest: Boolean
    )

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = false
        explicitNulls = false
    }

    @Volatile
    private var preferNonStreamingBaseUrl: String? = null

    @Volatile
    private var disableToolsBaseUrl: String? = null

    /**
     * Streams a messages response as a Flow of SSE events.
     * Falls back to non-streaming when a proxy rejects SSE or tool-heavy requests.
     */
    fun streamMessage(request: MessagesRequest): Flow<StreamEvent> = callbackFlow {
        val baseUrl = normalizedBaseUrl()
        val streamRequest = prepareRequest(baseUrl, request).copy(stream = true)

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
                    val toolInput = parser.getAccumulatedToolInput(event.index)
                    val toolMeta = parser.getToolMetadata(event.index)
                    if (toolInput != null && toolMeta != null) {
                        trySend(
                            StreamEvent.ToolInputReady(
                                index = event.index,
                                toolId = toolMeta.first,
                                toolName = toolMeta.second,
                                inputJson = toolInput
                            )
                        )
                    }
                }

                if (event is StreamEvent.MessageStop) {
                    close()
                }
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                val responseBody = response?.let {
                    try {
                        it.body?.string()?.trim().orEmpty().take(300)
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

    /**
     * Non-streaming message call for simple use cases or retries.
     */
    suspend fun sendMessage(request: MessagesRequest): Result<MessagesResponse> {
        val baseUrl = normalizedBaseUrl()
        val preparedRequest = prepareRequest(baseUrl, request).copy(stream = false)
        return sendMessageInternal(baseUrl, preparedRequest)
    }

    private fun normalizedBaseUrl(): String = baseUrlProvider().trim().trimEnd('/')

    private fun resolveMessagesUrl(baseUrl: String): String = when {
        baseUrl.endsWith("/v1/messages") -> baseUrl
        baseUrl.endsWith("/v1") -> "$baseUrl/messages"
        else -> "$baseUrl${ApiConstants.MESSAGES_ENDPOINT}"
    }

    private fun prepareRequest(baseUrl: String, request: MessagesRequest): MessagesRequest {
        return if (disableToolsBaseUrl == baseUrl && !request.tools.isNullOrEmpty()) {
            request.copy(tools = null)
        } else {
            request
        }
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

    private fun shouldRetryWithoutTools(request: MessagesRequest, error: Throwable?): Boolean {
        if (request.tools.isNullOrEmpty()) return false
        val message = error?.message?.lowercase().orEmpty()
        return message.contains("http 400") ||
            message.contains("http 422") ||
            message.contains("tool") ||
            message.contains("invalid_request") ||
            message.contains("parameter") ||
            message.contains("claude code")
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

            val fallback = sendCompatibleNonStreaming(baseUrl, request)
            if (fallback.isSuccess) {
                val compatibilityResponse = fallback.getOrThrow()
                preferNonStreamingBaseUrl = baseUrl
                if (compatibilityResponse.usedToollessRequest) {
                    disableToolsBaseUrl = baseUrl
                }
                scope.emitSyntheticResponse(compatibilityResponse.response)
                scope.close()
            } else {
                val error = fallback.exceptionOrNull()
                scope.close(
                    IOException(
                        "Streaming failed and fallback also failed: ${error?.message}",
                        error
                    )
                )
            }
        }
    }

    private suspend fun sendCompatibleNonStreaming(
        baseUrl: String,
        request: MessagesRequest
    ): Result<CompatibilityResponse> {
        val firstAttempt = sendMessageInternal(baseUrl, request.copy(stream = false))
        if (firstAttempt.isSuccess) {
            return Result.success(
                CompatibilityResponse(
                    response = firstAttempt.getOrThrow(),
                    usedToollessRequest = false
                )
            )
        }

        val firstError = firstAttempt.exceptionOrNull()
        if (!shouldRetryWithoutTools(request, firstError)) {
            return Result.failure(firstError ?: IOException("Unknown non-streaming error"))
        }

        Timber.tag("ClaudeApi").w("Retrying request without tool definitions for compatibility")
        val toollessAttempt = sendMessageInternal(
            baseUrl = baseUrl,
            request = request.copy(stream = false, tools = null)
        )

        return if (toollessAttempt.isSuccess) {
            Result.success(
                CompatibilityResponse(
                    response = toollessAttempt.getOrThrow(),
                    usedToollessRequest = true
                )
            )
        } else {
            Result.failure(
                toollessAttempt.exceptionOrNull()
                    ?: IOException("Unknown toolless retry error")
            )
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
                    trySend(StreamEvent.TextDelta(index, block.text))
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
                            inputJson = json.encodeToString(block.input)
                        )
                    )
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
                .build()

            httpClient.newCall(httpRequest).execute().use { response ->
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string() ?: ""
                    return Result.failure(IOException("HTTP ${response.code}: $errorBody"))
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
}
