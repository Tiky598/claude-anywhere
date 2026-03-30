package com.claudephone.presentation.screen.chat

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.claudephone.core.constants.ApiConstants
import com.claudephone.core.model.ContentBlock
import com.claudephone.core.model.Conversation
import com.claudephone.core.model.EndpointToolSupport
import com.claudephone.core.model.Message
import com.claudephone.core.model.MessageMetadata
import com.claudephone.core.model.MessageRole
import com.claudephone.core.model.ResearchToolMode
import com.claudephone.core.model.StopReason
import com.claudephone.core.util.TokenEstimator
import com.claudephone.data.local.datastore.SettingsDataStore
import com.claudephone.data.remote.api.ClaudeApiService
import com.claudephone.data.remote.api.EndpointCapabilityStore
import com.claudephone.data.remote.api.dto.ContentBlockDto
import com.claudephone.data.remote.api.dto.MessageDto
import com.claudephone.data.remote.api.dto.MessagesRequest
import com.claudephone.data.remote.api.dto.StreamEvent
import com.claudephone.data.remote.api.dto.ToolDefinitionDto
import com.claudephone.domain.repository.ConversationRepository
import com.claudephone.domain.repository.MessageRepository
import com.claudephone.domain.tool.ClientModelTool
import com.claudephone.domain.tool.PromptComposer
import com.claudephone.domain.tool.ServerModelTool
import com.claudephone.domain.tool.Tool
import com.claudephone.domain.tool.ToolAvailability
import com.claudephone.domain.tool.ToolCatalog
import com.claudephone.domain.tool.ToolContext
import com.claudephone.domain.tool.ToolExecutionResult
import com.claudephone.domain.tool.ToolRegistry
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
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
    private val endpointCapabilityStore: EndpointCapabilityStore,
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
            try {
                appContext.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                Timber.tag("ToolExec").d("Persisted SAF permission for working directory: %s", uri)
            } catch (e: SecurityException) {
                Timber.tag("ToolExec").w(e, "Failed to persist SAF permission for %s", uri)
            }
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
                val baseUrl = apiConfig.baseUrl
                val promptOverride = _uiState.value.let { state ->
                    val conv = conversationRepo.getConversation(state.conversationId)
                    conv?.systemPrompt ?: settingsDataStore.getSystemPrompt().first()
                }
                var support = resolveInitialToolSupport(apiConfig.model, baseUrl)

                val allMessages = messageRepo.getMessages(_uiState.value.conversationId).first()
                var apiMessages = buildApiMessages(allMessages)
                var iterationCount = 0
                val maxIterations = 20

                while (iterationCount < maxIterations) {
                    iterationCount++

                    val catalog = toolRegistry.getCatalog(
                        ToolAvailability(
                            researchToolMode = support.researchMode,
                            exposeFileTools = support.clientToolsEnabled
                        )
                    )
                    val systemPromptText = PromptComposer.compose(
                        tools = catalog.modelTools,
                        researchMode = support.researchMode,
                        overridePrompt = promptOverride.takeIf { it.isNotBlank() }
                    )

                    val request = MessagesRequest(
                        model = apiConfig.model,
                        maxTokens = apiConfig.maxTokens,
                        messages = apiMessages,
                        system = systemPromptText.takeIf { it.isNotBlank() },
                        tools = buildToolDefinitions(catalog).takeIf { it.isNotEmpty() },
                        stream = true
                    )

                    val (stopReason, newMessage) = try {
                        streamSingleTurn(request, apiConfig.model)
                    } catch (e: Exception) {
                        when (classifyCompatibilityAction(e, support, catalog)) {
                            CompatibilityAction.FALLBACK_TO_LOCAL_RESEARCH -> {
                                support = support.copy(
                                    researchMode = ResearchToolMode.LOCAL_FALLBACK,
                                    reason = "Endpoint rejected official Anthropic research tools; using app-side web_search/web_fetch."
                                )
                                endpointCapabilityStore.updateSupport(baseUrl, support)
                                continue
                            }

                            CompatibilityAction.DISABLE_TOOLS -> {
                                support = support.copy(
                                    researchMode = ResearchToolMode.DISABLED,
                                    clientToolsEnabled = false,
                                    reason = "Endpoint rejected all tool definitions."
                                )
                                endpointCapabilityStore.updateSupport(baseUrl, support)
                                continue
                            }

                            null -> throw e
                        }
                    }

                    messageRepo.insertMessage(newMessage)
                    endpointCapabilityStore.updateSupport(baseUrl, support)

                    when (stopReason) {
                        StopReason.TOOL_USE -> {
                            val toolResults = executeToolCalls(newMessage, catalog)
                            val resultBlocksByToolId = toolResults
                                .flatMap { it.content }
                                .filterIsInstance<ContentBlockDto.ToolResult>()
                                .associateBy { it.toolUseId }
                            apiMessages = buildApiMessages(
                                messageRepo.getMessages(_uiState.value.conversationId).first()
                            ) + toolResults

                            if (toolResults.isNotEmpty()) {
                                val toolResultMsg = Message(
                                    id = UUID.randomUUID().toString(),
                                    conversationId = _uiState.value.conversationId,
                                    role = MessageRole.USER,
                                    content = newMessage.content.filterIsInstance<ContentBlock.ToolUse>().map { toolUse ->
                                        val result = resultBlocksByToolId[toolUse.id]
                                        ContentBlock.ToolResult(
                                            toolUseId = toolUse.id,
                                            content = result?.content ?: "",
                                            isError = result?.isError ?: false
                                        )
                                    }
                                )
                                messageRepo.insertMessage(toolResultMsg)
                            }
                        }

                        StopReason.PAUSE_TURN -> {
                            apiMessages = buildApiMessages(
                                messageRepo.getMessages(_uiState.value.conversationId).first()
                            )
                        }

                        else -> {
                            _uiState.update { it.copy(isSending = false) }
                            break
                        }
                    }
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
        val streamingText = StringBuilder()
        val toolCalls = mutableMapOf<Int, UiToolCall>()
        val textBlocks = mutableMapOf<Int, StringBuilder>()
        val textCitations = mutableMapOf<Int, List<com.claudephone.core.model.Citation>>()
        val completedBlocks = mutableMapOf<Int, ContentBlock>()
        var inputTokens = 0
        var outputTokens = 0
        var stopReason: StopReason = StopReason.END_TURN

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

        try {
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
                            if ((event.type == "tool_use" || event.type == "server_tool_use") &&
                                event.toolId != null && event.toolName != null
                            ) {
                                val toolId = event.toolId ?: return@collect
                                val toolName = event.toolName ?: return@collect
                                toolCalls[event.index] = UiToolCall(
                                    id = toolId,
                                    toolName = toolName,
                                    inputJson = "",
                                    status = UiToolCallStatus.PENDING
                                )
                                updateStreamingMessage(
                                    assistantMsgId,
                                    streamingText.toString(),
                                    toolCalls.values.toList()
                                )
                            }
                        }

                        is StreamEvent.TextDelta -> {
                            streamingText.append(event.text)
                            textBlocks.getOrPut(event.index) { StringBuilder() }.append(event.text)
                            updateStreamingMessage(
                                assistantMsgId,
                                streamingText.toString(),
                                toolCalls.values.toList()
                            )
                        }

                        is StreamEvent.TextCitationsReady -> {
                            textCitations[event.index] = event.citations
                        }

                        is StreamEvent.InputJsonDelta -> {
                            toolCalls[event.index]?.let { tc ->
                                toolCalls[event.index] = tc.copy(
                                    inputJson = tc.inputJson + event.partialJson,
                                    status = UiToolCallStatus.PENDING
                                )
                            }
                            updateStreamingMessage(
                                assistantMsgId,
                                streamingText.toString(),
                                toolCalls.values.toList()
                            )
                        }

                        is StreamEvent.ToolInputReady -> {
                            toolCalls[event.index]?.let { tc ->
                                toolCalls[event.index] = tc.copy(
                                    inputJson = event.inputJson,
                                    status = if (event.isServerTool) {
                                        UiToolCallStatus.EXECUTING
                                    } else {
                                        UiToolCallStatus.AWAITING_PERMISSION
                                    }
                                )
                            }
                            val inputMap = try {
                                jsonParser.parseToJsonElement(event.inputJson).jsonObject.toMap()
                            } catch (_: Exception) {
                                emptyMap()
                            }
                            completedBlocks[event.index] = if (event.isServerTool) {
                                ContentBlock.ServerToolUse(
                                    id = event.toolId,
                                    name = event.toolName,
                                    input = inputMap
                                )
                            } else {
                                ContentBlock.ToolUse(
                                    id = event.toolId,
                                    name = event.toolName,
                                    input = inputMap
                                )
                            }
                            updateStreamingMessage(
                                assistantMsgId,
                                streamingText.toString(),
                                toolCalls.values.toList()
                            )
                        }

                        is StreamEvent.WebSearchResultReady -> {
                            completedBlocks[event.index] = ContentBlock.WebSearchToolResult(
                                toolUseId = event.toolUseId,
                                results = event.results,
                                errorCode = event.errorCode
                            )
                            updateToolCallStatus(
                                toolId = event.toolUseId,
                                status = if (event.errorCode == null) UiToolCallStatus.COMPLETED else UiToolCallStatus.FAILED,
                                result = if (event.errorCode == null) "${event.results.size} search results" else "Search error: ${event.errorCode}"
                            )
                        }

                        is StreamEvent.WebFetchResultReady -> {
                            completedBlocks[event.index] = ContentBlock.WebFetchToolResult(
                                toolUseId = event.toolUseId,
                                result = event.url?.let { url ->
                                    event.content?.let { document ->
                                        com.claudephone.core.model.WebFetchResultContent(
                                            url = url,
                                            content = document,
                                            retrievedAt = event.retrievedAt
                                        )
                                    }
                                },
                                errorCode = event.errorCode
                            )
                            updateToolCallStatus(
                                toolId = event.toolUseId,
                                status = if (event.errorCode == null) UiToolCallStatus.COMPLETED else UiToolCallStatus.FAILED,
                                result = if (event.errorCode == null) (event.url ?: "Fetched page") else "Fetch error: ${event.errorCode}"
                            )
                        }

                        is StreamEvent.MessageDelta -> {
                            outputTokens = event.outputTokens
                            stopReason = when (event.stopReason) {
                                "tool_use" -> StopReason.TOOL_USE
                                "max_tokens" -> StopReason.MAX_TOKENS
                                "stop_sequence" -> StopReason.STOP_SEQUENCE
                                "pause_turn" -> StopReason.PAUSE_TURN
                                else -> StopReason.END_TURN
                            }
                        }

                        is StreamEvent.ApiError -> {
                            throw RuntimeException("API Error: ${event.type} - ${event.message}")
                        }

                        else -> Unit
                    }
                }
        } catch (e: Exception) {
            _uiState.update { state ->
                state.copy(messages = state.messages.filterNot { it.id == assistantMsgId })
            }
            throw e
        }

        textBlocks.forEach { (index, builder) ->
            completedBlocks[index] = ContentBlock.Text(
                text = builder.toString(),
                citations = textCitations[index].orEmpty()
            )
        }
        val finalContent = completedBlocks.toSortedMap().values.toList()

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
    private suspend fun executeToolCalls(
        assistantMessage: Message,
        catalog: ToolCatalog
    ): List<MessageDto> {
        val toolUses = assistantMessage.content.filterIsInstance<ContentBlock.ToolUse>()
        if (toolUses.isEmpty()) return emptyList()

        val autoApprovedTools = settingsDataStore.getAutoApprovedTools().first()
        val trustAll = settingsDataStore.isTrustAllTools().first()

        val resultBlocks = mutableListOf<ContentBlockDto>()

        for (toolUse in toolUses) {
            val tool = catalog.getExecutableTool(toolUse.name) ?: toolRegistry.getTool(toolUse.name)
            Timber.tag("ToolExec").d(
                "Executing tool `%s` (%s) with raw input=%s",
                toolUse.name,
                toolUse.id,
                toolUse.input.toString().take(500)
            )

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
            Timber.tag("ToolExec").d(
                "Parsed tool `%s` (%s) input=%s",
                toolUse.name,
                toolUse.id,
                inputMap.toString().take(500)
            )

            val result = try {
                withContext(Dispatchers.IO) {
                    tool.execute(inputMap, toolContext)
                }
            } catch (e: Exception) {
                Timber.tag("ToolExec").e(
                    e,
                    "Tool `%s` (%s) crashed during execution",
                    toolUse.name,
                    toolUse.id
                )
                val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                ToolExecutionResult.Error("Tool execution crashed: $detail")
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
                    Timber.tag("ToolExec").d(
                        "Tool `%s` (%s) succeeded in %d ms with %d chars",
                        toolUse.name,
                        toolUse.id,
                        execMs,
                        content.length
                    )
                    updateToolCallStatus(toolUse.id, UiToolCallStatus.COMPLETED, content, execMs)
                }
                is ToolExecutionResult.Error -> {
                    resultBlocks.add(ContentBlockDto.ToolResult(
                        toolUseId = toolUse.id,
                        content = result.message,
                        isError = true
                    ))
                    Timber.tag("ToolExec").w(
                        "Tool `%s` (%s) failed in %d ms: %s",
                        toolUse.name,
                        toolUse.id,
                        execMs,
                        result.message
                    )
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
                MessageRole.SYSTEM -> null
                MessageRole.USER, MessageRole.ASSISTANT -> {
                    val contentBlocks = msg.content.mapNotNull { block -> block.toDto() }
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
        is ContentBlock.Text -> ContentBlockDto.Text(text, citations)
        is ContentBlock.ToolUse -> ContentBlockDto.ToolUse(id, name, input)
        is ContentBlock.ToolResult -> ContentBlockDto.ToolResult(toolUseId, content, isError)
        is ContentBlock.ServerToolUse -> ContentBlockDto.ServerToolUse(id, name, input)
        is ContentBlock.WebSearchToolResult ->
            ContentBlockDto.WebSearchToolResult(toolUseId, results, errorCode)
        is ContentBlock.WebFetchToolResult -> ContentBlockDto.WebFetchToolResult(
            toolUseId = toolUseId,
            url = result?.url,
            content = result?.content,
            retrievedAt = result?.retrievedAt,
            errorCode = errorCode
        )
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
        val (inputPricePm, outputPricePm) = when {
            "opus" in model -> 15.0 to 75.0
            "sonnet" in model -> 3.0 to 15.0
            "haiku" in model -> 0.25 to 1.25
            else -> 3.0 to 15.0
        }
        return (inputTokens * inputPricePm + outputTokens * outputPricePm) / 1_000_000.0
    }

    private fun buildToolDefinitions(catalog: ToolCatalog): List<ToolDefinitionDto> {
        return catalog.modelTools.map { tool ->
            when (tool) {
                is ClientModelTool -> ToolDefinitionDto(
                    name = tool.name,
                    description = tool.description,
                    inputSchema = tool.inputSchema.toJsonElementMap()
                )

                is ServerModelTool -> ToolDefinitionDto(
                    type = tool.type,
                    maxUses = tool.maxUses
                )
            }
        }
    }

    private fun resolveInitialToolSupport(model: String, baseUrl: String): EndpointToolSupport {
        val cached = endpointCapabilityStore.getSupport(baseUrl)
        if (cached.researchMode == ResearchToolMode.DISABLED && !cached.clientToolsEnabled) {
            Timber.tag("ClaudeApi").d(
                "Using cached disabled tool support for %s: %s",
                baseUrl,
                cached
            )
            return cached
        }
        val adjusted = if (modelSupportsOfficialResearch(model)) {
            cached
        } else {
            cached.copy(
                researchMode = ResearchToolMode.LOCAL_FALLBACK,
                reason = "Model $model does not support official web research tools."
            )
        }
        Timber.tag("ClaudeApi").d(
            "Resolved tool support for %s model=%s -> %s",
            baseUrl,
            model,
            adjusted
        )
        endpointCapabilityStore.updateSupport(baseUrl, adjusted)
        return adjusted
    }

    private fun modelSupportsOfficialResearch(model: String): Boolean {
        val normalized = model.lowercase()
        if ("claude-3-opus" in normalized) return false
        return "sonnet" in normalized || "haiku" in normalized || "opus-4" in normalized
    }

    private fun classifyCompatibilityAction(
        error: Throwable,
        support: EndpointToolSupport,
        catalog: ToolCatalog
    ): CompatibilityAction? {
        val message = generateSequence(error) { it.cause }
            .mapNotNull { it.message?.takeIf(String::isNotBlank) }
            .joinToString(" | ")
            .lowercase()
        val hasServerResearch = support.researchMode == ResearchToolMode.OFFICIAL_SERVER &&
            catalog.modelTools.any { it is ServerModelTool }
        val hasAnyTools = catalog.modelTools.isNotEmpty()
        val serverResearchMarkers = listOf(
            "web_search",
            "web_fetch",
            "server tool",
            "web-fetch",
            "anthropic-beta",
            "invalid tool type"
        )
        val toolMarkers = listOf(
            "\"tools\"",
            " tool ",
            "tool_use",
            "input_schema",
            "invalid_request_error",
            "unsupported parameter"
        )
        val genericEndpointRejectionMarkers = listOf(
            "http 400",
            "http 404",
            "http 405",
            "http 415",
            "http 422",
            "streaming failed and fallback also failed",
            "unexpected status"
        )

        val action = when {
            hasServerResearch && (
                serverResearchMarkers.any { it in message } ||
                    genericEndpointRejectionMarkers.any { it in message }
                ) ->
                CompatibilityAction.FALLBACK_TO_LOCAL_RESEARCH
            hasAnyTools && (
                toolMarkers.any { it in message } ||
                    genericEndpointRejectionMarkers.any { it in message }
                ) ->
                CompatibilityAction.DISABLE_TOOLS
            else -> null
        }
        if (action != null) {
            Timber.tag("ClaudeApi").w(
                "Compatibility downgrade triggered: action=%s support=%s message=%s",
                action,
                support,
                message
            )
        }
        return action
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

    private enum class CompatibilityAction {
        FALLBACK_TO_LOCAL_RESEARCH,
        DISABLE_TOOLS
    }
}
