package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.BuildConfig

object SecretsProvider {
    fun openAiApiKey(): String = BuildConfig.OPENAI_API_KEY
    fun anthropicApiKey(): String = BuildConfig.ANTHROPIC_API_KEY

    fun hasValidOpenAiKey(): Boolean {
        val key = openAiApiKey().trim()
        return key.isNotEmpty() && !key.startsWith("YOUR_") && key != "null"
    }

    fun hasValidAnthropicKey(): Boolean {
        val key = anthropicApiKey().trim()
        return key.isNotEmpty() && !key.startsWith("YOUR_") && key != "null"
    }

    fun hasKeyForProvider(providerType: String): Boolean = when (providerType.uppercase()) {
        "OPENAI" -> hasValidOpenAiKey()
        "CLAUDE" -> hasValidAnthropicKey()
        else -> false
    }

    fun secretKeyForProvider(providerType: String): String = when (providerType.uppercase()) {
        "OPENAI" -> if (hasValidOpenAiKey()) openAiApiKey().trim() else ""
        "CLAUDE" -> if (hasValidAnthropicKey()) anthropicApiKey().trim() else ""
        else -> ""
    }
}

@Database(
    entities = [
        UserAccountEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        GatewayEntity::class,
        UsageLogEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class VietChatDatabase : RoomDatabase() {
    abstract fun userAccountDao(): UserAccountDao
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun gatewayDao(): GatewayDao
    abstract fun usageLogDao(): UsageLogDao

    companion object {
        @Volatile
        private var INSTANCE: VietChatDatabase? = null

        fun getInstance(context: Context): VietChatDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VietChatDatabase::class.java,
                    "vietchat_ai.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
