package com.claudephone.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.claudephone.data.local.db.entity.ConversationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {

    @Query("SELECT * FROM conversations ORDER BY is_pinned DESC, updated_at DESC")
    fun getAllConversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun getConversation(id: String): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConversation(conversation: ConversationEntity)

    @Update
    suspend fun updateConversation(conversation: ConversationEntity)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteConversation(id: String)

    @Query("""
        SELECT * FROM conversations
        WHERE id IN (
            SELECT DISTINCT conversation_id FROM messages
            WHERE content_json LIKE '%' || :query || '%'
        )
        OR title LIKE '%' || :query || '%'
        ORDER BY updated_at DESC
    """)
    suspend fun searchConversations(query: String): List<ConversationEntity>

    @Query("""
        UPDATE conversations
        SET total_input_tokens = total_input_tokens + :inputTokens,
            total_output_tokens = total_output_tokens + :outputTokens,
            total_cost_usd = total_cost_usd + :costUsd,
            updated_at = :updatedAt
        WHERE id = :conversationId
    """)
    suspend fun addTokenUsage(
        conversationId: String,
        inputTokens: Int,
        outputTokens: Int,
        costUsd: Double,
        updatedAt: Long = System.currentTimeMillis()
    )
}
