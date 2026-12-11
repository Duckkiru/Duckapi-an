package com.example.domain

import com.example.data.local.GatewayEntity
import com.example.data.local.MessageEntity
import com.example.data.local.UsageLogEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID
import java.util.concurrent.TimeUnit

data class ProviderSpec(
    val type: String,
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val keyHint: String,
    val defaultInCost: Double,
    val defaultOutCost: Double
)

object ProviderCatalog {
    val providers: List<ProviderSpec> = listOf(
        ProviderSpec(
            type = "GOOGLE",
            displayName = "Google Gemini API",
            defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
            defaultModel = "gemini-2.5-flash",
            keyHint = "AIzaSy...",
            defaultInCost = 0.15,
            defaultOutCost = 0.60
        ),
        ProviderSpec(
            type = "OPENAI",
            displayName = "OpenAI",
            defaultBaseUrl = "https://api.openai.com/v1/chat/completions",
            defaultModel = "gpt-4o-mini",
            keyHint = "sk-proj-...",
            defaultInCost = 0.15,
            defaultOutCost = 0.60
        ),
        ProviderSpec(
            type = "CLAUDE",
            displayName = "Anthropic Claude",
            defaultBaseUrl = "https://api.anthropic.com/v1/messages",
            defaultModel = "claude-3-5-sonnet-latest",
            keyHint = "sk-ant-...",
            defaultInCost = 3.00,
            defaultOutCost = 15.00
        ),
        ProviderSpec(
            type = "DEEPSEEK",
            displayName = "DeepSeek",
            defaultBaseUrl = "https://api.deepseek.com/v1/chat/completions",
            defaultModel = "deepseek-chat",
            keyHint = "sk-...",
            defaultInCost = 0.27,
            defaultOutCost = 1.10
        ),
        ProviderSpec(
            type = "GROQ",
            displayName = "Groq (Siêu nhanh)",
            defaultBaseUrl = "https://api.groq.com/openai/v1/chat/completions",
            defaultModel = "llama-3.3-70b-versatile",
            keyHint = "gsk_...",
            defaultInCost = 0.59,
            defaultOutCost = 0.79
        ),
        ProviderSpec(
            type = "OPENROUTER",
            displayName = "OpenRouter (100+ Model)",
            defaultBaseUrl = "https://openrouter.ai/api/v1/chat/completions",
            defaultModel = "google/gemini-2.5-flash",
            keyHint = "sk-or-v1-...",
            defaultInCost = 0.15,
            defaultOutCost = 0.60
        ),
        ProviderSpec(
            type = "XAI",
            displayName = "xAI Grok",
            defaultBaseUrl = "https://api.x.ai/v1/chat/completions",
            defaultModel = "grok-2-latest",
            keyHint = "xai-...",
            defaultInCost = 2.00,
            defaultOutCost = 10.00
        ),
        ProviderSpec(
            type = "MISTRAL",
            displayName = "Mistral AI",
            defaultBaseUrl = "https://api.mistral.ai/v1/chat/completions",
            defaultModel = "mistral-large-latest",
            keyHint = "mistral-...",
            defaultInCost = 2.00,
            defaultOutCost = 6.00
        ),
        ProviderSpec(
            type = "LOCAL",
            displayName = "AI cục bộ (LiteRT / API tương thích)",
            defaultBaseUrl = "http://127.0.0.1:9379/v1/chat/completions",
            defaultModel = "local-model",
            keyHint = "Để trống nếu máy chủ không yêu cầu",
            defaultInCost = 0.0,
            defaultOutCost = 0.0
        ),
        ProviderSpec(
            type = "CUSTOM",
            displayName = "Custom API",
            defaultBaseUrl = "https://api.together.xyz/v1/chat/completions",
            defaultModel = "meta-llama/Llama-3.3-70B-Instruct-Turbo",
            keyHint = "API key bất kỳ...",
            defaultInCost = 0.20,
            defaultOutCost = 0.60
        )
    )

    fun specFor(type: String): ProviderSpec {
        val normalized = if (type.equals("GEMINI", ignoreCase = true)) "GOOGLE" else type.uppercase()
        return providers.firstOrNull { it.type == normalized } ?: providers.last()
    }
}

