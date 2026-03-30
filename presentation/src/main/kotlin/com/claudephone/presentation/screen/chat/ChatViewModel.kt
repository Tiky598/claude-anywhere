package com.claudephone.presentation.screen.chat

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.lifecycle.viewModelScope
import com.claudephone.core.constants.ApiConstants
import com.claudephone.core.constants.SystemPrompt
import com.claudephone.core.model.ContentBlock
import com.claudephone.core.model.Conversation
import com.claudephone.core.model.Message
import com.claudephone.core.model.MessageMetadata
import com.claudephone.core.model.MessageRole
import com.claudephone.core.model.StopReason
import com.claudephone.core.util.TokenEstimator
import com.claudephone.data.local.datastore.SettingsDataStore
import com.claudephone.data.remote.api.ClaudeApiService
import com.claudephone.data.remote.api.dto.ContentBlockDto
import com.claudephone.data.remote.api.dto.MessageDto
import com.claudephone.data.remote.api.dto.MessagesRequest
import com.claudephone.data.remote.api.dto.StreamEvent
import com.claudephone.domain.repository.ConversationRepository
import com.claudephone.domain.repository.MessageRepository
import com.claudephone.domain.tool.Tool
import com.claudephone.domain.tool.ToolContext
import com.claudephone.domain.tool.ToolExecutionResult
import com.claudephone.domain.tool.ToolRegistry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject
import kotlin.coroutines.resume

