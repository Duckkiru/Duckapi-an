package com.example.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppRepository
import com.example.data.local.GatewayEntity
import com.example.data.local.UsageLogEntity
import com.example.data.local.UserAccountEntity
import com.example.domain.QuotaEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

enum class StatsPeriod(val labelVi: String) {
    TODAY("Hôm nay"),
    SEVEN_DAYS("7 ngày"),
    ALL("Tất cả")
}

data class BreakdownRow(
    val label: String,
    val requests: Int,
    val inputTokens: Int,
    val outputTokens: Int,
    val costUsd: Double
) {
    val totalTokens: Int get() = inputTokens + outputTokens
}

data class AdminStats(
    val totalRequests: Int = 0,
    val failoverEvents: Int = 0,
    val totalInputTokens: Int = 0,
    val totalOutputTokens: Int = 0,
    val totalCostUsd: Double = 0.0,
    val byGateway: List<BreakdownRow> = emptyList(),
    val byModel: List<BreakdownRow> = emptyList()
)

data class UserWithUsage(
    val user: UserAccountEntity,
    val rpmUsed: Int,
    val rpdUsed: Int,
    val tokensToday: Int,
    val costUsdToday: Double
)

data class AdminUiState(
    val isAuthorized: Boolean = false,
    val gateways: List<GatewayEntity> = emptyList(),
    val usersWithUsage: List<UserWithUsage> = emptyList(),
    val selectedPeriod: StatsPeriod = StatsPeriod.TODAY,
    val stats: AdminStats = AdminStats(),
    val feedbackMessage: String? = null
)

