package com.example.data

import com.example.data.local.AppSettings
import com.example.data.local.ConversationEntity
import com.example.data.local.GatewayEntity
import com.example.data.local.MessageEntity
import com.example.data.local.SecretsProvider
import com.example.data.local.SessionPreferences
import com.example.data.local.UsageLogEntity
import com.example.data.local.UserAccountEntity
import com.example.data.local.VietChatDatabase
import com.example.domain.AiRepository
import com.example.domain.GatewayOrchestrator
import com.example.domain.MultiProviderAiRepository
import com.example.domain.ProviderCatalog
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class AppRepository(
    private val database: VietChatDatabase,
    private val preferences: SessionPreferences,
    customAiRepository: AiRepository? = null
) {
    companion object {
        const val DIRECT_GUEST_USER_ID = "local_direct_guest"
        const val ADMIN_USER_ID = "user_admin_minhtann"
        const val ADMIN_EMAIL = "minhtann096@gmail.com"
        const val STANDARD_USER_ID = "user_member_lananh"
        const val STANDARD_EMAIL = "lananh.user@vietchat.vn"
    }

    private val userDao = database.userAccountDao()
    private val conversationDao = database.conversationDao()
    private val messageDao = database.messageDao()
    private val gatewayDao = database.gatewayDao()
    private val usageLogDao = database.usageLogDao()

    val aiRepository: AiRepository = customAiRepository ?: MultiProviderAiRepository(
        resolveApiKey = { gateway -> resolveKeyForGateway(gateway) }
    )

    val settingsFlow: Flow<AppSettings> = preferences.settingsFlow

    val orchestrator: GatewayOrchestrator = GatewayOrchestrator(
        aiRepository = aiRepository,
        getGateways = { gatewayDao.getGatewaysSnapshot() },
        getGatewayLogsSince = { gwId, since -> usageLogDao.getGatewayLogsSince(gwId, since) },
        markGatewayCooldown = { gwId, until, reason -> gatewayDao.setCooldown(gwId, until, reason) },
        recordUsageLog = { log -> usageLogDao.insertLog(log) }
    )

    suspend fun resolveKeyForGateway(gateway: GatewayEntity): String {
        val userKeys = preferences.getAllApiKeysSnapshot()
        // 1. Check per-gateway specific key first
        userKeys[gateway.id]?.takeIf { it.isNotBlank() }?.let { return it }
        // 2. Check provider-level key (e.g. GOOGLE, OPENAI, CLAUDE, DEEPSEEK, GROQ, OPENROUTER)
        val normalizedProvider = if (gateway.providerType.equals("GEMINI", true)) "GOOGLE" else gateway.providerType.uppercase()
        userKeys[normalizedProvider]?.takeIf { it.isNotBlank() }?.let { return it }
        // 3. Fallback to Secrets (BuildConfig) if configured
        return SecretsProvider.secretKeyForProvider(normalizedProvider)
    }

    suspend fun ensureSeeded() {
        // Ensure No-Login Direct User + Admin + Standard Member exist
        if (userDao.getUserById(DIRECT_GUEST_USER_ID) == null) {
            userDao.upsertUser(
                UserAccountEntity(
                    userId = DIRECT_GUEST_USER_ID,
                    email = "Không cần đăng nhập • API Key cá nhân",
                    displayName = "Chế độ Gắn API",
                    isAdmin = false,
                    rpmLimit = 30,
                    rpdLimit = 500,
                    dailyTokenLimit = 500_000
                )
            )
        }
        if (userDao.getUserById(ADMIN_USER_ID) == null) {
            userDao.upsertUser(
                UserAccountEntity(
                    userId = ADMIN_USER_ID,
                    email = ADMIN_EMAIL,
                    displayName = "Minh Tân (Admin)",
                    isAdmin = true,
                    rpmLimit = 20,
                    rpdLimit = 200,
                    dailyTokenLimit = 300_000
                )
            )
        }
        if (userDao.getUserById(STANDARD_USER_ID) == null) {
            userDao.upsertUser(
                UserAccountEntity(
                    userId = STANDARD_USER_ID,
                    email = STANDARD_EMAIL,
                    displayName = "Lan Anh (Thành viên)",
                    isAdmin = false,
                    rpmLimit = 8,
                    rpdLimit = 60,
                    dailyTokenLimit = 80_000
                )
            )
        }

        // These local demo identities are not authenticated accounts and must never carry admin rights.
        userDao.getUserById(DIRECT_GUEST_USER_ID)?.let {
            if (it.isAdmin) userDao.upsertUser(it.copy(isAdmin = false))
        }
        userDao.getUserById(ADMIN_USER_ID)?.let {
            if (it.isAdmin) userDao.upsertUser(it.copy(isAdmin = false))
        }

        val userKeys = preferences.getAllApiKeysSnapshot()

        if (gatewayDao.countGateways() == 0) {
            val defaults = listOf(
                GatewayEntity(
                    id = "google_gemini_flash",
                    name = "Google Gemini 2.5 Flash",
                    providerType = "GOOGLE",
                    modelId = "gemini-2.5-flash",
                    baseUrl = ProviderCatalog.specFor("GOOGLE").defaultBaseUrl,
                    priority = 1,
                    enabled = false,
                    requiresKey = true,
                    hasConfiguredKey = false,
                    contextWindowTokens = 32_000,
                    rpmLimit = 15,
                    rpdLimit = 500,
                    inputCostPer1M = 0.15,
                    outputCostPer1M = 0.60
                ),
                GatewayEntity(
                    id = "google_gemini_lite",
                    name = "Google Gemini 2.5 Flash-Lite",
                    providerType = "GOOGLE",
                    modelId = "gemini-2.5-flash-lite",
                    baseUrl = ProviderCatalog.specFor("GOOGLE").defaultBaseUrl,
                    priority = 2,
                    enabled = false,
                    requiresKey = true,
                    hasConfiguredKey = false,
                    contextWindowTokens = 32_000,
                    rpmLimit = 30,
                    rpdLimit = 1_000,
                    inputCostPer1M = 0.075,
                    outputCostPer1M = 0.30
                ),
                GatewayEntity(
                    id = "openai_gpt4o_mini",
                    name = "OpenAI GPT-4o Mini",
                    providerType = "OPENAI",
                    modelId = "gpt-4o-mini",
                    baseUrl = ProviderCatalog.specFor("OPENAI").defaultBaseUrl,
                    priority = 3,
                    enabled = false,
                    requiresKey = true,
                    hasConfiguredKey = false,
                    contextWindowTokens = 32_000,
                    rpmLimit = 15,
                    rpdLimit = 300,
                    inputCostPer1M = 0.15,
                    outputCostPer1M = 0.60
                ),
                GatewayEntity(
                    id = "claude_sonnet",
                    name = "Claude 3.5 Sonnet",
                    providerType = "CLAUDE",
                    modelId = "claude-3-5-sonnet-latest",
                    baseUrl = ProviderCatalog.specFor("CLAUDE").defaultBaseUrl,
                    priority = 4,
                    enabled = false,
                    requiresKey = true,
                    hasConfiguredKey = false,
                    contextWindowTokens = 32_000,
                    rpmLimit = 12,
                    rpdLimit = 200,
                    inputCostPer1M = 3.00,
                    outputCostPer1M = 15.00
                ),
                GatewayEntity(
                    id = "deepseek_chat",
                    name = "DeepSeek Chat",
                    providerType = "DEEPSEEK",
                    modelId = "deepseek-chat",
                    baseUrl = ProviderCatalog.specFor("DEEPSEEK").defaultBaseUrl,
                    priority = 5,
                    enabled = false,
                    requiresKey = true,
                    hasConfiguredKey = false,
                    contextWindowTokens = 32_000,
                    rpmLimit = 20,
                    rpdLimit = 400,
                    inputCostPer1M = 0.27,
                    outputCostPer1M = 1.10
                ),
                GatewayEntity(
                    id = "groq_llama",
                    name = "Groq Llama 3.3 70B",
                    providerType = "GROQ",
                    modelId = "llama-3.3-70b-versatile",
                    baseUrl = ProviderCatalog.specFor("GROQ").defaultBaseUrl,
                    priority = 6,
                    enabled = false,
                    requiresKey = true,
                    hasConfiguredKey = false,
                    contextWindowTokens = 16_000,
                    rpmLimit = 30,
                    rpdLimit = 500,
                    inputCostPer1M = 0.59,
                    outputCostPer1M = 0.79
                ),
                GatewayEntity(
                    id = "openrouter_default",
                    name = "OpenRouter",
                    providerType = "OPENROUTER",
                    modelId = "google/gemini-2.5-flash",
                    baseUrl = ProviderCatalog.specFor("OPENROUTER").defaultBaseUrl,
                    priority = 7,
                    enabled = false,
                    requiresKey = true,
                    hasConfiguredKey = false,
                    contextWindowTokens = 32_000,
                    rpmLimit = 20,
                    rpdLimit = 400,
                    inputCostPer1M = 0.15,
                    outputCostPer1M = 0.60
                )
            )
            gatewayDao.upsertGateways(
                defaults.map { gw ->
                    val hasKey = hasKeyFromMapOrSecrets(gw, userKeys)
                    gw.copy(hasConfiguredKey = hasKey, enabled = hasKey)
                }
            )
        } else {
            syncGatewayKeyStatuses(userKeys)
        }
    }

    private fun hasKeyFromMapOrSecrets(gw: GatewayEntity, userKeys: Map<String, String>): Boolean {
        if (!gw.requiresKey) return true
        val provider = if (gw.providerType.equals("GEMINI", true)) "GOOGLE" else gw.providerType.uppercase()
        return !userKeys[gw.id].isNullOrBlank() ||
            !userKeys[provider].isNullOrBlank() ||
            SecretsProvider.hasKeyForProvider(provider)
    }

    private suspend fun syncGatewayKeyStatuses(userKeys: Map<String, String>) {
        val existing = gatewayDao.getGatewaysSnapshot()
        existing.forEach { gw ->
            val configured = hasKeyFromMapOrSecrets(gw, userKeys)
            if (gw.hasConfiguredKey != configured || (gw.requiresKey && !configured && gw.enabled)) {
                gatewayDao.upsertGateway(
                    gw.copy(
                        hasConfiguredKey = configured,
                        enabled = if (gw.requiresKey && !configured) false else gw.enabled
                    )
                )
            }
        }
    }

    // --- Direct API Key Assignment (No Login Required!) ---
    suspend fun saveProviderApiKey(
        providerType: String,
        apiKey: String
    ): Result<Unit> = runCatching {
        val normalized = if (providerType.equals("GEMINI", true)) "GOOGLE" else providerType.uppercase()
        val trimmed = apiKey.trim()
        preferences.saveApiKey(normalized, trimmed)

        val updatedKeys = preferences.getAllApiKeysSnapshot()
        val gateways = gatewayDao.getGatewaysSnapshot()
        val matching = gateways.filter {
            val p = if (it.providerType.equals("GEMINI", true)) "GOOGLE" else it.providerType.uppercase()
            p == normalized
        }

        if (matching.isEmpty() && trimmed.isNotEmpty()) {
            // Auto-create a gateway for this provider (e.g., xAI, Mistral, Custom)
            val spec = ProviderCatalog.specFor(normalized)
            val nextPriority = (gateways.maxOfOrNull { it.priority } ?: 0) + 1
            gatewayDao.upsertGateway(
                GatewayEntity(
                    id = "${normalized.lowercase()}_${UUID.randomUUID().toString().take(6)}",
                    name = spec.displayName,
                    providerType = normalized,
                    modelId = spec.defaultModel,
                    baseUrl = spec.defaultBaseUrl,
                    priority = nextPriority,
                    enabled = true,
                    requiresKey = true,
                    hasConfiguredKey = true,
                    contextWindowTokens = 32_000,
                    rpmLimit = 20,
                    rpdLimit = 400,
                    inputCostPer1M = spec.defaultInCost,
                    outputCostPer1M = spec.defaultOutCost
                )
            )
        } else {
            matching.forEach { gw ->
                val hasKey = hasKeyFromMapOrSecrets(gw, updatedKeys)
                gatewayDao.upsertGateway(
                    gw.copy(
                        hasConfiguredKey = hasKey,
                        enabled = hasKey,
                        cooldownUntilMs = 0L,
                        lastError = ""
                    )
                )
            }
        }
    }

    suspend fun saveGatewayWithCustomKey(
        gateway: GatewayEntity,
        apiKey: String?
    ): Result<Unit> = runCatching {
        if (apiKey != null) {
            preferences.saveApiKey(gateway.id, apiKey.trim())
        }
        val keys = preferences.getAllApiKeysSnapshot()
        val configured = hasKeyFromMapOrSecrets(gateway, keys)
        gatewayDao.upsertGateway(
            gateway.copy(
                hasConfiguredKey = configured,
                enabled = if (gateway.requiresKey && !configured) false else true,
                cooldownUntilMs = 0L,
                lastError = ""
            )
        )
    }

    // --- Auth & Session ---
    suspend fun enterDirectNoLoginMode() {
        ensureSeeded()
    }

    suspend fun signInAs() {
        ensureSeeded()
    }

    fun signOut() {
        // No-op
    }

    suspend fun setThemeMode(mode: String) = preferences.setThemeMode(mode)
    suspend fun setDarkMode(enabled: Boolean) = preferences.setDarkMode(enabled)
    suspend fun setAutoSpeakTts(enabled: Boolean) = preferences.setAutoSpeakTts(enabled)
    suspend fun setTtsSpeed(speed: Float) = preferences.setTtsSpeed(speed)
    suspend fun setConversationPinned(id: String, pinned: Boolean) = preferences.setConversationPinned(id, pinned)
    suspend fun setConversationArchived(id: String, archived: Boolean) = preferences.setConversationArchived(id, archived)

    fun observeUser(userId: String): Flow<UserAccountEntity?> = userDao.observeUser(userId)

    // --- User-Scoped Conversations & Messages ---
    fun observeConversations(userId: String): Flow<List<ConversationEntity>> =
        conversationDao.observeConversationsForUser(userId)

    fun observeConversation(conversationId: String, userId: String): Flow<ConversationEntity?> =
        conversationDao.observeConversation(conversationId, userId)

    fun observeMessages(conversationId: String, userId: String): Flow<List<MessageEntity>> =
        messageDao.observeMessages(conversationId, userId)

    fun observeUserUsageLogs(userId: String): Flow<List<UsageLogEntity>> =
        usageLogDao.observeUserLogs(userId)

    fun observeGateways(): Flow<List<GatewayEntity>> = gatewayDao.observeGateways()

    suspend fun getMessagesSnapshot(conversationId: String, userId: String): List<MessageEntity> =
        messageDao.getMessagesSnapshot(conversationId, userId)

    suspend fun createConversation(
        userId: String,
        title: String = "Cuộc trò chuyện mới",
        contextSummary: String = "",
        parentConversationId: String? = null
    ): ConversationEntity {
        val now = System.currentTimeMillis()
        val conv = ConversationEntity(
            id = UUID.randomUUID().toString(),
            userId = userId,
            title = title,
            contextSummary = contextSummary,
            parentConversationId = parentConversationId,
            createdAt = now,
            updatedAt = now
        )
        conversationDao.upsertConversation(conv)
        return conv
    }

    suspend fun updateConversation(conversation: ConversationEntity) {
        conversationDao.upsertConversation(conversation.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteConversation(conversationId: String, userId: String) {
        messageDao.deleteMessagesForConversation(conversationId, userId)
        conversationDao.deleteConversation(conversationId, userId)
    }

    suspend fun insertMessage(message: MessageEntity) {
        messageDao.insertMessage(message)
    }

    suspend fun togglePinMessage(messageId: String, userId: String, pinned: Boolean) {
        messageDao.setPinned(messageId, userId, pinned)
    }

    // --- Admin Operations ---
    private suspend fun requireAdmin(callerUserId: String) {
        val caller = userDao.getUserById(callerUserId)
        require(caller != null && caller.isAdmin) {
            "Bạn không có quyền quản lý dịch vụ."
        }
    }

    fun observeAllUsers(): Flow<List<UserAccountEntity>> = userDao.observeAllUsers()
    fun observeAllUsageLogs(): Flow<List<UsageLogEntity>> = usageLogDao.observeAllLogs()

    suspend fun adminToggleGateway(callerUserId: String, gatewayId: String, enabled: Boolean): Result<Unit> =
        runCatching {
            requireAdmin(callerUserId)
            val gw = gatewayDao.getGatewaysSnapshot().firstOrNull { it.id == gatewayId }
                ?: error("Không tìm thấy cổng API.")
            if (enabled && gw.requiresKey && !gw.hasConfiguredKey) {
                error("Chưa gắn API key cho ${gw.name}. Hãy gắn API key trước.")
            }
            gatewayDao.setEnabled(gatewayId, enabled)
            if (enabled) {
                gatewayDao.setCooldown(gatewayId, 0L, "")
            }
        }

    suspend fun adminAddOrUpdateGateway(
        callerUserId: String,
        gateway: GatewayEntity,
        apiKey: String? = null
    ): Result<Unit> = runCatching {
        requireAdmin(callerUserId)
        if (!apiKey.isNullOrBlank()) {
            preferences.saveApiKey(gateway.id, apiKey.trim())
        }
        val keys = preferences.getAllApiKeysSnapshot()
        val configured = hasKeyFromMapOrSecrets(gateway, keys)
        val safeGateway = gateway.copy(
            hasConfiguredKey = configured,
            enabled = if (gateway.requiresKey && !configured) false else gateway.enabled
        )
        gatewayDao.upsertGateway(safeGateway)
    }

    suspend fun adminMoveGatewayPriority(callerUserId: String, gatewayId: String, moveUp: Boolean): Result<Unit> =
        runCatching {
            requireAdmin(callerUserId)
            val list = gatewayDao.getGatewaysSnapshot().sortedBy { it.priority }.toMutableList()
            val index = list.indexOfFirst { it.id == gatewayId }
            if (index == -1) return@runCatching
            val targetIndex = if (moveUp) index - 1 else index + 1
            if (targetIndex !in list.indices) return@runCatching
            val item = list.removeAt(index)
            list.add(targetIndex, item)
            list.forEachIndexed { idx, gw ->
                gatewayDao.setPriority(gw.id, idx + 1)
            }
        }

    suspend fun adminSetGatewaySimulateFailure(callerUserId: String, gatewayId: String, mode: String): Result<Unit> =
        runCatching {
            requireAdmin(callerUserId)
            gatewayDao.setSimulateFailureMode(gatewayId, mode)
            if (mode.isEmpty()) {
                gatewayDao.setCooldown(gatewayId, 0L, "")
            }
        }

    suspend fun adminClearGatewayCooldown(callerUserId: String, gatewayId: String): Result<Unit> =
        runCatching {
            requireAdmin(callerUserId)
            gatewayDao.setCooldown(gatewayId, 0L, "")
        }

    suspend fun adminDeleteGateway(callerUserId: String, gatewayId: String): Result<Unit> =
        runCatching {
            requireAdmin(callerUserId)
            preferences.saveApiKey(gatewayId, "")
            gatewayDao.deleteGateway(gatewayId)
        }

    suspend fun adminUpdateUserLimits(
        callerUserId: String,
        targetUserId: String,
        rpmLimit: Int,
        rpdLimit: Int,
        dailyTokenLimit: Int,
        isBlocked: Boolean
    ): Result<Unit> = runCatching {
        requireAdmin(callerUserId)
        require(rpmLimit in 1..1_000) { "RPM phải từ 1 đến 1.000." }
        require(rpdLimit in 1..50_000) { "RPD phải từ 1 đến 50.000." }
        require(dailyTokenLimit in 1_000..10_000_000) { "Token/ngày không hợp lệ." }
        userDao.updateUserLimits(targetUserId, rpmLimit, rpdLimit, dailyTokenLimit, isBlocked)
    }
}
