package com.example.domain

import com.example.data.local.ConversationEntity
import com.example.data.local.MessageEntity

data class ContextUsageMetrics(
    val usedTokens: Int,
    val maxTokens: Int,
    val ratio: Float,
    val pinnedCount: Int,
    val hasSummary: Boolean
) {
    val percentInt: Int get() = (ratio * 100f).toInt().coerceIn(0, 100)
    val shouldCompress: Boolean get() = ratio >= ContextCompressionEngine.COMPRESSION_TRIGGER_RATIO
}

data class PromptWindow(
    val systemContext: String,
    val promptMessages: List<ChatTurn>,
    val estimatedTokens: Int
)

data class ChatTurn(
    val role: String,
    val content: String
)

sealed interface CompressionOutcome {
    data object NotNeeded : CompressionOutcome
    data class Compressed(
        val newSummary: String,
        val compressedUpToTimestamp: Long,
        val previousTokens: Int,
        val compressedTokens: Int,
        val targetMaxTokens: Int,
        val preservedRecentCount: Int,
        val preservedPinnedCount: Int,
        val preservedCodeCount: Int
    ) : CompressionOutcome

    data class RolloverToNewChat(
        val handoffSummary: String,
        val latestCodeSnippets: List<String>,
        val pinnedExcerpts: List<String>,
        val reason: String
    ) : CompressionOutcome
}

object ContextCompressionEngine {
    const val COMPRESSION_TRIGGER_RATIO = 0.70f
    const val COMPRESSION_TARGET_RATIO = 0.30f
    const val KEEP_RECENT_COUNT = 4

    private val CODE_FENCE_REGEX = Regex("```([a-zA-Z0-9_+-]*)\\n([\\s\\S]*?)```")

    fun estimateTokens(text: String): Int {
        if (text.isBlank()) return 0
        val hasCode = text.contains("```")
        val charsPerToken = if (hasCode) 3.0 else 3.4
        return (text.length / charsPerToken).toInt().coerceAtLeast(1)
    }

    fun extractLatestCodeBlocks(messages: List<MessageEntity>, maxBlocks: Int = 2): List<String> {
        val found = mutableListOf<String>()
        for (msg in messages.asReversed()) {
            val matches = CODE_FENCE_REGEX.findAll(msg.content).toList()
            for (match in matches.asReversed()) {
                found.add(match.value.trim())
                if (found.size >= maxBlocks) return found.reversed()
            }
        }
        return found.reversed()
    }

    fun buildActivePromptWindow(
        conversation: ConversationEntity,
        allMessages: List<MessageEntity>
    ): PromptWindow {
        val summary = conversation.contextSummary.trim()
        val cutoff = conversation.compressedUpToTimestamp

        val systemBuilder = StringBuilder()
        systemBuilder.append("Bạn là Duck API, trợ lý AI tiếng Việt thông minh, rõ ràng và chính xác.")
        if (summary.isNotEmpty()) {
            systemBuilder.append("\n\n[BẢN TÓM TẮT NGỮ CẢNH ĐÃ NÉN]:\n")
            systemBuilder.append(summary)
        }

        // Preserve: messages after compression cutoff OR pinned messages OR last 4 messages
        val recentIds = allMessages.takeLast(KEEP_RECENT_COUNT).map { it.id }.toSet()
        val activeMessages = allMessages.filter { msg ->
            msg.createdAt > cutoff || msg.pinned || msg.id in recentIds
        }

        val turns = activeMessages.map { ChatTurn(role = it.role, content = it.content) }
        val totalTokens = estimateTokens(systemBuilder.toString()) +
            turns.sumOf { estimateTokens(it.content) + 4 }

        return PromptWindow(
            systemContext = systemBuilder.toString(),
            promptMessages = turns,
            estimatedTokens = totalTokens
        )
    }

    fun measureContextUsage(
        conversation: ConversationEntity,
        allMessages: List<MessageEntity>,
        contextWindowTokens: Int
    ): ContextUsageMetrics {
        val safeMax = contextWindowTokens.coerceAtLeast(1_000)
        val window = buildActivePromptWindow(conversation, allMessages)
        return ContextUsageMetrics(
            usedTokens = window.estimatedTokens,
            maxTokens = safeMax,
            ratio = (window.estimatedTokens.toFloat() / safeMax.toFloat()).coerceAtLeast(0f),
            pinnedCount = allMessages.count { it.pinned },
            hasSummary = conversation.contextSummary.isNotBlank()
        )
    }