class AdminViewModel(
    private val callerUserId: String,
    private val repository: AppRepository
) : ViewModel() {

    private val selectedPeriod = MutableStateFlow(StatsPeriod.TODAY)
    private val feedbackMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<AdminUiState> = combine(
        repository.observeUser(callerUserId),
        repository.observeGateways(),
        repository.observeAllUsers(),
        repository.observeAllUsageLogs(),
        combine(selectedPeriod, feedbackMessage) { p, f -> p to f }
    ) { caller, gateways, users, allLogs, periodAndFeedback ->
        val (period, feedback) = periodAndFeedback
        val isAuthorized = caller?.isAdmin == true
        val now = System.currentTimeMillis()
        val dayStart = QuotaEngine.startOfTodayMs(now)

        val usersWithUsage = if (isAuthorized) {
            users.map { u ->
                val userLogs = allLogs.filter { it.userId == u.userId }
                val quota = QuotaEngine.computeUserQuota(u, userLogs, now)
                UserWithUsage(
                    user = u,
                    rpmUsed = quota.rpmUsed,
                    rpdUsed = quota.rpdUsed,
                    tokensToday = quota.totalTokensToday,
                    costUsdToday = quota.estimatedCostUsdToday
                )
            }
        } else {
            emptyList()
        }

        val cutoff = when (period) {
            StatsPeriod.TODAY -> dayStart
            StatsPeriod.SEVEN_DAYS -> now - 7L * 24L * 60L * 60L * 1000L
            StatsPeriod.ALL -> 0L
        }
        val filteredLogs = if (isAuthorized) allLogs.filter { it.createdAt >= cutoff } else emptyList()
        val successLogs = filteredLogs.filter { it.status == "SUCCESS" }

        val byGateway = successLogs.groupBy { it.gatewayName.ifBlank { it.gatewayId } }
            .map { (name, list) ->
                BreakdownRow(
                    label = name,
                    requests = list.size,
                    inputTokens = list.sumOf { it.inputTokens },
                    outputTokens = list.sumOf { it.outputTokens },
                    costUsd = list.sumOf { it.estimatedCostUsd }
                )
            }.sortedByDescending { it.totalTokens }

        val byModel = successLogs.groupBy { it.modelName.ifBlank { "Không rõ" } }
            .map { (name, list) ->
                BreakdownRow(
                    label = name,
                    requests = list.size,
                    inputTokens = list.sumOf { it.inputTokens },
                    outputTokens = list.sumOf { it.outputTokens },
                    costUsd = list.sumOf { it.estimatedCostUsd }
                )
            }.sortedByDescending { it.totalTokens }

        AdminUiState(
            isAuthorized = isAuthorized,
            gateways = if (isAuthorized) gateways else emptyList(),
            usersWithUsage = usersWithUsage,
            selectedPeriod = period,
            stats = AdminStats(
                totalRequests = successLogs.size,
                failoverEvents = filteredLogs.count { it.status == "FAILOVER" },
                totalInputTokens = successLogs.sumOf { it.inputTokens },
                totalOutputTokens = successLogs.sumOf { it.outputTokens },
                totalCostUsd = successLogs.sumOf { it.estimatedCostUsd },
                byGateway = byGateway,
                byModel = byModel
            ),
            feedbackMessage = feedback
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AdminUiState()
    )

    fun selectPeriod(period: StatsPeriod) {
        selectedPeriod.value = period
    }

    fun clearFeedback() {
        feedbackMessage.value = null
    }

    fun toggleGateway(gatewayId: String, enabled: Boolean) {
        viewModelScope.launch {
            val res = repository.adminToggleGateway(callerUserId, gatewayId, enabled)
            feedbackMessage.value = res.fold(
                onSuccess = { if (enabled) "Đã bật cổng API." else "Đã tắt cổng API." },
                onFailure = { it.localizedMessage ?: "Không thể thay đổi trạng thái cổng." }
            )
        }
    }

    fun moveGateway(gatewayId: String, moveUp: Boolean) {
        viewModelScope.launch {
            repository.adminMoveGatewayPriority(callerUserId, gatewayId, moveUp)
        }
    }

    fun setSimulateFailure(gatewayId: String, mode: String) {
        viewModelScope.launch {
            val res = repository.adminSetGatewaySimulateFailure(callerUserId, gatewayId, mode)
            feedbackMessage.value = res.fold(
                onSuccess = {
                    if (mode.isEmpty()) "Đã tắt mô phỏng lỗi trên cổng."
                    else "Đang bật chế độ mô phỏng lỗi $mode để kiểm tra khả năng chuyển dịch vụ."
                },
                onFailure = { it.localizedMessage }
            )
        }
    }

    fun clearCooldown(gatewayId: String) {
        viewModelScope.launch {
            repository.adminClearGatewayCooldown(callerUserId, gatewayId)
            feedbackMessage.value = "Đã xóa trạng thái tạm nghỉ của cổng."
        }
    }

    fun addGateway(
        name: String,
        providerType: String,
        modelId: String,
        baseUrl: String,
        apiKey: String,
        contextWindow: Int,
        rpmLimit: Int,
        rpdLimit: Int,
        inputCostPer1M: Double,
        outputCostPer1M: Double
    ) {
        viewModelScope.launch {
            val nextPriority = (uiState.value.gateways.maxOfOrNull { it.priority } ?: 0) + 1
            val gw = GatewayEntity(
                id = "gw_${UUID.randomUUID().toString().take(8)}",
                name = name.trim(),
                providerType = providerType.uppercase(),
                modelId = modelId.trim(),
                baseUrl = baseUrl.trim(),
                priority = nextPriority,
                enabled = apiKey.isNotBlank() || providerType.uppercase() == "LOCAL",
                requiresKey = providerType.uppercase() != "LOCAL",
                hasConfiguredKey = apiKey.isNotBlank() || providerType.uppercase() == "LOCAL",
                contextWindowTokens = contextWindow.coerceAtLeast(1_000),
                rpmLimit = rpmLimit.coerceAtLeast(1),
                rpdLimit = rpdLimit.coerceAtLeast(1),
                inputCostPer1M = inputCostPer1M.coerceAtLeast(0.0),
                outputCostPer1M = outputCostPer1M.coerceAtLeast(0.0)
            )
            val res = repository.adminAddOrUpdateGateway(callerUserId, gw, apiKey.ifBlank { null })
            feedbackMessage.value = res.fold(
                onSuccess = {
                    if (apiKey.isNotBlank()) "Đã thêm & bật cổng ${gw.name}."
                    else "Đã thêm cổng ${gw.name} (đang tắt vì chưa có key)."
                },
                onFailure = { it.localizedMessage ?: "Lỗi khi thêm cổng." }
            )
        }
    }

    fun assignKeyToGateway(gateway: GatewayEntity, apiKey: String) {
        viewModelScope.launch {
            val res = repository.saveGatewayWithCustomKey(gateway, apiKey)
            feedbackMessage.value = res.fold(
                onSuccess = {
                    if (apiKey.isBlank()) "Đã xóa key của ${gateway.name}."
                    else "Đã gắn API key và bật ${gateway.name}."
                },
                onFailure = { it.localizedMessage ?: "Lỗi lưu API key." }
            )
        }
    }

    fun deleteGateway(gatewayId: String) {
        viewModelScope.launch {
            val res = repository.adminDeleteGateway(callerUserId, gatewayId)
            feedbackMessage.value = res.fold(
                onSuccess = { "Đã xóa cổng API." },
                onFailure = { it.localizedMessage }
            )
        }
    }

    fun updateUserLimits(
        targetUserId: String,
        rpmLimit: Int,
        rpdLimit: Int,
        dailyTokenLimit: Int,
        isBlocked: Boolean
    ) {
        viewModelScope.launch {
            val res = repository.adminUpdateUserLimits(
                callerUserId = callerUserId,
                targetUserId = targetUserId,
                rpmLimit = rpmLimit,
                rpdLimit = rpdLimit,
                dailyTokenLimit = dailyTokenLimit,
                isBlocked = isBlocked
            )
            feedbackMessage.value = res.fold(
                onSuccess = { "Đã cập nhật hạn mức người dùng." },
                onFailure = { it.localizedMessage ?: "Lỗi cập nhật hạn mức." }
            )
        }
    }

    companion object {
        fun factory(
            callerUserId: String,
            repository: AppRepository
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AdminViewModel(callerUserId, repository) as T
            }
        }
    }
}
