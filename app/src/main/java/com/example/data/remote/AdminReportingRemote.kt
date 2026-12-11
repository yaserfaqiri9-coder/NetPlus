package com.example.data.remote

import com.example.domain.model.Currency
import com.example.domain.model.LedgerTransaction
import com.example.domain.model.LedgerType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Instant

@Serializable
internal data class AdminDashboardCounts(
    @SerialName("open_orders") val openOrders: Long,
    @SerialName("completed_orders") val completedOrders: Long,
    @SerialName("total_orders") val totalOrders: Long,
    @SerialName("pending_deposits") val pendingDeposits: Long,
    val customers: Long
)

@Serializable
internal data class FinancialSummaryRow(
    val currency: String,
    @SerialName("completed_count") val completedCount: Long,
    @SerialName("cancelled_count") val cancelledCount: Long,
    @SerialName("costed_count") val costedCount: Long,
    @SerialName("completed_sales_minor") val completedSalesMinor: String,
    @SerialName("wallet_credits_minor") val walletCreditsMinor: String,
    @SerialName("refunds_minor") val refundsMinor: String,
    @SerialName("recorded_costs_minor") val recordedCostsMinor: String,
    @SerialName("gross_profit_minor") val grossProfitMinor: String?,
    @SerialName("as_of") val asOf: String
) {
    val unit: Currency get() = Currency.entries.single { it.code == currency }
}

@Serializable
internal data class AdminReportLedgerRow(
    val id: String,
    val type: String,
    val direction: String,
    val currency: String,
    @SerialName("amount_minor") val amount: Long,
    @SerialName("balance_before_minor") val before: Long,
    @SerialName("balance_after_minor") val after: Long,
    @SerialName("reference_id") val reference: String,
    val description: String,
    @SerialName("created_at") val createdAt: String
) {
    fun asTransaction() = LedgerTransaction(
        id = id,
        userId = "",
        walletId = "",
        type = when (type) {
            "manual_deposit" -> LedgerType.MANUAL_DEPOSIT
            "order_debit" -> LedgerType.ORDER_DEBIT
            "order_refund" -> LedgerType.ORDER_REFUND
            "admin_adjustment" -> LedgerType.ADJUSTMENT
            else -> error("Unknown ledger type")
        },
        amountMinor = amount,
        isCredit = when (direction) {
            "credit" -> true
            "debit" -> false
            else -> error("Unknown ledger direction")
        },
        currency = Currency.entries.single { it.code == currency },
        balanceBeforeMinor = before,
        balanceAfterMinor = after,
        referenceId = reference,
        notes = description,
        adminId = null,
        idempotencyKey = "",
        createdAtEpochMs = Instant.parse(createdAt).toEpochMilliseconds()
    )
}

@Serializable
internal data class AdminReportAuditRow(
    val id: String,
    val action: String,
    @SerialName("actor_name") val actorName: String,
    val details: String,
    @SerialName("created_at") val createdAt: String
)

@Serializable
private data class CostRow(@SerialName("cost_minor") val amountMinor: String)

internal data class ReportCursor(val createdAt: String, val id: String)
internal data class AdminReportPage<T>(val rows: List<T>, val nextCursor: ReportCursor?)

internal object AdminReportingRemote {
    private const val pageSize = 50

    private suspend fun clientFor(adminId: String) = requireNotNull(JahanConfig.client).also {
        it.awaitInitialization()
        check(it.currentUserOrNull()?.id == adminId)
    }

    suspend fun dashboardCounts(adminId: String): AdminDashboardCounts = clientFor(adminId)
        .rpc("admin_dashboard_counts", buildJsonObject {}).decodeList<AdminDashboardCounts>().single()

    suspend fun summary(adminId: String): List<FinancialSummaryRow> = clientFor(adminId)
        .rpc("admin_financial_summary", buildJsonObject {}).decodeList<FinancialSummaryRow>()
        .also { rows -> check(rows.size == Currency.entries.size && rows.map { it.unit }.toSet().size == rows.size) }
        .sortedBy { it.unit.ordinal }

    suspend fun ledger(adminId: String, cursor: ReportCursor?): AdminReportPage<AdminReportLedgerRow> =
        page(clientFor(adminId).rpc("admin_report_ledger", cursor.params()).decodeList<AdminReportLedgerRow>()) {
            ReportCursor(it.createdAt, it.id)
        }

    suspend fun audit(adminId: String, cursor: ReportCursor?): AdminReportPage<AdminReportAuditRow> =
        page(clientFor(adminId).rpc("admin_report_audit", cursor.params()).decodeList<AdminReportAuditRow>()) {
            ReportCursor(it.createdAt, it.id)
        }

    suspend fun currentCost(adminId: String, orderId: String): Long? = clientFor(adminId)
        .rpc("admin_fulfillment_cost", buildJsonObject { put("p_order_id", orderId) })
        .decodeList<CostRow>().also { check(it.size <= 1) }.singleOrNull()?.amountMinor?.toLong()

    suspend fun saveCost(adminId: String, orderId: String, cost: Long, previousCost: Long?): Long =
        clientFor(adminId).rpc("admin_set_fulfillment_cost", buildJsonObject {
            put("p_order_id", orderId)
            put("p_cost_minor", cost)
            if (previousCost == null) put("p_previous_minor", JsonNull) else put("p_previous_minor", previousCost)
        }).decodeList<CostRow>().single().amountMinor.toLong().also { check(it == cost) }

    private fun ReportCursor?.params() = buildJsonObject {
        if (this@params != null) {
            put("p_before_at", this@params.createdAt)
            put("p_before_id", this@params.id)
        }
    }

    private fun <T> page(rows: List<T>, cursorFor: (T) -> ReportCursor): AdminReportPage<T> {
        val visible = rows.take(pageSize)
        return AdminReportPage(visible, if (rows.size > pageSize) cursorFor(visible.last()) else null)
    }
}