    /**
     * GĐ4 Compression algorithm:
     * - Trigger at >= 70% context window (or manual trigger).
     * - Target <= 30% context window.
     * - NEVER deletes original messages in database.
     * - Always keeps last 4 messages verbatim, all pinned messages, and latest code blocks.
     * - If compressed context STILL exceeds 70%, returns RolloverToNewChat with handoff summary.
     */
    suspend fun evaluateAndCompress(
        conversation: ConversationEntity,
        allMessages: List<MessageEntity>,
        contextWindowTokens: Int,
        forceCompress: Boolean = false,
        summarizer: suspend (existingSummary: String, olderMessages: List<MessageEntity>, latestCode: List<String>, maxTargetChars: Int) -> String
    ): CompressionOutcome {
        val safeMax = contextWindowTokens.coerceAtLeast(1_000)
        val currentMetrics = measureContextUsage(conversation, allMessages, safeMax)
        if (!forceCompress && !currentMetrics.shouldCompress) {
            return CompressionOutcome.NotNeeded
        }

        val recentMessages = allMessages.takeLast(KEEP_RECENT_COUNT)
        val recentIds = recentMessages.map { it.id }.toSet()
        val pinnedMessages = allMessages.filter { it.pinned && it.id !in recentIds }
        val pinnedIds = pinnedMessages.map { it.id }.toSet()

        val olderToCompress = allMessages.filter { msg ->
            msg.id !in recentIds && msg.id !in pinnedIds && msg.createdAt > conversation.compressedUpToTimestamp
        }

        val latestCodeBlocks = extractLatestCodeBlocks(allMessages, maxBlocks = 2)
        val targetMaxTokens = (safeMax * COMPRESSION_TARGET_RATIO).toInt().coerceAtLeast(300)

        // Reserve space for recent 4 + pinned; remaining budget goes to summary
        val protectedTokens = recentMessages.sumOf { estimateTokens(it.content) + 4 } +
            pinnedMessages.sumOf { estimateTokens(it.content) + 4 }
        val availableSummaryTokens = (targetMaxTokens - protectedTokens).coerceAtLeast(220)
        val maxSummaryChars = (availableSummaryTokens * 3.2).toInt().coerceAtLeast(500)

        val compressedSummary = if (olderToCompress.isNotEmpty() || conversation.contextSummary.isBlank()) {
            summarizer(
                conversation.contextSummary,
                olderToCompress.ifEmpty { allMessages.dropLast(1) },
                latestCodeBlocks,
                maxSummaryChars
            )
        } else {
            conversation.contextSummary.take(maxSummaryChars)
        }

        val newCutoff = olderToCompress.maxOfOrNull { it.createdAt }
            ?: allMessages.dropLast(KEEP_RECENT_COUNT).maxOfOrNull { it.createdAt }
            ?: conversation.compressedUpToTimestamp

        val projectedConversation = conversation.copy(
            contextSummary = compressedSummary,
            compressedUpToTimestamp = newCutoff
        )
        val afterMetrics = measureContextUsage(projectedConversation, allMessages, safeMax)

        // If STILL >= 70% even after compressing (e.g., 4 huge recent messages or many huge pinned messages)
        if (afterMetrics.ratio >= COMPRESSION_TRIGGER_RATIO) {
            val pinnedExcerpts = allMessages.filter { it.pinned }.map { msg ->
                val roleLabel = if (msg.role == "user") "Người dùng" else "AI"
                "• [$roleLabel - Đã ghim]: ${msg.content.take(280)}"
            }
            val handoffSummary = buildString {
                append(compressedSummary)
                if (recentMessages.isNotEmpty()) {
                    append("\n\n**Diễn biến gần nhất:**\n")
                    recentMessages.takeLast(2).forEach { msg ->
                        val who = if (msg.role == "user") "Bạn" else "AI"
                        append("- $who: ${msg.content.replace("\n", " ").take(180)}\n")
                    }
                }
            }.trim()

            return CompressionOutcome.RolloverToNewChat(
                handoffSummary = handoffSummary,
                latestCodeSnippets = latestCodeBlocks,
                pinnedExcerpts = pinnedExcerpts,
                reason = "Ngữ cảnh sau nén vẫn đạt ${afterMetrics.percentInt}% (>70%). Đã tự động mở cuộc trò chuyện mới kèm tóm tắt và mã nguồn mới nhất."
            )
        }

        return CompressionOutcome.Compressed(
            newSummary = compressedSummary,
            compressedUpToTimestamp = newCutoff,
            previousTokens = currentMetrics.usedTokens,
            compressedTokens = afterMetrics.usedTokens,
            targetMaxTokens = targetMaxTokens,
            preservedRecentCount = recentMessages.size,
            preservedPinnedCount = allMessages.count { it.pinned },
            preservedCodeCount = latestCodeBlocks.size
        )
    }
}
