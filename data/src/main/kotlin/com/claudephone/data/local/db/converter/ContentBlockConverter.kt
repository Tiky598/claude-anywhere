package com.claudephone.data.local.db.converter

import androidx.room.TypeConverter
import com.claudephone.core.model.ContentBlock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class ContentBlockConverter {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    @TypeConverter
    fun fromContentBlocks(blocks: List<ContentBlock>): String =
        json.encodeToString(blocks)

    @TypeConverter
    fun toContentBlocks(json: String): List<ContentBlock> =
        try {
            this.json.decodeFromString<List<ContentBlock>>(json)
        } catch (e: Exception) {
            emptyList()
        }
}