enum class FailoverReason(val labelVi: String, val cooldownMs: Long) {
    RATE_LIMIT_429("HTTP 429 Quá giới hạn", 60_000L),
    QUOTA_EXCEEDED("Đã đạt hạn mức dịch vụ", 60_000L),
    TIMEOUT("Quá thời gian chờ", 30_000L),
    SERVER_5XX("Dịch vụ đang gặp sự cố", 45_000L)
}

class GatewayFailoverException(
    val reason: FailoverReason,
    override val message: String
) : Exception(message)

data class AiStreamResult(
    val fullText: String,
    val inputTokens: Int,
    val outputTokens: Int,
    val isPlaceholderResponse: Boolean
)

sealed interface OrchestratorResult {
    data class Success(
        val text: String,
        val gateway: GatewayEntity,
        val inputTokens: Int,
        val outputTokens: Int,
        val failoverNotice: String,
        val isPlaceholderResponse: Boolean
    ) : OrchestratorResult

    data class AllGatewaysExhausted(
        val earliestRetryAtMs: Long,
        val details: String
    ) : OrchestratorResult
}

interface AiRepository {
    val isFirebaseAiLogicEnabled: Boolean

    suspend fun streamFromGateway(
        gateway: GatewayEntity,
        systemContext: String,
        history: List<ChatTurn>,
        userPrompt: String,
        onChunk: suspend (accumulatedText: String) -> Unit
    ): AiStreamResult

    suspend fun summarizeHistory(
        existingSummary: String,
        olderMessages: List<MessageEntity>,
        latestCodeBlocks: List<String>,
        maxTargetChars: Int
    ): String
}

