package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "user_accounts")
data class UserAccountEntity(
    @PrimaryKey val userId: String,
    val email: String,
    val displayName: String,
    val isAdmin: Boolean = false,
    val rpmLimit: Int = 15,
    val rpdLimit: Int = 150,
    val dailyTokenLimit: Int = 200_000,
    val isBlocked: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "conversations",
    indices = [Index(value = ["userId", "updatedAt"])]
)
data class ConversationEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val contextSummary: String = "",
    val compressedUpToTimestamp: Long = 0L,
    val estimatedContextTokens: Int = 0,
    val activeGatewayId: String = "gemini_primary",
    val parentConversationId: String? = null,
    val compressionCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "messages",
    indices = [Index(value = ["conversationId", "createdAt"]), Index(value = ["userId"])]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val userId: String,
    val role: String, // "user" | "assistant" | "system"
    val content: String,
    val modelName: String = "",
    val gatewayName: String = "",
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val pinned: Boolean = false,
    val failoverNotice: String = "",
    val isPlaceholderResponse: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "gateways",
    indices = [Index(value = ["priority"])]
)
data class GatewayEntity(
    @PrimaryKey val id: String,
    val name: String,
    val providerType: String, // "GOOGLE" | "OPENAI" | "CLAUDE" | "DEEPSEEK" | "GROQ" | "OPENROUTER" | "XAI" | "MISTRAL" | "CUSTOM"
    val modelId: String,
    val baseUrl: String = "",
    val priority: Int,
    val enabled: Boolean,
    val requiresKey: Boolean,
    val hasConfiguredKey: Boolean,
    val contextWindowTokens: Int = 16_000,
    val rpmLimit: Int = 20,
    val rpdLimit: Int = 500,
    val inputCostPer1M: Double = 0.075,
    val outputCostPer1M: Double = 0.30,
    val cooldownUntilMs: Long = 0L,
    val simulateFailureMode: String = "", // "" | "429" | "TIMEOUT" | "503" for testing GĐ3 failover
    val lastError: String = ""
)

@Entity(
    tableName = "usage_logs",
    indices = [Index(value = ["userId", "createdAt"]), Index(value = ["gatewayId", "createdAt"])]
)
data class UsageLogEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val conversationId: String,
    val gatewayId: String,
    val gatewayName: String,
    val modelName: String,
    val inputTokens: Int,
    val outputTokens: Int,
    val estimatedCostUsd: Double,
    val status: String, // "SUCCESS" | "FAILOVER" | "ERROR"
    val createdAt: Long = System.currentTimeMillis()
)
