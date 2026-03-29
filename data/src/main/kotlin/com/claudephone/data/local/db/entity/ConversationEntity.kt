package com.claudephone.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    @ColumnInfo(name = "working_dir_uri") val workingDirUri: String?,
    @ColumnInfo(name = "system_prompt") val systemPrompt: String?,
    val model: String,
    @ColumnInfo(name = "is_pinned") val isPinned: Boolean = false,
    @ColumnInfo(name = "total_input_tokens") val totalInputTokens: Long = 0,
    @ColumnInfo(name = "total_output_tokens") val totalOutputTokens: Long = 0,
    @ColumnInfo(name = "total_cost_usd") val totalCostUsd: Double = 0.0,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis()
)