class MultiProviderAiRepository(
    private val resolveApiKey: suspend (GatewayEntity) -> String = { "" }
) : AiRepository {
    override val isFirebaseAiLogicEnabled: Boolean = false

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(50, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    override suspend fun streamFromGateway(
        gateway: GatewayEntity,
        systemContext: String,
        history: List<ChatTurn>,
        userPrompt: String,
        onChunk: suspend (accumulatedText: String) -> Unit
    ): AiStreamResult {
        when (gateway.simulateFailureMode.uppercase()) {
            "429" -> throw GatewayFailoverException(FailoverReason.RATE_LIMIT_429, "Mô phỏng lỗi 429 trên ${gateway.name}")
            "TIMEOUT" -> throw GatewayFailoverException(FailoverReason.TIMEOUT, "Mô phỏng Timeout trên ${gateway.name}")
            "503" -> throw GatewayFailoverException(FailoverReason.SERVER_5XX, "Mô phỏng lỗi 503 trên ${gateway.name}")
        }

        val apiKey = resolveApiKey(gateway).trim()
        val provider = gateway.providerType.uppercase()

        if (provider == "PREVIEW") {
            return streamLocalPreview(gateway, systemContext, history, userPrompt, onChunk)
        }

        if (apiKey.isEmpty()) {
            throw GatewayFailoverException(
                FailoverReason.QUOTA_EXCEEDED,
                "Chưa thêm khóa API cho ${gateway.name}."
            )
        }

        return when (provider) {
            "GOOGLE", "GEMINI" -> streamGoogleGemini(gateway, apiKey, systemContext, history, userPrompt, onChunk)
            "CLAUDE" -> streamClaude(gateway, apiKey, systemContext, history, userPrompt, onChunk)
            else -> streamOpenAiCompatible(gateway, apiKey, systemContext, history, userPrompt, onChunk)
        }
    }

    /**
     * Real Google Gemini API SSE streaming via user-supplied Google AI Studio API key.
     */
    private suspend fun streamGoogleGemini(
        gateway: GatewayEntity,
        apiKey: String,
        systemContext: String,
        history: List<ChatTurn>,
        userPrompt: String,
        onChunk: suspend (accumulatedText: String) -> Unit
    ): AiStreamResult = withContext(Dispatchers.IO) {
        val base = validateGatewayUrl(
            gateway.baseUrl.ifBlank { ProviderCatalog.specFor("GOOGLE").defaultBaseUrl },
            allowHttp = false
        ).toString().trimEnd('/')
        val cleanModel = gateway.modelId.removePrefix("models/").trim()
        val url = "$base/models/$cleanModel:streamGenerateContent?alt=sse"

        val contentsArray = JSONArray().apply {
            history.forEach { turn ->
                val geminiRole = if (turn.role == "user") "user" else "model"
                put(
                    JSONObject()
                        .put("role", geminiRole)
                        .put("parts", JSONArray().put(JSONObject().put("text", turn.content)))
                )
            }
            put(
                JSONObject()
                    .put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
            )
        }

        val payload = JSONObject().apply {
            if (systemContext.isNotBlank()) {
                put(
                    "system_instruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemContext)))
                )
            }
            put("contents", contentsArray)
        }

        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val accumulated = StringBuilder()
        var promptTokens = 0
        var candidateTokens = 0

        httpClient.newCall(request).execute().use { response ->
            classifyHttpError(response.code, gateway.name)
            val body = response.body ?: throw GatewayFailoverException(FailoverReason.SERVER_5XX, "Phản hồi rỗng từ Google API")
            BufferedReader(InputStreamReader(body.byteStream())).use { reader ->
                var line = reader.readLine()
                while (line != null) {
                    if (line.startsWith("data:")) {
                        val data = line.removePrefix("data:").trim()
                        if (data.isNotEmpty() && data != "[DONE]") {
                            runCatching {
                                val obj = JSONObject(data)
                                val candidates = obj.optJSONArray("candidates")
                                val parts = candidates
                                    ?.optJSONObject(0)
                                    ?.optJSONObject("content")
                                    ?.optJSONArray("parts")
                                if (parts != null) {
                                    for (i in 0 until parts.length()) {
                                        val delta = parts.optJSONObject(i)?.optString("text", "").orEmpty()
                                        if (delta.isNotEmpty()) {
                                            accumulated.append(delta)
                                            onChunk(accumulated.toString())
                                        }
                                    }
                                }
                                obj.optJSONObject("usageMetadata")?.let { usage ->
                                    val p = usage.optInt("promptTokenCount", 0)
                                    val c = usage.optInt("candidatesTokenCount", 0)
                                    if (p > 0) promptTokens = p
                                    if (c > 0) candidateTokens = c
                                }
                            }
                        }
                    }
                    line = reader.readLine()
                }
            }
        }

        val full = accumulated.toString()
        val finalIn = if (promptTokens > 0) promptTokens else {
            ContextCompressionEngine.estimateTokens(systemContext + userPrompt) +
                history.sumOf { ContextCompressionEngine.estimateTokens(it.content) }
        }
        val finalOut = if (candidateTokens > 0) candidateTokens else ContextCompressionEngine.estimateTokens(full)

        AiStreamResult(
            fullText = full,
            inputTokens = finalIn,
            outputTokens = finalOut,
            isPlaceholderResponse = false
        )
    }

    /**
     * Real SSE streaming for OpenAI, DeepSeek, Groq, OpenRouter, xAI Grok, Mistral, and Custom OpenAI-compatible APIs.
     */
    private suspend fun streamOpenAiCompatible(
        gateway: GatewayEntity,
        apiKey: String,
        systemContext: String,
        history: List<ChatTurn>,
        userPrompt: String,
        onChunk: suspend (accumulatedText: String) -> Unit
    ): AiStreamResult = withContext(Dispatchers.IO) {
        val spec = ProviderCatalog.specFor(gateway.providerType)
        val endpoint = validateGatewayUrl(
            gateway.baseUrl.ifBlank { spec.defaultBaseUrl },
            allowHttp = gateway.providerType.equals("LOCAL", ignoreCase = true)
        ).toString()

        val messagesJson = JSONArray().apply {
            if (systemContext.isNotBlank()) {
                put(JSONObject().put("role", "system").put("content", systemContext))
            }
            history.forEach { turn ->
                val role = if (turn.role == "user") "user" else "assistant"
                put(JSONObject().put("role", role).put("content", turn.content))
            }
            put(JSONObject().put("role", "user").put("content", userPrompt))
        }

        val payload = JSONObject().apply {
            put("model", gateway.modelId)
            put("stream", true)
            put("messages", messagesJson)
        }

        val reqBuilder = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))

        if (gateway.providerType.equals("OPENROUTER", ignoreCase = true)) {
            reqBuilder.header("X-Title", "Duck API")
        }

        val accumulated = StringBuilder()
        var promptTokens = 0
        var completionTokens = 0

        httpClient.newCall(reqBuilder.build()).execute().use { response ->
            classifyHttpError(response.code, gateway.name)
            val body = response.body ?: throw GatewayFailoverException(FailoverReason.SERVER_5XX, "Phản hồi rỗng từ ${gateway.name}")
            BufferedReader(InputStreamReader(body.byteStream())).use { reader ->
                var line = reader.readLine()
                while (line != null) {
                    if (line.startsWith("data:")) {
                        val data = line.removePrefix("data:").trim()
                        if (data == "[DONE]") break
                        runCatching {
                            val obj = JSONObject(data)
                            val delta = obj.optJSONArray("choices")
                                ?.optJSONObject(0)
                                ?.optJSONObject("delta")
                                ?.optString("content", "")
                                .orEmpty()
                            if (delta.isNotEmpty()) {
                                accumulated.append(delta)
                                onChunk(accumulated.toString())
                            }
                            obj.optJSONObject("usage")?.let { u ->
                                val p = u.optInt("prompt_tokens", 0)
                                val c = u.optInt("completion_tokens", 0)
                                if (p > 0) promptTokens = p
                                if (c > 0) completionTokens = c
                            }
                        }
                    }
                    line = reader.readLine()
                }
            }
        }

        val full = accumulated.toString()
        val finalIn = if (promptTokens > 0) promptTokens else {
            ContextCompressionEngine.estimateTokens(systemContext + userPrompt) +
                history.sumOf { ContextCompressionEngine.estimateTokens(it.content) }
        }
        val finalOut = if (completionTokens > 0) completionTokens else ContextCompressionEngine.estimateTokens(full)
        AiStreamResult(fullText = full, inputTokens = finalIn, outputTokens = finalOut, isPlaceholderResponse = false)
    }

    private suspend fun streamClaude(
        gateway: GatewayEntity,
        apiKey: String,
        systemContext: String,
        history: List<ChatTurn>,
        userPrompt: String,
        onChunk: suspend (accumulatedText: String) -> Unit
    ): AiStreamResult = withContext(Dispatchers.IO) {
        val endpoint = validateGatewayUrl(
            gateway.baseUrl.ifBlank { ProviderCatalog.specFor("CLAUDE").defaultBaseUrl },
            allowHttp = false
        ).toString()

        val messagesJson = JSONArray().apply {
            history.forEach { turn ->
                val role = if (turn.role == "user") "user" else "assistant"
                put(JSONObject().put("role", role).put("content", turn.content))
            }
            put(JSONObject().put("role", "user").put("content", userPrompt))
        }

        val payload = JSONObject().apply {
            put("model", gateway.modelId)
            put("max_tokens", 2048)
            put("stream", true)
            put("system", systemContext)
            put("messages", messagesJson)
        }

        val request = Request.Builder()
            .url(endpoint)
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val accumulated = StringBuilder()
        var inputTokens = 0
        var outputTokens = 0

        httpClient.newCall(request).execute().use { response ->
            classifyHttpError(response.code, gateway.name)
            val body = response.body ?: throw GatewayFailoverException(FailoverReason.SERVER_5XX, "Phản hồi rỗng từ Claude")
            BufferedReader(InputStreamReader(body.byteStream())).use { reader ->
                var line = reader.readLine()
                while (line != null) {
                    if (line.startsWith("data:")) {
                        val data = line.removePrefix("data:").trim()
                        runCatching {
                            val obj = JSONObject(data)
                            when (obj.optString("type")) {
                                "message_start" -> {
                                    val u = obj.optJSONObject("message")?.optJSONObject("usage")
                                    if (u != null) inputTokens = u.optInt("input_tokens", inputTokens)
                                }
                                "content_block_delta" -> {
                                    val delta = obj.optJSONObject("delta")?.optString("text", "").orEmpty()
                                    if (delta.isNotEmpty()) {
                                        accumulated.append(delta)
                                        onChunk(accumulated.toString())
                                    }
                                }
                                "message_delta" -> {
                                    val u = obj.optJSONObject("usage")
                                    if (u != null) outputTokens = u.optInt("output_tokens", outputTokens)
                                }
                            }
                        }
                    }
                    line = reader.readLine()
                }
            }
        }

        val full = accumulated.toString()
        val finalIn = if (inputTokens > 0) inputTokens else {
            ContextCompressionEngine.estimateTokens(systemContext + userPrompt) +
                history.sumOf { ContextCompressionEngine.estimateTokens(it.content) }
        }
        val finalOut = if (outputTokens > 0) outputTokens else ContextCompressionEngine.estimateTokens(full)
        AiStreamResult(fullText = full, inputTokens = finalIn, outputTokens = finalOut, isPlaceholderResponse = false)
    }

    private suspend fun streamLocalPreview(
        gateway: GatewayEntity,
        systemContext: String,
        history: List<ChatTurn>,
        userPrompt: String,
        onChunk: suspend (accumulatedText: String) -> Unit
    ): AiStreamResult {
        val reply = """
            ### Chưa kết nối dịch vụ AI

            Tin nhắn của bạn chưa được gửi đến AI vì chưa có dịch vụ nào được kết nối.

            Để bắt đầu, hãy chọn nút API ở thanh trên cùng và thêm khóa của dịch vụ bạn muốn dùng:
            - **Google Gemini API** (`gemini-2.5-flash`, `gemini-2.5-pro`, `gemini-2.5-flash-lite`)
            - **OpenAI** (`gpt-4o-mini`, `gpt-4o`), **Claude** (`claude-3-5-sonnet-latest`)
            - **DeepSeek**, **Groq**, **OpenRouter**, **xAI Grok**, **Mistral**
            - **Local Model (Ollama, LM Studio)** hoặc **Custom OpenAI-Compatible**

            *Khóa API được lưu trên thiết bị này.*
        """.trimIndent()

        val sb = StringBuilder()
        reply.split(Regex("(?<=\\s)")).forEach { token ->
            sb.append(token)
            onChunk(sb.toString())
            delay(14L)
        }
        val inTok = ContextCompressionEngine.estimateTokens(systemContext + userPrompt) +
            history.sumOf { ContextCompressionEngine.estimateTokens(it.content) }
        return AiStreamResult(
            fullText = reply,
            inputTokens = inTok,
            outputTokens = ContextCompressionEngine.estimateTokens(reply),
            isPlaceholderResponse = true
        )
    }

    private fun classifyHttpError(code: Int, gatewayName: String) {
        when {
            code == 429 -> throw GatewayFailoverException(FailoverReason.RATE_LIMIT_429, "$gatewayName trả về HTTP 429")
            code == 408 || code == 504 -> throw GatewayFailoverException(FailoverReason.TIMEOUT, "$gatewayName timeout (HTTP $code)")
            code in 500..599 -> throw GatewayFailoverException(FailoverReason.SERVER_5XX, "$gatewayName lỗi máy chủ (HTTP $code)")
            code == 401 || code == 403 -> throw IllegalStateException("$gatewayName không chấp nhận khóa API (HTTP $code). Hãy kiểm tra khóa và quyền truy cập.")
            code !in 200..299 -> throw IllegalStateException("$gatewayName không xử lý được yêu cầu (HTTP $code). Hãy kiểm tra model và cấu hình API.")
        }
    }

    private fun validateGatewayUrl(rawUrl: String, allowHttp: Boolean): okhttp3.HttpUrl {
        val url = rawUrl.trim().toHttpUrlOrNull()
            ?: throw IllegalArgumentException("URL gateway không hợp lệ.")
        require(url.username.isEmpty() && url.password.isEmpty()) {
            "URL gateway không được chứa thông tin đăng nhập."
        }
        require(url.scheme == "https" || (allowHttp && url.scheme == "http")) {
            "Gateway bên ngoài phải dùng HTTPS. HTTP chỉ được phép cho model chạy cục bộ."
        }
        return url
    }

    override suspend fun summarizeHistory(
        existingSummary: String,
        olderMessages: List<MessageEntity>,
        latestCodeBlocks: List<String>,
        maxTargetChars: Int
    ): String {
        val sb = StringBuilder()
        if (existingSummary.isNotBlank()) {
            sb.append(existingSummary.take(maxTargetChars / 3).trim()).append("\n")
        }
        sb.append("• **Ý chính đã trao đổi (${olderMessages.size} tin nhắn cũ):**\n")
        olderMessages.take(8).forEach { msg ->
            val who = if (msg.role == "user") "Người dùng hỏi" else "AI giải đáp"
            val snippet = msg.content
                .replace(Regex("```[\\s\\S]*?```"), "[đoạn mã]")
                .replace("\n", " ")
                .trim()
                .take(110)
            if (snippet.isNotBlank()) {
                sb.append("  - $who: $snippet\n")
            }
        }
        if (latestCodeBlocks.isNotEmpty()) {
            sb.append("\n• **Đoạn code mới nhất được giữ nguyên:**\n")
            sb.append(latestCodeBlocks.last().take((maxTargetChars / 2).coerceAtLeast(240)))
        }
        return sb.toString().trim().take(maxTargetChars)
    }
}

