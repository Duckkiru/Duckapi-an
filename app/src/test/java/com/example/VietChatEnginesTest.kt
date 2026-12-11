package com.example

import com.example.data.local.ConversationEntity
import com.example.data.local.GatewayEntity
import com.example.data.local.MessageEntity
import com.example.data.local.UsageLogEntity
import com.example.data.local.UserAccountEntity
import com.example.domain.AiRepository
import com.example.domain.AiStreamResult
import com.example.domain.ChatTurn
import com.example.domain.CompressionOutcome
import com.example.domain.ContextCompressionEngine
import com.example.domain.FailoverReason
import com.example.domain.GatewayFailoverException
import com.example.domain.GatewayOrchestrator
import com.example.domain.OrchestratorResult
import com.example.domain.QuotaEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VietChatEnginesTest {

    @Test
    fun quotaEngine_enforcesRpmRpdAndTokens() {
        val now = System.currentTimeMillis()
        val user = UserAccountEntity(
            userId = "u1",
            email = "test@vietchat.vn",
            displayName = "Test",
            rpmLimit = 2,
            rpdLimit = 10,
            dailyTokenLimit = 5_000
        )
        val logs = listOf(
            UsageLogEntity("1", "u1", "c1", "g1", "Gemini", "gemini-4-hydrogen", 500, 400, 0.001, "SUCCESS", now - 10_000),
            UsageLogEntity("2", "u1", "c1", "g1", "Gemini", "gemini-4-hydrogen", 600, 500, 0.002, "SUCCESS", now - 5_000)
        )

        val quota = QuotaEngine.computeUserQuota(user, logs, now)
        assertEquals(2, quota.rpmUsed)
        assertEquals(0, quota.rpmRemaining)
        assertEquals(8, quota.rpdRemaining)
        assertEquals(2_000, quota.totalTokensToday)
        assertFalse(quota.canSendRequest)
        assertTrue(quota.limitRejectionReason(now).orEmpty().contains("RPM"))
    }

    @Test
    fun gatewayOrchestrator_switchesGatewayAndRestartsOn429() = runTest {
        val gw1 = GatewayEntity(
            id = "g1", name = "Google Gemini Primary", providerType = "GOOGLE",
            modelId = "gemini-2.5-flash", priority = 1, enabled = true,
            requiresKey = true, hasConfiguredKey = true
        )
        val gw2 = GatewayEntity(
            id = "g2", name = "Google Gemini Fallback", providerType = "GOOGLE",
            modelId = "gemini-2.5-flash-lite", priority = 2, enabled = true,
            requiresKey = true, hasConfiguredKey = true
        )
        val gw3 = GatewayEntity(
            id = "g3", name = "OpenAI Disabled", providerType = "OPENAI",
            modelId = "gpt-4o-mini", priority = 3, enabled = false,
            requiresKey = true, hasConfiguredKey = false
        )

        val fakeAi = object : AiRepository {
            override val isFirebaseAiLogicEnabled = false
            override suspend fun streamFromGateway(
                gateway: GatewayEntity,
                systemContext: String,
                history: List<ChatTurn>,
                userPrompt: String,
                onChunk: suspend (String) -> Unit
            ): AiStreamResult {
                if (gateway.id == "g1") {
                    onChunk("Partial broken text...")
                    throw GatewayFailoverException(FailoverReason.RATE_LIMIT_429, "HTTP 429")
                }
                onChunk("Phản hồi sạch từ đầu")
                return AiStreamResult("Phản hồi sạch từ đầu", 120, 80, true)
            }

            override suspend fun summarizeHistory(
                existingSummary: String,
                olderMessages: List<MessageEntity>,
                latestCodeBlocks: List<String>,
                maxTargetChars: Int
            ): String = "Tóm tắt"
        }

        var resetCount = 0
        val cooldowns = mutableMapOf<String, Long>()
        val logged = mutableListOf<UsageLogEntity>()

        val orchestrator = GatewayOrchestrator(
            aiRepository = fakeAi,
            getGateways = { listOf(gw1, gw2, gw3) },
            getGatewayLogsSince = { _, _ -> emptyList() },
            markGatewayCooldown = { id, until, _ -> cooldowns[id] = until },
            recordUsageLog = { logged.add(it) }
        )

        val result = orchestrator.executeWithFailover(
            userId = "u1",
            conversationId = "c1",
            systemContext = "sys",
            history = emptyList(),
            userPrompt = "Xin chào",
            onGatewaySelected = { _, _ -> },
            onChunk = {},
            onResetStream = { resetCount++ }
        )

        assertTrue(result is OrchestratorResult.Success)
        val success = result as OrchestratorResult.Success
        assertEquals("gemini-2.5-flash-lite", success.gateway.modelId)
        assertTrue(success.failoverNotice.contains("Google Gemini Fallback"))
        assertEquals(2, resetCount) // Reset once for gw1, reset again for gw2 restart from scratch
        assertTrue(cooldowns.containsKey("g1"))
        assertTrue(logged.any { it.status == "FAILOVER" } && logged.any { it.status == "SUCCESS" })
    }

    @Test
    fun contextCompression_triggersAt70PercentAndPreservesRecentPinnedAndCode() = runTest {
        val conv = ConversationEntity(id = "c1", userId = "u1", title = "Code Chat")
        val longFiller = "Nội dung thảo luận chi tiết về kiến trúc phần mềm và tối ưu hệ thống di động. ".repeat(22)
        val messages = listOf(
            MessageEntity("m1", "c1", "u1", "user", longFiller, createdAt = 1L),
            MessageEntity("m2", "c1", "u1", "assistant", "Tin ghim quan trọng: dùng Clean Architecture.", pinned = true, createdAt = 2L),
            MessageEntity("m3", "c1", "u1", "user", longFiller, createdAt = 3L),
            MessageEntity("m4", "c1", "u1", "assistant", "Code mẫu:\n```kotlin\nfun hello() = println(\"Hi\")\n```\n$longFiller", createdAt = 4L),
            MessageEntity("m5", "c1", "u1", "user", "Câu hỏi gần 1", createdAt = 5L),
            MessageEntity("m6", "c1", "u1", "assistant", "Trả lời gần 2", createdAt = 6L),
            MessageEntity("m7", "c1", "u1", "user", "Câu hỏi gần 3", createdAt = 7L),
            MessageEntity("m8", "c1", "u1", "assistant", "Trả lời gần 4", createdAt = 8L)
        )

        val outcome = ContextCompressionEngine.evaluateAndCompress(
            conversation = conv,
            allMessages = messages,
            contextWindowTokens = 1_600,
            forceCompress = false,
            summarizer = { _, _, latestCode, _ ->
                "Tóm tắt ngắn gọn. " + latestCode.joinToString("\n")
            }
        )

        assertTrue(outcome is CompressionOutcome.Compressed)
        val compressed = outcome as CompressionOutcome.Compressed
        assertEquals(4, compressed.preservedRecentCount)
        assertEquals(1, compressed.preservedPinnedCount)
        assertEquals(1, compressed.preservedCodeCount)
        assertTrue(compressed.compressedTokens < compressed.previousTokens)
        assertTrue(compressed.newSummary.contains("fun hello()"))
    }
}
