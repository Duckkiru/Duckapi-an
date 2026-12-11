package com.example.domain

import com.example.data.local.GatewayEntity
import com.example.data.local.UsageLogEntity
import com.example.data.local.UserAccountEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class QuotaSnapshot(
    val rpmUsed: Int,
    val rpmLimit: Int,
    val rpdUsed: Int,
    val rpdLimit: Int,
    val inputTokensToday: Int,
    val outputTokensToday: Int,
    val dailyTokenLimit: Int,
    val estimatedCostUsdToday: Double,
    val minuteResetAtMs: Long,
    val dayResetAtMs: Long,
    val isBlocked: Boolean
) {
    val rpmRemaining: Int get() = (rpmLimit - rpmUsed).coerceAtLeast(0)
    val rpdRemaining: Int get() = (rpdLimit - rpdUsed).coerceAtLeast(0)
    val totalTokensToday: Int get() = inputTokensToday + outputTokensToday
    val tokensRemaining: Int get() = (dailyTokenLimit - totalTokensToday).coerceAtLeast(0)
    val estimatedCostVndToday: Double get() = estimatedCostUsdToday * 25_400.0

    val canSendRequest: Boolean
        get() = !isBlocked && rpmRemaining > 0 && rpdRemaining > 0 && tokensRemaining > 0

    /** Projects when today's request or token quota may run out at the current usage pace. */
    fun estimatedLimitAtMs(nowMs: Long = System.currentTimeMillis()): Long? {
        if (rpdRemaining == 0 || tokensRemaining == 0) return nowMs
        val elapsedMs = nowMs - QuotaEngine.startOfTodayMs(nowMs)
        if (rpdUsed < 3 || elapsedMs < 30L * 60L * 1000L) return null

        val requestsPerMs = rpdUsed.toDouble() / elapsedMs
        val requestsUntilTokenLimit = if (totalTokensToday > 0) {
            tokensRemaining.toDouble() / (totalTokensToday.toDouble() / rpdUsed)
        } else {
            Double.POSITIVE_INFINITY
        }
        val requestsRemaining = minOf(rpdRemaining.toDouble(), requestsUntilTokenLimit)
        val estimatedAt = nowMs + (requestsRemaining / requestsPerMs).toLong()
        return estimatedAt.takeIf { it < QuotaEngine.nextMidnightMs(nowMs) }
    }

    fun limitRejectionReason(nowMs: Long = System.currentTimeMillis()): String? {
        if (isBlocked) return "Tài khoản của bạn hiện đang bị tạm khóa."
        if (rpmRemaining <= 0) {
            return "Bạn đã dùng hết lượt trong phút này ($rpmUsed/$rpmLimit). Có thể gửi tiếp sau ${QuotaEngine.formatTime(minuteResetAtMs)}."
        }
        if (rpdRemaining <= 0) {
            return "Bạn đã dùng hết lượt hôm nay ($rpdUsed/$rpdLimit). Hạn mức được làm mới lúc 00:00."
        }
        if (tokensRemaining <= 0) {
            return "Bạn đã dùng hết hạn mức nội dung hôm nay. Hạn mức được làm mới lúc 00:00."
        }
        return null
    }
}

data class GatewayQuotaStatus(
    val gateway: GatewayEntity,
    val rpmUsed: Int,
    val rpdUsed: Int,
    val isInCooldown: Boolean,
    val isAvailableNow: Boolean,
    val unavailableReason: String?,
    val nextAvailableAtMs: Long
)

object QuotaEngine {
    const val ONE_MINUTE_MS = 60_000L

