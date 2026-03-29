package com.claudephone.presentation.screen.conversations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.claudephone.core.model.Conversation
import com.claudephone.data.local.datastore.SettingsDataStore
import com.claudephone.domain.repository.ConversationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class ConversationListUiState(
    val conversations: List<Conversation> = emptyList(),
    val isLoading: Boolean = false
)

@HiltViewModel
class ConversationListViewModel @Inject constructor(
    private val conversationRepo: ConversationRepository,
    private val settingsDataStore: SettingsDataStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(ConversationListUiState())
    val uiState: StateFlow<ConversationListUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            conversationRepo.getConversations().collect { conversations ->
                _uiState.update { it.copy(conversations = conversations) }
            }
        }
    }

    fun createNewConversation(onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val apiConfig = settingsDataStore.getApiConfig().first()
            val conv = Conversation(
                id = UUID.randomUUID().toString(),
                title = "New Chat",
                model = apiConfig.model
            )
            conversationRepo.createConversation(conv)
            onCreated(conv.id)
        }
    }

    fun deleteConversation(id: String) {
        viewModelScope.launch {
            conversationRepo.deleteConversation(id)
        }
    }
}