@HiltViewModel
class ChatViewModel @Inject constructor(
    private val claudeApi: ClaudeApiService,
    private val conversationRepo: ConversationRepository,
    private val messageRepo: MessageRepository,
    private val toolRegistry: ToolRegistry,
    private val settingsDataStore: SettingsDataStore,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private var streamJob: Job? = null
    private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true }

    // ─── Init ────────────────────────────────────────────────────────────────

    fun loadConversation(conversationId: String) {
        viewModelScope.launch {
            val conv = conversationRepo.getConversation(conversationId) ?: return@launch
            val apiConfig = settingsDataStore.getApiConfig().first()
            _uiState.update {
                it.copy(
                    conversationId = conversationId,
                    conversationTitle = conv.title,
                    workingDirUri = conv.workingDirectoryUri,
                    currentModel = conv.model,
                    maxTokens = ApiConstants.MAX_CONTEXT_WINDOW
                )
            }
            messageRepo.getMessages(conversationId).collect { messages ->
                val uiMessages = messages.map { it.toUiMessage() }
                _uiState.update { state ->
                    state.copy(
                        messages = uiMessages,
                        estimatedTokens = estimateTokenUsage(messages)
                    )
                }
            }
        }
    }

    fun createNewConversation() {
        viewModelScope.launch {
            val apiConfig = settingsDataStore.getApiConfig().first()
            val conv = Conversation(
                id = UUID.randomUUID().toString(),
                title = "New Chat",
                model = apiConfig.model
            )
            conversationRepo.createConversation(conv)
            loadConversation(conv.id)
        }
    }

    // ─── User Input ──────────────────────────────────────────────────────────

    fun onInputChanged(text: String) {
        _uiState.update { it.copy(inputText = text) }
    }

    fun sendMessage() {
        val text = _uiState.value.inputText.trim()
        if (text.isBlank() || _uiState.value.isSending) return

        viewModelScope.launch {
            _uiState.update { it.copy(inputText = "", isSending = true, error = null) }

            // Persist user message
            val userMessage = Message(
                id = UUID.randomUUID().toString(),
                conversationId = _uiState.value.conversationId,
                role = MessageRole.USER,
                content = listOf(ContentBlock.Text(text))
            )
            messageRepo.insertMessage(userMessage)

            // Add to UI immediately
            _uiState.update { state ->
                state.copy(messages = state.messages + userMessage.toUiMessage())
            }

            // Start streaming
            streamResponse()
        }
    }

    fun stopStreaming() {
        streamJob?.cancel()
        _uiState.update { it.copy(isSending = false) }
    }

    fun setWorkingDirectory(uri: Uri) {
        viewModelScope.launch {
            val convId = _uiState.value.conversationId
            val conv = conversationRepo.getConversation(convId) ?: return@launch
            conversationRepo.updateConversation(conv.copy(workingDirectoryUri = uri.toString()))
            _uiState.update { it.copy(workingDirUri = uri.toString()) }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }

    // ─── Core Streaming Logic ─────────────────────────────────────────────────

    /**
     * Main streaming loop: calls API → receives events → handles tool calls → repeats.
     * Mirrors Claude Code CLI's agentic loop.
     */
    private fun streamResponse() {
        streamJob = viewModelScope.launch {
            try {
                val apiConfig = settingsDataStore.getApiConfig().first()
                val systemPromptText = _uiState.value.let { state ->
                    val conv = conversationRepo.getConversation(state.conversationId)
                    conv?.systemPrompt ?: settingsDataStore.getSystemPrompt().first()
                }

                // Build message history for API
                val allMessages = messageRepo.getMessages(_uiState.value.conversationId).first()
                var apiMessages = buildApiMessages(allMessages)

                // Tool definitions
                val toolDefs = toolRegistry.getAllTools().map { tool ->
                    com.claudephone.data.remote.api.dto.ToolDefinitionDto(
                        name = tool.name,
                        description = tool.description,
                        inputSchema = tool.inputSchema.toJsonElementMap()
                    )
                }

                // Agentic loop
                var iterationCount = 0
                val maxIterations = 20

                while (iterationCount < maxIterations) {
                    iterationCount++

                    val request = MessagesRequest(
                        model = apiConfig.model,
                        maxTokens = apiConfig.maxTokens,
                        messages = apiMessages,
                        system = systemPromptText.takeIf { it.isNotBlank() },
                        tools = toolDefs.takeIf { it.isNotEmpty() },
                        stream = true
                    )

                    val (stopReason, newMessage) = streamSingleTurn(request, apiConfig.model)

                    // Persist assistant message
                    messageRepo.insertMessage(newMessage)

                    if (stopReason != StopReason.TOOL_USE) {
                        // Done
                        _uiState.update { it.copy(isSending = false) }
                        break
                    }

                    // Execute tool calls and build tool_result messages
                    val toolResults = executeToolCalls(newMessage)

                    // Add assistant message + tool results to history
                    apiMessages = buildApiMessages(
                        messageRepo.getMessages(_uiState.value.conversationId).first()
                    ) + toolResults

                    // Insert tool result messages into DB for persistence
                    val toolResultMsg = Message(
                        id = UUID.randomUUID().toString(),
                        conversationId = _uiState.value.conversationId,
                        role = MessageRole.USER,
                        content = newMessage.content.filterIsInstance<ContentBlock.ToolUse>().map { toolUse ->
                            val result = toolResults.firstOrNull()
                                ?.content?.filterIsInstance<ContentBlockDto.ToolResult>()
                                ?.find { it.toolUseId == toolUse.id }
                            ContentBlock.ToolResult(
                                toolUseId = toolUse.id,
                                content = result?.content ?: "",
                                isError = result?.isError ?: false
                            )
                        }
                    )
                    messageRepo.insertMessage(toolResultMsg)
                }

                if (iterationCount >= maxIterations) {
                    _uiState.update { state ->
                        state.copy(
                            isSending = false,
                            error = "Max tool call iterations reached"
                        )
                    }
                }

            } catch (e: Exception) {
                Timber.e(e, "Streaming error")
                _uiState.update { state ->
                    state.copy(
                        isSending = false,
                        error = e.message ?: "Streaming failed"
                    )
                }
            }
        }
    }

    /**
     * Streams a single API turn. Returns (stopReason, completedAssistantMessage).
     * Updates UI in real-time with streamed text and tool call status.
     */
    private suspend fun streamSingleTurn(
        request: MessagesRequest,
        model: String
    ): Pair<StopReason, Message> {
        val assistantMsgId = UUID.randomUUID().toString()
        val startTime = System.currentTimeMillis()

        // Streaming state
        var streamingText = StringBuilder()
        val toolCalls = mutableMapOf<Int, UiToolCall>()  // index -> UiToolCall
        val toolCallsByBlockIndex = mutableMapOf<Int, ContentBlock.ToolUse>()
        var inputTokens = 0
        var outputTokens = 0
        var stopReason: StopReason = StopReason.END_TURN

        // Add placeholder streaming message to UI
        _uiState.update { state ->
            state.copy(
                messages = state.messages + UiMessage(
                    id = assistantMsgId,
                    role = MessageRole.ASSISTANT,
                    content = emptyList(),
                    isStreaming = true,
                    streamingText = ""
                )
            )
        }

        claudeApi.streamMessage(request)
            .catch { e ->
                Timber.e(e, "SSE stream error")
                throw e
            }
            .collect { event ->
                when (event) {
                    is StreamEvent.MessageStart -> {
                        inputTokens = event.inputTokens
                    }

                    is StreamEvent.ContentBlockStart -> {
                        if (event.type == "tool_use" && event.toolId != null && event.toolName != null) {
                            val uiToolCall = UiToolCall(
                                id = event.toolId!!,
                                toolName = event.toolName!!,
                                inputJson = "",
                                status = UiToolCallStatus.PENDING
                            )
                            toolCalls[event.index] = uiToolCall
                            updateStreamingMessage(assistantMsgId, streamingText.toString(), toolCalls.values.toList())
                        }
                    }

                    is StreamEvent.TextDelta -> {
                        streamingText.append(event.text)
                        updateStreamingMessage(assistantMsgId, streamingText.toString(), toolCalls.values.toList())
                    }

                    is StreamEvent.InputJsonDelta -> {
                        // Update tool call to show it's receiving input
                        toolCalls[event.index]?.let { tc ->
                            toolCalls[event.index] = tc.copy(
                                inputJson = tc.inputJson + event.partialJson,
                                status = UiToolCallStatus.PENDING
                            )
                        }
                        updateStreamingMessage(assistantMsgId, streamingText.toString(), toolCalls.values.toList())
                    }

                    is StreamEvent.ToolInputReady -> {
                        // Tool input fully accumulated, parse it
                        toolCalls[event.index]?.let { tc ->
                            toolCalls[event.index] = tc.copy(
                                inputJson = event.inputJson,
                                status = UiToolCallStatus.AWAITING_PERMISSION
                            )
                        }
                        // Build ContentBlock.ToolUse
                        val inputMap = try {
                            jsonParser.parseToJsonElement(event.inputJson)
                                .jsonObject
                                .toMap()
                        } catch (e: Exception) {
                            emptyMap()
                        }
                        toolCallsByBlockIndex[event.index] = ContentBlock.ToolUse(
                            id = event.toolId,
                            name = event.toolName,
                            input = inputMap
                        )
                        updateStreamingMessage(assistantMsgId, streamingText.toString(), toolCalls.values.toList())
                    }

                    is StreamEvent.MessageDelta -> {
                        outputTokens = event.outputTokens
                        stopReason = when (event.stopReason) {
                            "tool_use" -> StopReason.TOOL_USE
                            "max_tokens" -> StopReason.MAX_TOKENS
                            "stop_sequence" -> StopReason.STOP_SEQUENCE
                            else -> StopReason.END_TURN
                        }
                    }

                    is StreamEvent.MessageStop -> {
                        // Finalize the streaming message
                    }

                    is StreamEvent.ApiError -> {
                        throw RuntimeException("API Error: ${event.type} - ${event.message}")
                    }

                    else -> {}
                }
            }

        // Finalize: build the complete message content
        val finalContent = mutableListOf<ContentBlock>()
        if (streamingText.isNotEmpty()) {
            finalContent.add(ContentBlock.Text(streamingText.toString()))
        }
        finalContent.addAll(toolCallsByBlockIndex.values.sortedBy {
            toolCallsByBlockIndex.entries.find { e -> e.value == it }?.key ?: 0
        })

        val durationMs = System.currentTimeMillis() - startTime
        val costUsd = calculateCost(model, inputTokens, outputTokens)

        val completedMessage = Message(
            id = assistantMsgId,
            conversationId = _uiState.value.conversationId,
            role = MessageRole.ASSISTANT,
            content = finalContent,
            tokenCount = inputTokens + outputTokens,
            costUsd = costUsd,
            createdAt = System.currentTimeMillis(),
            metadata = MessageMetadata(
                model = model,
                stopReason = stopReason,
                inputTokens = inputTokens,
                outputTokens = outputTokens,
                durationMs = durationMs
            )
        )

        // Update UI to finalized (non-streaming) state
        _uiState.update { state ->
            val finalUiMsg = completedMessage.toUiMessage(
                activeToolCalls = toolCalls.values.toList()
            )
            state.copy(
                messages = state.messages.map { msg ->
                    if (msg.id == assistantMsgId) finalUiMsg else msg
                }
            )
        }

        // Update conversation token totals
        viewModelScope.launch {
            conversationRepo.getConversation(_uiState.value.conversationId)?.let { conv ->
                conversationRepo.updateConversation(conv.copy(
                    totalInputTokens = conv.totalInputTokens + inputTokens,
                    totalOutputTokens = conv.totalOutputTokens + outputTokens,
                    totalCostUsd = conv.totalCostUsd + costUsd,
                    updatedAt = System.currentTimeMillis()
                ))
            }
        }

        return stopReason to completedMessage
    }

    // ─── Tool Execution ───────────────────────────────────────────────────────

    /**
     * Executes all tool_use blocks in an assistant message.
     * Shows permission dialogs as needed.
     * Returns tool_result content blocks wrapped in a user MessageDto.
     */
    private suspend fun executeToolCalls(assistantMessage: Message): List<MessageDto> {
        val toolUses = assistantMessage.content.filterIsInstance<ContentBlock.ToolUse>()
        if (toolUses.isEmpty()) return emptyList()

        val autoApprovedTools = settingsDataStore.getAutoApprovedTools().first()
        val trustAll = settingsDataStore.isTrustAllTools().first()

        val resultBlocks = mutableListOf<ContentBlockDto>()

        for (toolUse in toolUses) {
            val tool = toolRegistry.getTool(toolUse.name)

            // Update UI: show tool as executing
            updateToolCallStatus(toolUse.id, UiToolCallStatus.EXECUTING)

            if (tool == null) {
                resultBlocks.add(ContentBlockDto.ToolResult(
                    toolUseId = toolUse.id,
                    content = "Error: Unknown tool '${toolUse.name}'",
                    isError = true
                ))
                updateToolCallStatus(toolUse.id, UiToolCallStatus.FAILED, "Unknown tool")
                continue
            }

            // Permission check
            val needsPermission = tool.requiresPermission && !trustAll &&
                    tool.name !in autoApprovedTools

            if (needsPermission) {
                val approved = requestToolPermission(tool, toolUse.input)
                if (!approved) {
                    resultBlocks.add(ContentBlockDto.ToolResult(
                        toolUseId = toolUse.id,
                        content = "Permission denied by user.",
                        isError = true
                    ))
                    updateToolCallStatus(toolUse.id, UiToolCallStatus.FAILED, "Permission denied")
                    continue
                }
            }

            updateToolCallStatus(toolUse.id, UiToolCallStatus.EXECUTING)

            // Execute
            val startTime = System.currentTimeMillis()
            val toolContext = ToolContext(
                workingDirectoryUri = _uiState.value.workingDirUri?.let { Uri.parse(it) },
                appContext = appContext
            )

            val inputMap = toolUse.input.mapValues { (_, v) -> parseJsonElementToAny(v) }

            val result = try {
                tool.execute(inputMap, toolContext)
            } catch (e: Exception) {
                ToolExecutionResult.Error("Tool execution crashed: ${e.message}")
            }
            val execMs = System.currentTimeMillis() - startTime

            when (result) {
                is ToolExecutionResult.Success -> {
                    val content = if (result.truncated) {
                        result.content + "\n\n[Output truncated at ${ApiConstants.MAX_TOOL_OUTPUT_BYTES / 1000}KB]"
                    } else {
                        result.content
                    }
                    resultBlocks.add(ContentBlockDto.ToolResult(
                        toolUseId = toolUse.id,
                        content = content
                    ))
                    updateToolCallStatus(toolUse.id, UiToolCallStatus.COMPLETED, content, execMs)
                }
                is ToolExecutionResult.Error -> {
                    resultBlocks.add(ContentBlockDto.ToolResult(
                        toolUseId = toolUse.id,
                        content = result.message,
                        isError = true
                    ))
                    updateToolCallStatus(toolUse.id, UiToolCallStatus.FAILED, result.message, execMs)
                }
            }
        }

        return listOf(
            MessageDto(role = "user", content = resultBlocks)
        )
    }

    /** Shows a permission dialog and suspends until the user responds */
    private suspend fun requestToolPermission(
        tool: Tool,
        input: Map<String, JsonElement>
    ): Boolean = suspendCancellableCoroutine { continuation ->
        val summary = input.entries.take(3).joinToString(", ") { (k, v) ->
            "$k: ${v.toString().take(50)}"
        }
        _uiState.update { state ->
            state.copy(
                pendingPermission = PermissionRequest(
                    toolName = tool.name,
                    toolDescription = tool.description,
                    inputSummary = summary,
                    onApprove = {
                        _uiState.update { it.copy(pendingPermission = null) }
                        continuation.resume(true)
                    },
                    onDeny = {
                        _uiState.update { it.copy(pendingPermission = null) }
                        continuation.resume(false)
                    }
                )
            )
        }
        continuation.invokeOnCancellation {
            _uiState.update { it.copy(pendingPermission = null) }
        }
    }

    // ─── UI Helpers ───────────────────────────────────────────────────────────

    private fun updateStreamingMessage(
        msgId: String,
        text: String,
        toolCalls: List<UiToolCall>
    ) {
        _uiState.update { state ->
            state.copy(
                messages = state.messages.map { msg ->
                    if (msg.id == msgId) {
                        msg.copy(
                            isStreaming = true,
                            streamingText = text,
                            activeToolCalls = toolCalls
                        )
                    } else msg
                }
            )
        }
    }

    private fun updateToolCallStatus(
        toolId: String,
        status: UiToolCallStatus,
        result: String? = null,
        execMs: Long? = null
    ) {
        _uiState.update { state ->
            state.copy(
                messages = state.messages.map { msg ->
                    val updatedToolCalls = msg.activeToolCalls.map { tc ->
                        if (tc.id == toolId) tc.copy(
                            status = status,
                            result = result,
                            isError = status == UiToolCallStatus.FAILED,
                            executionMs = execMs
                        ) else tc
                    }
                    msg.copy(activeToolCalls = updatedToolCalls)
                }
            )
        }
    }

    // ─── Message Building ─────────────────────────────────────────────────────

    private fun buildApiMessages(messages: List<Message>): List<MessageDto> {
        return messages.mapNotNull { msg ->
            when (msg.role) {
                MessageRole.SYSTEM -> null  // Handled separately as system parameter
                MessageRole.USER, MessageRole.ASSISTANT -> {
                    val contentBlocks = msg.content.mapNotNull { block ->
                        block.toDto()
                    }
                    if (contentBlocks.isEmpty()) null
                    else MessageDto(
                        role = if (msg.role == MessageRole.USER) "user" else "assistant",
                        content = contentBlocks
                    )
                }
            }
        }
    }

    private fun ContentBlock.toDto(): ContentBlockDto? = when (this) {
        is ContentBlock.Text -> ContentBlockDto.Text(text)
        is ContentBlock.ToolUse -> ContentBlockDto.ToolUse(id, name, input)
        is ContentBlock.ToolResult -> ContentBlockDto.ToolResult(toolUseId, content, isError)
        is ContentBlock.Thinking, is ContentBlock.Image -> null
    }

    private fun Message.toUiMessage(
        activeToolCalls: List<UiToolCall> = emptyList()
    ) = UiMessage(
        id = id,
        role = role,
        content = content,
        isStreaming = false,
        activeToolCalls = activeToolCalls,
        inputTokens = metadata?.inputTokens,
        outputTokens = metadata?.outputTokens,
        costUsd = costUsd,
        durationMs = metadata?.durationMs
    )

    private fun estimateTokenUsage(messages: List<Message>): Int {
        val pairs = messages.map { it.role.name to it.textContent }
        return TokenEstimator.estimateMessages(pairs)
    }

    // ─── Utilities ────────────────────────────────────────────────────────────

    private fun calculateCost(model: String, inputTokens: Int, outputTokens: Int): Double {
        // Approximate pricing per million tokens (as of mid-2025)
        val (inputPricePm, outputPricePm) = when {
            "opus" in model -> 15.0 to 75.0
            "sonnet" in model -> 3.0 to 15.0
            "haiku" in model -> 0.25 to 1.25
            else -> 3.0 to 15.0
        }
        return (inputTokens * inputPricePm + outputTokens * outputPricePm) / 1_000_000.0
    }

    private fun Map<String, Any>.toJsonElementMap(): Map<String, JsonElement> {
        return this.mapValues { (_, v) -> anyToJsonElement(v) }
    }

    private fun anyToJsonElement(value: Any?): JsonElement {
        return when (value) {
            null -> JsonNull
            is JsonElement -> value
            is String -> JsonPrimitive(value)
            is Number -> JsonPrimitive(value)
            is Boolean -> JsonPrimitive(value)
            is Map<*, *> -> JsonObject(
                value.entries.associate { (k, v) ->
                    k.toString() to anyToJsonElement(v)
                }
            )
            is Iterable<*> -> JsonArray(value.map { anyToJsonElement(it) })
            is Array<*> -> JsonArray(value.map { anyToJsonElement(it) })
            else -> JsonPrimitive(value.toString())
        }
    }

    /**
     * Converts a JsonElement to a plain Any? value for tool input maps.
     * Tools receive Map<String, Any?> where values may be String, Number, Boolean, List, or Map.
     */
    private fun parseJsonElementToAny(element: JsonElement): Any? {
        return when (element) {
            is kotlinx.serialization.json.JsonPrimitive -> when {
                element.isString -> element.content
                element.content == "true" || element.content == "false" -> element.content.toBoolean()
                element.content.toLongOrNull() != null -> element.content.toLong()
                element.content.toDoubleOrNull() != null -> element.content.toDouble()
                else -> element.content
            }
            is kotlinx.serialization.json.JsonArray -> element.map { parseJsonElementToAny(it) }
            is kotlinx.serialization.json.JsonObject -> element.mapValues { (_, v) -> parseJsonElementToAny(v) }
            else -> element.toString()
        }
    }
}
