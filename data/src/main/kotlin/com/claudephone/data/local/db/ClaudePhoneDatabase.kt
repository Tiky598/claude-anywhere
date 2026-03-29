package com.claudephone.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.claudephone.data.local.db.converter.ContentBlockConverter
import com.claudephone.data.local.db.dao.ConversationDao
import com.claudephone.data.local.db.dao.MessageDao
import com.claudephone.data.local.db.entity.ConversationEntity
import com.claudephone.data.local.db.entity.MessageEntity

@Database(
    entities = [ConversationEntity::class, MessageEntity::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(ContentBlockConverter::class)
abstract class ClaudePhoneDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao

    companion object {
        const val DATABASE_NAME = "claudephone.db"
    }
}
