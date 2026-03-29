package com.claudephone.domain.repository

import com.claudephone.core.model.Conversation
import com.claudephone.core.model.Message
import kotlinx.coroutines.flow.Flow

interface ConversationRepository {
    fun getConversations(): Flow<List<Conversation>>
    suspend fun getConversation(id: String): Conversation?
    suspend fun createConversation(conversation: Conversation): Conversation
    suspend fun updateConversation(conversation: Conversation)
    suspend fun deleteConversation(id: String)
    suspend fun searchConversations(query: String): List<Conversation>
}

interface MessageRepository {
    fun getMessages(conversationId: String): Flow<List<Message>>
    suspend fun getMessage(id: String): Message?
    suspend fun insertMessage(message: Message): Message
    suspend fun updateMessage(message: Message)
    suspend fun deleteMessage(id: String)
    suspend fun getLastMessage(conversationId: String): Message?
}
