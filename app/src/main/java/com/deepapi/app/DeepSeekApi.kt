package com.deepapi.app

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

interface DeepSeekApi {

    /** 账户余额 */
    @GET("user/balance")
    suspend fun getBalance(): Response<DeepSeekBalanceResponse>
}

// ==================== 余额 ====================

data class DeepSeekBalanceResponse(
    val is_available: Boolean?,
    val balance_infos: List<BalanceInfo>?
) {
    val isAvailable: Boolean get() = is_available == true
    val balanceInfos: List<BalanceInfo>? get() = balance_infos
}

data class BalanceInfo(
    val currency: String?,
    val total_balance: String?,
    val topped_up_balance: String?,
    val granted_balance: String?
) {
    val totalBalance: String? get() = total_balance
    val toppedUpBalance: String? get() = topped_up_balance
    val grantedBalance: String? get() = granted_balance
}

// ==================== 用量费用 ====================

data class UsageCostResponse(
    val total_cost: Double?,
    val currency: String?,
    val daily_costs: List<DailyCostItem>?
) {
    val totalCost: Double get() = total_cost ?: 0.0
}

data class DailyCostItem(
    val date: String?,
    val amount: Double?
)

data class UsageAmountResponse(
    val total_tokens: Long?,
    val total_requests: Int?,
    val daily_amounts: List<DailyAmountItem>?
) {
    val totalTokens: Long get() = total_tokens ?: 0L
    val totalRequests: Int get() = total_requests ?: 0
}

data class DailyAmountItem(
    val date: String?,
    val tokens: Long?
)