class GatewayOrchestrator(
    private val aiRepository: AiRepository,
    private val getGateways: suspend () -> List<GatewayEntity>,
    private val getGatewayLogsSince: suspend (gatewayId: String, sinceMs: Long) -> List<UsageLogEntity>,
    private val markGatewayCooldown: suspend (gatewayId: String, cooldownUntilMs: Long, reason: String) -> Unit,
    private val recordUsageLog: suspend (UsageLogEntity) -> Unit
) {
    suspend fun executeWithFailover(
        userId: String,
        conversationId: String,
        systemContext: String,
        history: List<ChatTurn>,
        userPrompt: String,
        preferredGatewayId: String? = null,
        onGatewaySelected: suspend (GatewayEntity, failoverNotice: String) -> Unit,
        onChunk: suspend (accumulatedText: String) -> Unit,
        onResetStream: suspend () -> Unit
    ): OrchestratorResult {
        val now = System.currentTimeMillis()
        val gateways = getGateways().sortedWith(
            compareBy<GatewayEntity> { if (it.id == preferredGatewayId) 0 else 1 }
                .thenBy { it.priority }
        )
        val dayStart = QuotaEngine.startOfTodayMs(now)

        // If NO real gateway has a key configured at all, gracefully use local preview helper
        val hasAnyConfiguredGateway = gateways.any { !it.requiresKey || it.hasConfiguredKey }
        if (!hasAnyConfiguredGateway) {
            val previewGw = GatewayEntity(
                id = "preview_guide",
                name = "Chưa gắn API Key",
                providerType = "PREVIEW",
                modelId = "local-preview",
                priority = 99,
                enabled = true,
                requiresKey = false,
                hasConfiguredKey = true,
                contextWindowTokens = 16_000
            )
            onResetStream()
            onGatewaySelected(previewGw, "")
            val previewResult = aiRepository.streamFromGateway(
                gateway = previewGw,
                systemContext = systemContext,
                history = history,
                userPrompt = userPrompt,
                onChunk = onChunk
            )
            return OrchestratorResult.Success(
                text = previewResult.fullText,
                gateway = previewGw,
                inputTokens = previewResult.inputTokens,
                outputTokens = previewResult.outputTokens,
                failoverNotice = "",
                isPlaceholderResponse = true
            )
        }

        var earliestRetryAt = Long.MAX_VALUE
        val failureNotes = mutableListOf<String>()

        for (gateway in gateways) {
            val gwLogs = getGatewayLogsSince(gateway.id, dayStart)
            val status = QuotaEngine.computeGatewayStatus(gateway, gwLogs, now)

            if (!status.isAvailableNow) {
                if (status.nextAvailableAtMs < earliestRetryAt) {
                    earliestRetryAt = status.nextAvailableAtMs
                }
                failureNotes.add("${gateway.name}: ${status.unavailableReason}")
                continue
            }

            val failoverNotice = if (failureNotes.isNotEmpty()) {
                "Đã tự động chuyển cổng sang ${gateway.name} (${gateway.modelId}) sau khi gặp sự cố: ${failureNotes.last()}"
            } else {
                ""
            }

            onResetStream()
            onGatewaySelected(gateway, failoverNotice)

            try {
                val timeoutMs = if (gateway.priority <= 1) 30_000L else 40_000L
                val result = withTimeout(timeoutMs) {
                    aiRepository.streamFromGateway(
                        gateway = gateway,
                        systemContext = systemContext,
                        history = history,
                        userPrompt = userPrompt,
                        onChunk = onChunk
                    )
                }

                val costUsd = QuotaEngine.calculateCostUsd(gateway, result.inputTokens, result.outputTokens)
                recordUsageLog(
                    UsageLogEntity(
                        id = UUID.randomUUID().toString(),
                        userId = userId,
                        conversationId = conversationId,
                        gatewayId = gateway.id,
                        gatewayName = gateway.name,
                        modelName = gateway.modelId,
                        inputTokens = result.inputTokens,
                        outputTokens = result.outputTokens,
                        estimatedCostUsd = costUsd,
                        status = "SUCCESS",
                        createdAt = System.currentTimeMillis()
                    )
                )

                return OrchestratorResult.Success(
                    text = result.fullText,
                    gateway = gateway,
                    inputTokens = result.inputTokens,
                    outputTokens = result.outputTokens,
                    failoverNotice = failoverNotice,
                    isPlaceholderResponse = result.isPlaceholderResponse
                )
            } catch (e: TimeoutCancellationException) {
                val retryAt = System.currentTimeMillis() + FailoverReason.TIMEOUT.cooldownMs
                earliestRetryAt = minOf(earliestRetryAt, retryAt)
                markGatewayCooldown(gateway.id, retryAt, FailoverReason.TIMEOUT.labelVi)
                failureNotes.add("${gateway.name} (${FailoverReason.TIMEOUT.labelVi})")
                logFailoverAttempt(userId, conversationId, gateway)
            } catch (e: CancellationException) {
                throw e
            } catch (e: GatewayFailoverException) {
                val retryAt = System.currentTimeMillis() + e.reason.cooldownMs
                earliestRetryAt = minOf(earliestRetryAt, retryAt)
                markGatewayCooldown(gateway.id, retryAt, e.reason.labelVi)
                failureNotes.add("${gateway.name} (${e.reason.labelVi})")
                logFailoverAttempt(userId, conversationId, gateway)
            } catch (e: Exception) {
                val retryAt = System.currentTimeMillis() + FailoverReason.SERVER_5XX.cooldownMs
                earliestRetryAt = minOf(earliestRetryAt, retryAt)
                markGatewayCooldown(gateway.id, retryAt, e.localizedMessage ?: "Lỗi kết nối")
                failureNotes.add("${gateway.name} (${e.localizedMessage ?: "Lỗi kết nối"})")
                logFailoverAttempt(userId, conversationId, gateway)
            }
        }

        val effectiveRetry = if (earliestRetryAt == Long.MAX_VALUE) {
            System.currentTimeMillis() + 60_000L
        } else {
            earliestRetryAt
        }

        val summaryText = if (failureNotes.isEmpty()) {
            "Hiện không có cổng API nào được bật. Hãy chạm nút Gắn API để nhập key."
        } else {
            "Tất cả cổng API đã hết hạn mức hoặc tạm gián đoạn (${failureNotes.joinToString("; ")}). " +
                "Vui lòng thử lại lúc ${QuotaEngine.formatTime(effectiveRetry)}."
        }

        return OrchestratorResult.AllGatewaysExhausted(
            earliestRetryAtMs = effectiveRetry,
            details = summaryText
        )
    }

    private suspend fun logFailoverAttempt(
        userId: String,
        conversationId: String,
        gateway: GatewayEntity
    ) {
        recordUsageLog(
            UsageLogEntity(
                id = UUID.randomUUID().toString(),
                userId = userId,
                conversationId = conversationId,
                gatewayId = gateway.id,
                gatewayName = gateway.name,
                modelName = gateway.modelId,
                inputTokens = 0,
                outputTokens = 0,
                estimatedCostUsd = 0.0,
                status = "FAILOVER",
                createdAt = System.currentTimeMillis()
            )
        )
    }
}
