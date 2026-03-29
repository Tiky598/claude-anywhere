package com.claudephone.data.remote.api

import com.claudephone.core.constants.ApiConstants
import com.claudephone.data.remote.api.dto.MessagesRequest
import com.claudephone.data.remote.api.dto.MessagesResponse
import com.claudephone.data.remote.api.dto.StreamEvent
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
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

    /**
     * Streams a messages response as a Flow of SSE events.
     * The flow completes when MessageStop is received or an error occurs.
     */
    fun streamMessage(request: MessagesRequest): Flow<StreamEvent> = callbackFlow {
        val streamRequest = request.copy(stream = true)
        val body = json.encodeToString(streamRequest)
            .toRequestBody("application/json".toMediaType())

        val httpRequest = Request.Builder()
            .url("${baseUrlProvider()}${ApiConstants.MESSAGES_ENDPOINT}")
            .post(body)
            .build()

        val parser = ClaudeStreamParser()

        val listener = object : EventSourceListener() {
            override fun onEvent(
                eventSource: EventSource,
                id: String?,
                type: String?,
                data: String
            ) {
                val event = parser.parse(type ?: "message", data) ?: return
                trySend(event)

                // Enrich ContentBlockStop with accumulated tool input
                if (event is StreamEvent.ContentBlockStop) {
                    val toolInput = parser.getAccumulatedToolInput(event.index)
                    val toolMeta = parser.getToolMetadata(event.index)
                    if (toolInput != null && toolMeta != null) {
                        trySend(StreamEvent.ToolInputReady(
                            index = event.index,
                            toolId = toolMeta.first,
                            toolName = toolMeta.second,
                            inputJson = toolInput
                        ))
                    }
                }

                if (event is StreamEvent.MessageStop) {
                    close()
                }
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                val message = when {
                    response != null -> "HTTP ${response.code}: ${response.message}"
                    t != null -> t.message ?: "Unknown error"
                    else -> "Unknown SSE failure"
                }
                Timber.e(t, "SSE failure: $message")
                close(IOException(message, t))
            }

            override fun onClosed(eventSource: EventSource) {
                close()
            }
        }

        val eventSource = EventSources.createFactory(sseClient)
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
        return try {
            val body = json.encodeToString(request.copy(stream = false))
                .toRequestBody("application/json".toMediaType())

            val httpRequest = Request.Builder()
                .url("${baseUrlProvider()}${ApiConstants.MESSAGES_ENDPOINT}")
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
