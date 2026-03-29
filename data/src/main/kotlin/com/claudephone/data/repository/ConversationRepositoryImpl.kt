package com.claudephone.data.repository

import com.claudephone.core.model.Conversation
import com.claudephone.core.model.Message
import com.claudephone.data.local.db.dao.ConversationDao
import com.claudephone.data.local.db.dao.MessageDao
import com.claudephone.data.mapper.toDomain
import com.claudephone.data.mapper.toEntity
import com.claudephone.domain.repository.ConversationRepository
import com.claudephone.domain.repository.MessageRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ConversationRepositoryImpl @Inject constructor(
    private val conversationDao: ConversationDao
) : ConversationRepository {

    override fun getConversations(): Flow<List<Conversation>> =
        conversationDao.getAllConversations().map { list -> list.map { it.toDomain() } }

    override suspend fun getConversation(id: String): Conversation? =
        conversationDao.getConversation(id)?.toDomain()

    override suspend fun createConversation(conversation: Conversation): Conversation {
        conversationDao.insertConversation(conversation.toEntity())
        return conversation
    }

    override suspend fun updateConversation(conversation: Conversation) {
        conversationDao.updateConversation(conversation.toEntity())
    }

    override suspend fun deleteConversation(id: String) {
        conversationDao.deleteConversation(id)
    }

    override suspend fun searchConversations(query: String): List<Conversation> =
        conversationDao.searchConversations(query).map { it.toDomain() }
}

@Singleton
class MessageRepositoryImpl @Inject constructor(
    private val messageDao: MessageDao
) : MessageRepository {

    override fun getMessages(conversationId: String): Flow<List<Message>> =
        messageDao.getMessages(conversationId).map { list -> list.map { it.toDomain() } }

    override suspend fun getMessage(id: String): Message? =
        messageDao.getMessage(id)?.toDomain()

    override suspend fun insertMessage(message: Message): Message {
        val nextOrder = (messageDao.getMaxSortOrder(message.conversationId) ?: -1) + 1
        messageDao.insertMessage(message.copy(sortOrder = nextOrder).toEntity())
        return message.copy(sortOrder = nextOrder)
    }

    override suspend fun updateMessage(message: Message) {
        messageDao.updateMessage(message.toEntity())
    }

    override suspend fun deleteMessage(id: String) {
        messageDao.deleteMessage(id)
    }

    override suspend fun getLastMessage(conversationId: String): Message? =
        messageDao.getLastMessage(conversationId)?.toDomain()
}