    fun startOfTodayMs(nowMs: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun nextMidnightMs(nowMs: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = startOfTodayMs(nowMs)
            add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    fun computeUserQuota(
        user: UserAccountEntity,
        logs: List<UsageLogEntity>,
        nowMs: Long = System.currentTimeMillis()
    ): QuotaSnapshot {
        val minuteCutoff = nowMs - ONE_MINUTE_MS
        val dayStart = startOfTodayMs(nowMs)

        val validLogs = logs.filter { it.status == "SUCCESS" || it.status == "FAILOVER" }
        val minuteLogs = validLogs.filter { it.createdAt >= minuteCutoff }
        val todayLogs = validLogs.filter { it.createdAt >= dayStart }

        val oldestInMinute = minuteLogs.minOfOrNull { it.createdAt }
        val minuteResetAt = if (oldestInMinute != null) oldestInMinute + ONE_MINUTE_MS else nowMs + ONE_MINUTE_MS

        return QuotaSnapshot(
            rpmUsed = minuteLogs.size,
            rpmLimit = user.rpmLimit,
            rpdUsed = todayLogs.size,
            rpdLimit = user.rpdLimit,
            inputTokensToday = todayLogs.sumOf { it.inputTokens },
            outputTokensToday = todayLogs.sumOf { it.outputTokens },
            dailyTokenLimit = user.dailyTokenLimit,
            estimatedCostUsdToday = todayLogs.sumOf { it.estimatedCostUsd },
            minuteResetAtMs = minuteResetAt,
            dayResetAtMs = nextMidnightMs(nowMs),
            isBlocked = user.isBlocked
        )
    }

    fun computeGatewayStatus(
        gateway: GatewayEntity,
        gatewayLogs: List<UsageLogEntity>,
        nowMs: Long = System.currentTimeMillis()
    ): GatewayQuotaStatus {
        val minuteCutoff = nowMs - ONE_MINUTE_MS
        val dayStart = startOfTodayMs(nowMs)
        val validLogs = gatewayLogs.filter { it.status == "SUCCESS" }
        val minuteLogs = validLogs.filter { it.createdAt >= minuteCutoff }
        val todayLogs = validLogs.filter { it.createdAt >= dayStart }

        val rpmUsed = minuteLogs.size
        val rpdUsed = todayLogs.size
        val inCooldown = gateway.cooldownUntilMs > nowMs

        return when {
            gateway.requiresKey && !gateway.hasConfiguredKey -> GatewayQuotaStatus(
                gateway = gateway,
                rpmUsed = rpmUsed,
                rpdUsed = rpdUsed,
                isInCooldown = false,
                isAvailableNow = false,
                unavailableReason = "Chưa có khóa API",
                nextAvailableAtMs = Long.MAX_VALUE
            )
            !gateway.enabled -> GatewayQuotaStatus(
                gateway = gateway,
                rpmUsed = rpmUsed,
                rpdUsed = rpdUsed,
                isInCooldown = false,
                isAvailableNow = false,
                unavailableReason = "Provider đang tắt",
                nextAvailableAtMs = Long.MAX_VALUE
            )
            inCooldown -> GatewayQuotaStatus(
                gateway = gateway,
                rpmUsed = rpmUsed,
                rpdUsed = rpdUsed,
                isInCooldown = true,
                isAvailableNow = false,
                unavailableReason = "Tạm ngưng do lỗi (${gateway.lastError.ifBlank { "quá tải" }})",
                nextAvailableAtMs = gateway.cooldownUntilMs
            )
            rpmUsed >= gateway.rpmLimit -> {
                val resetAt = (minuteLogs.minOfOrNull { it.createdAt } ?: nowMs) + ONE_MINUTE_MS
                GatewayQuotaStatus(
                    gateway = gateway,
                    rpmUsed = rpmUsed,
                    rpdUsed = rpdUsed,
                    isInCooldown = false,
                    isAvailableNow = false,
                    unavailableReason = "Đã đạt giới hạn lượt trong phút này ($rpmUsed/${gateway.rpmLimit})",
                    nextAvailableAtMs = resetAt
                )
            }
            rpdUsed >= gateway.rpdLimit -> GatewayQuotaStatus(
                gateway = gateway,
                rpmUsed = rpmUsed,
                rpdUsed = rpdUsed,
                isInCooldown = false,
                isAvailableNow = false,
                unavailableReason = "Đã đạt giới hạn lượt hôm nay ($rpdUsed/${gateway.rpdLimit})",
                nextAvailableAtMs = nextMidnightMs(nowMs)
            )
            else -> GatewayQuotaStatus(
                gateway = gateway,
                rpmUsed = rpmUsed,
                rpdUsed = rpdUsed,
                isInCooldown = false,
                isAvailableNow = true,
                unavailableReason = null,
                nextAvailableAtMs = nowMs
            )
        }
    }

    fun calculateCostUsd(gateway: GatewayEntity, inputTokens: Int, outputTokens: Int): Double {
        val inCost = (inputTokens / 1_000_000.0) * gateway.inputCostPer1M
        val outCost = (outputTokens / 1_000_000.0) * gateway.outputCostPer1M
        return inCost + outCost
    }

    fun formatTime(timestampMs: Long): String {
        val sdf = SimpleDateFormat("HH:mm", Locale("vi", "VN"))
        return sdf.format(Date(timestampMs))
    }

    fun formatCompactTokens(tokens: Int): String = when {
        tokens >= 1_000_000 -> String.format(Locale.US, "%.1fM", tokens / 1_000_000.0)
        tokens >= 1_000 -> String.format(Locale.US, "%.1fk", tokens / 1_000.0)
        else -> tokens.toString()
    }

    fun formatUsd(usd: Double): String = String.format(Locale.US, "$%.4f", usd)

    fun formatVnd(usd: Double): String {
        val vnd = (usd * 25_400.0).toLong()
        return "%,d ₫".format(Locale("vi", "VN"), vnd)
    }
}
