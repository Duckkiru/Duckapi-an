package com.example.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppRepository
import com.example.data.local.AppSettings
import com.example.data.local.ConversationEntity
import com.example.data.local.GatewayEntity
import com.example.data.local.MessageEntity
import com.example.data.local.UserAccountEntity
import com.example.domain.CompressionOutcome
import com.example.domain.ContextCompressionEngine
import com.example.domain.ContextUsageMetrics
import com.example.domain.GatewayQuotaStatus
import com.example.domain.OrchestratorResult
import com.example.domain.QuotaEngine
import com.example.domain.QuotaSnapshot
import com.example.domain.TtsManager
import com.example.domain.TtsUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

data class ChatUiState(
    val user: UserAccountEntity? = null,
    val settings: AppSettings = AppSettings(),
    val conversations: List<ConversationEntity> = emptyList(),
    val activeConversation: ConversationEntity? = null,
    val messages: List<MessageEntity> = emptyList(),
    val gateways: List<GatewayEntity> = emptyList(),
    val gatewayStatuses: List<GatewayQuotaStatus> = emptyList(),
    val quota: QuotaSnapshot? = null,
    val contextMetrics: ContextUsageMetrics = ContextUsageMetrics(0, 4_000, 0f, 0, false),
    val isStreaming: Boolean = false,
    val streamingText: String = "",
    val streamingModelName: String = "",
    val streamingGatewayName: String = "",
    val streamingFailoverNotice: String = "",
    val compressionBanner: String? = null,
    val errorBanner: String? = null,
    val ttsState: TtsUiState = TtsUiState()
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val userId: String,
    private val repository: AppRepository,
    private val ttsManager: TtsManager
) : ViewModel() {

    private val activeConversationId = MutableStateFlow<String?>(null)
    private val isStreaming = MutableStateFlow(false)
    private val streamingText = MutableStateFlow("")
    private val streamingModelName = MutableStateFlow("")
    private val streamingGatewayName = MutableStateFlow("")
    private val streamingFailoverNotice = MutableStateFlow("")
    private val compressionBanner = MutableStateFlow<String?>(null)
    private val errorBanner = MutableStateFlow<String?>(null)

    private var activeGenerationJob: Job? = null

    private val activeConversationFlow = activeConversationId.flatMapLatest { convId ->
        if (convId == null) flowOf(null) else repository.observeConversation(convId, userId)
    }

    private val activeMessagesFlow = activeConversationId.flatMapLatest { convId ->
        if (convId == null) flowOf(emptyList()) else repository.observeMessages(convId, userId)
    }

    private data class StreamingState(
        val streaming: Boolean,
        val text: String,
        val model: String,
        val gateway: String,
        val failover: String
    )

    private data class BannersState(
        val compression: String?,
        val error: String?,
        val tts: TtsUiState
    )

    private val streamingFlow = combine(
        isStreaming,
        streamingText,
        streamingModelName,
        streamingGatewayName,
        streamingFailoverNotice
    ) { streaming, text, model, gw, failover ->
        StreamingState(streaming, text, model, gw, failover)
    }

    private val bannersFlow = combine(
        compressionBanner,
        errorBanner,
        ttsManager.state
    ) { comp, err, tts ->
        BannersState(comp, err, tts)
    }

    private val coreDataFlow = combine(
        repository.observeUser(userId),
        repository.settingsFlow,
        repository.observeConversations(userId),
        repository.observeGateways(),
        repository.observeUserUsageLogs(userId)
    ) { user, settings, conversations, gateways, userLogs ->
        val now = System.currentTimeMillis()
        val hasReadyGateway = gateways.any { it.enabled && (!it.requiresKey || it.hasConfiguredKey) }
        val quota = user?.takeIf { hasReadyGateway }?.let { QuotaEngine.computeUserQuota(it, userLogs, now) }
        val gwStatuses = gateways.map { gw ->
            val gwLogs = userLogs.filter { it.gatewayId == gw.id }
            QuotaEngine.computeGatewayStatus(gw, gwLogs, now)
        }
        CoreTuple(user, settings, conversations, gateways, gwStatuses, quota)
    }

    private data class CoreTuple(
        val user: UserAccountEntity?,
        val settings: AppSettings,
        val conversations: List<ConversationEntity>,
        val gateways: List<GatewayEntity>,
        val gwStatuses: List<GatewayQuotaStatus>,
        val quota: QuotaSnapshot?
    )

    val uiState: StateFlow<ChatUiState> = combine(
        coreDataFlow,
        activeConversationFlow,
        activeMessagesFlow,
        streamingFlow,
        bannersFlow
    ) { core, activeConv, messages, stream, banners ->
        val primaryWindow = core.gateways
            .firstOrNull { it.enabled && (!it.requiresKey || it.hasConfiguredKey) }
            ?.contextWindowTokens ?: 4_000
        val contextMetrics = if (activeConv != null) {
            ContextCompressionEngine.measureContextUsage(activeConv, messages, primaryWindow)
        } else {
            ContextUsageMetrics(0, primaryWindow, 0f, 0, false)
        }

        ChatUiState(
            user = core.user,
            settings = core.settings,
            conversations = core.conversations,
            activeConversation = activeConv,
            messages = messages,
            gateways = core.gateways,
            gatewayStatuses = core.gwStatuses,
            quota = core.quota,
            contextMetrics = contextMetrics,
            isStreaming = stream.streaming,
            streamingText = stream.text,
            streamingModelName = stream.model,
            streamingGatewayName = stream.gateway,
            streamingFailoverNotice = stream.failover,
            compressionBanner = banners.compression,
            errorBanner = banners.error,
            ttsState = banners.tts
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChatUiState()
    )

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
        }
    }

    fun startNewConversation() {
        stopGeneration()
        ttsManager.stop()
        activeConversationId.value = null
        compressionBanner.value = null
        errorBanner.value = null
    }

    fun selectConversation(conversationId: String) {
        stopGeneration()
        ttsManager.stop()
        activeConversationId.value = conversationId
        compressionBanner.value = null
        errorBanner.value = null
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            repository.setConversationPinned(conversationId, false)
            repository.setConversationArchived(conversationId, false)
            if (activeConversationId.value == conversationId) {
                activeConversationId.value = null
            }
            repository.deleteConversation(conversationId, userId)
        }
    }

    fun toggleConversationPinned(conversationId: String, pinned: Boolean) {
        viewModelScope.launch { repository.setConversationPinned(conversationId, pinned) }
    }

    fun setConversationArchived(conversationId: String, archived: Boolean) {
        viewModelScope.launch {
            repository.setConversationArchived(conversationId, archived)
            if (archived && activeConversationId.value == conversationId) activeConversationId.value = null
        }
    }

    fun renameConversation(conversationId: String, title: String) {
        val current = uiState.value.conversations.firstOrNull { it.id == conversationId } ?: return
        val cleanTitle = title.trim().take(100)
        if (cleanTitle.isEmpty()) return
        viewModelScope.launch { repository.updateConversation(current.copy(title = cleanTitle)) }
    }

    fun togglePin(message: MessageEntity) {
        viewModelScope.launch {
            repository.togglePinMessage(message.id, userId, !message.pinned)
        }
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun toggleAutoSpeakTts(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoSpeakTts(enabled) }
    }

    fun speakMessage(message: MessageEntity) {
        ttsManager.speak(message.id, message.content, uiState.value.settings.ttsSpeed)
    }

    fun stopSpeaking() {
        ttsManager.stop()
    }

    fun dismissError() {
        errorBanner.value = null
    }

    fun showError(message: String) {
        errorBanner.value = message
    }

    fun dismissCompressionBanner() {
        compressionBanner.value = null
    }

    fun saveProviderApiKey(providerType: String, apiKey: String) {
        viewModelScope.launch {
            val res = repository.saveProviderApiKey(providerType, apiKey)
            res.fold(
                onSuccess = {
                    compressionBanner.value = if (apiKey.isBlank()) {
                        "Đã xóa API key $providerType và tự tắt cổng tương ứng."
                    } else {
                        "Đã lưu API key $providerType và bật cổng sẵn sàng trò chuyện!"
                    }
                },
                onFailure = { errorBanner.value = it.localizedMessage ?: "Không thể lưu API key." }
            )
        }
    }

    fun addCustomGatewayWithKey(
        name: String,
        providerType: String,
        modelId: String,
        baseUrl: String,
        apiKey: String
    ) {
        viewModelScope.launch {
            val nextPriority = (uiState.value.gateways.maxOfOrNull { it.priority } ?: 0) + 1
            val spec = com.example.domain.ProviderCatalog.specFor(providerType)
            val gw = GatewayEntity(
                id = "custom_${UUID.randomUUID().toString().take(8)}",
                name = name,
                providerType = providerType,
                modelId = modelId,
                baseUrl = baseUrl,
                priority = nextPriority,
                enabled = true,
                requiresKey = providerType.uppercase() != "LOCAL",
                hasConfiguredKey = providerType.uppercase() == "LOCAL" || apiKey.isNotBlank(),
                contextWindowTokens = 32_000,
                rpmLimit = 20,
                rpdLimit = 400,
                inputCostPer1M = spec.defaultInCost,
                outputCostPer1M = spec.defaultOutCost
            )
            val res = repository.saveGatewayWithCustomKey(gw, apiKey)
            res.fold(
                onSuccess = { compressionBanner.value = "Đã thêm và bật cổng $name ($modelId)." },
                onFailure = { errorBanner.value = it.localizedMessage ?: "Không thể thêm cổng." }
            )
        }
    }

    fun stopGeneration() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        isStreaming.value = false
    }

    fun selectGateway(gatewayId: String) {
        val gateway = uiState.value.gateways.firstOrNull {
            it.id == gatewayId && it.enabled && (!it.requiresKey || it.hasConfiguredKey)
        } ?: return
        viewModelScope.launch {
            val conversation = uiState.value.activeConversation ?: repository.createConversation(
                userId = userId,
                title = "Cuộc trò chuyện mới"
            ).also { activeConversationId.value = it.id }
            repository.updateConversation(conversation.copy(activeGatewayId = gateway.id))
        }
    }

    fun sendMessage(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty() || isStreaming.value) return

        errorBanner.value = null
        val snapshot = uiState.value

        val hasReadyGateway = snapshot.gateways.any { it.enabled && (!it.requiresKey || it.hasConfiguredKey) }
        if (!hasReadyGateway) {
            errorBanner.value = "Chưa kết nối dịch vụ AI. Mở mục API để thêm khóa và chọn dịch vụ trước khi gửi tin nhắn."
            return
        }

        // GĐ2: Pre-check user quota before calling any gateway
        val quota = snapshot.quota
        if (quota != null && !quota.canSendRequest) {
            errorBanner.value = quota.limitRejectionReason()
            return
        }

        activeGenerationJob = viewModelScope.launch {
            try {
                // Ensure conversation exists
                val currentConv = snapshot.activeConversation ?: repository.createConversation(
                    userId = userId,
                    title = prompt.replace("\n", " ").take(42).ifBlank { "Cuộc trò chuyện mới" }
                ).also {
                    activeConversationId.value = it.id
                }

                // Update default title on first user prompt
                val convWithTitle = if (currentConv.title == "Cuộc trò chuyện mới" && snapshot.messages.isEmpty()) {
                    currentConv.copy(title = prompt.replace("\n", " ").take(42)).also {
                        repository.updateConversation(it)
                    }
                } else {
                    currentConv
                }

                // Save original user message (NEVER deleted by compression)
                val userMsg = MessageEntity(
                    id = UUID.randomUUID().toString(),
                    conversationId = convWithTitle.id,
                    userId = userId,
                    role = "user",
                    content = prompt,
                    inputTokens = ContextCompressionEngine.estimateTokens(prompt),
                    createdAt = System.currentTimeMillis()
                )
                repository.insertMessage(userMsg)

                // Build active prompt window (summary + recent 4 + pinned + post-cutoff messages)
                val allMessages = repository.getMessagesSnapshot(convWithTitle.id, userId)
                val historyWithoutLatest = allMessages.dropLast(1)
                val promptWindow = ContextCompressionEngine.buildActivePromptWindow(
                    conversation = convWithTitle,
                    allMessages = historyWithoutLatest
                )

                isStreaming.value = true
                streamingText.value = ""
                streamingModelName.value = ""
                streamingGatewayName.value = ""
                streamingFailoverNotice.value = ""

                // GĐ3: Execute via GatewayOrchestrator with priority failover
                val result = repository.orchestrator.executeWithFailover(
                    userId = userId,
                    conversationId = convWithTitle.id,
                    systemContext = promptWindow.systemContext,
                    history = promptWindow.promptMessages,
                    userPrompt = prompt,
                    preferredGatewayId = convWithTitle.activeGatewayId,
                    onGatewaySelected = { gateway, failoverNotice ->
                        streamingModelName.value = gateway.modelId
                        streamingGatewayName.value = gateway.name
                        streamingFailoverNotice.value = failoverNotice
                    },
                    onChunk = { accumulated ->
                        streamingText.value = accumulated
                    },
                    onResetStream = {
                        streamingText.value = ""
                    }
                )

                isStreaming.value = false

                when (result) {
                    is OrchestratorResult.Success -> {
                        val assistantMsg = MessageEntity(
                            id = UUID.randomUUID().toString(),
                            conversationId = convWithTitle.id,
                            userId = userId,
                            role = "assistant",
                            content = result.text,
                            modelName = result.gateway.modelId,
                            gatewayName = result.gateway.name,
                            inputTokens = result.inputTokens,
                            outputTokens = result.outputTokens,
                            failoverNotice = result.failoverNotice,
                            isPlaceholderResponse = result.isPlaceholderResponse,
                            createdAt = System.currentTimeMillis()
                        )
                        repository.insertMessage(assistantMsg)

                        val updatedMessages = repository.getMessagesSnapshot(convWithTitle.id, userId)
                        val metrics = ContextCompressionEngine.measureContextUsage(
                            convWithTitle,
                            updatedMessages,
                            result.gateway.contextWindowTokens
                        )
                        val refreshedConv = convWithTitle.copy(
                            activeGatewayId = result.gateway.id,
                            estimatedContextTokens = metrics.usedTokens
                        )
                        repository.updateConversation(refreshedConv)

                        // Auto-speak if toggled on
                        if (uiState.value.settings.autoSpeakTts) {
                            ttsManager.speak(assistantMsg.id, assistantMsg.content, uiState.value.settings.ttsSpeed)
                        }

                        // GĐ4: Automatic compression check at >= 70% context
                        if (metrics.shouldCompress) {
                            runCompressionInternal(refreshedConv, result.gateway.contextWindowTokens, force = false)
                        }
                    }

                    is OrchestratorResult.AllGatewaysExhausted -> {
                        errorBanner.value = result.details
                    }
                }
            } catch (e: CancellationException) {
                isStreaming.value = false
                throw e
            } catch (e: Exception) {
                isStreaming.value = false
                errorBanner.value = e.localizedMessage ?: "Đã xảy ra lỗi khi gửi tin nhắn."
            } finally {
                streamingText.value = ""
                streamingFailoverNotice.value = ""
            }
        }
    }

    fun triggerManualCompression() {
        val conv = uiState.value.activeConversation ?: return
        val maxWindow = uiState.value.contextMetrics.maxTokens
        viewModelScope.launch {
            runCompressionInternal(conv, maxWindow, force = true)
        }
    }

    private suspend fun runCompressionInternal(
        conversation: ConversationEntity,
        contextWindowTokens: Int,
        force: Boolean
    ) {
        val allMessages = repository.getMessagesSnapshot(conversation.id, userId)
        if (allMessages.size <= 2) {
            if (force) {
                compressionBanner.value = "Cuộc trò chuyện còn ngắn (≤2 tin), chưa cần nén ngữ cảnh."
            }
            return
        }

        val outcome = ContextCompressionEngine.evaluateAndCompress(
            conversation = conversation,
            allMessages = allMessages,
            contextWindowTokens = contextWindowTokens,
            forceCompress = force,
            summarizer = { existing, older, latestCode, maxChars ->
                repository.aiRepository.summarizeHistory(existing, older, latestCode, maxChars)
            }
        )

        when (outcome) {
            CompressionOutcome.NotNeeded -> Unit

            is CompressionOutcome.Compressed -> {
                val updated = conversation.copy(
                    contextSummary = outcome.newSummary,
                    compressedUpToTimestamp = outcome.compressedUpToTimestamp,
                    estimatedContextTokens = outcome.compressedTokens,
                    compressionCount = conversation.compressionCount + 1
                )
                repository.updateConversation(updated)
                val pctAfter = ((outcome.compressedTokens.toFloat() / contextWindowTokens) * 100).toInt()
                compressionBanner.value =
                    "Đã nén ngữ cảnh còn ~$pctAfter% (≤30% mục tiêu) • Giữ nguyên ${outcome.preservedRecentCount} tin cuối, " +
                    "${outcome.preservedPinnedCount} tin ghim & ${outcome.preservedCodeCount} khối code mới nhất. Tin gốc vẫn nguyên vẹn."
            }

            is CompressionOutcome.RolloverToNewChat -> {
                // Create linked new conversation with handoff summary & latest code; NEVER delete old chat
                val newConv = repository.createConversation(
                    userId = userId,
                    title = "${conversation.title.take(28)} (Tiếp nối)",
                    contextSummary = outcome.handoffSummary,
                    parentConversationId = conversation.id
                )
                val handoffContent = buildString {
                    append("### Ngữ cảnh kế thừa từ cuộc trò chuyện trước\n\n")
                    append(outcome.handoffSummary)
                    if (outcome.pinnedExcerpts.isNotEmpty()) {
                        append("\n\n**Tin nhắn đã ghim:**\n")
                        outcome.pinnedExcerpts.forEach { append("$it\n") }
                    }
                    if (outcome.latestCodeSnippets.isNotEmpty()) {
                        append("\n**Đoạn mã nguồn mới nhất:**\n")
                        outcome.latestCodeSnippets.forEach { append("$it\n\n") }
                    }
                }.trim()

                repository.insertMessage(
                    MessageEntity(
                        id = UUID.randomUUID().toString(),
                        conversationId = newConv.id,
                        userId = userId,
                        role = "system",
                        content = handoffContent,
                        modelName = "Context Rollover",
                        gatewayName = "Tóm tắt cuộc trò chuyện",
                        pinned = true,
                        createdAt = System.currentTimeMillis()
                    )
                )
                activeConversationId.value = newConv.id
                compressionBanner.value = outcome.reason
            }
        }
    }

    companion object {
        fun factory(
            userId: String,
            repository: AppRepository,
            ttsManager: TtsManager
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ChatViewModel(userId, repository, ttsManager) as T
            }
        }
    }
}
