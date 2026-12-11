package com.example.ui.screens
import androidx.compose.ui.graphics.Color

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.remote.*
import com.example.data.repository.BackendMode
import com.example.domain.model.*
import com.example.ui.ArianaAppUiState
import com.example.ui.AuthUiState
import com.example.ui.components.*
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaSpacing
import com.example.ui.theme.ArianaTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.math.BigDecimal
import kotlin.time.Instant

@Composable
fun AdminReportsScreen(state: ArianaAppUiState, onBack: () -> Unit) {
    val admin = (state.authState as? AuthUiState.Authenticated)?.user?.takeIf {
        it.role == UserRole.ADMIN && it.isActive
    }
    Column(
        Modifier.fillMaxSize().background(ArianaColors.Background).statusBarsPadding().navigationBarsPadding()
    ) {
        AppHeader(title = "گزارش‌ها و دفتر مالی", showBack = true, onBack = onBack)
        when {
            admin == null -> Box(Modifier.padding(16.dp)) { ErrorState("شما اجازه دسترسی به گزارش‌ها را ندارید.") }
            state.backendMode != BackendMode.LiveSupabase -> Box(Modifier.padding(16.dp)) {
                ErrorState("گزارش مالی فقط از سرور اصلی این نسخه دریافت می‌شود. هیچ دادهٔ نمونه در این گزارش نمایش داده نمی‌شود.")
            }
            !state.isOnline -> Column(Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal)) {
                OfflineIndicator(lastSyncEpochMs = state.localPrefs.lastSyncEpochMs)
                ErrorState("برای دریافت گزارش معتبر از سرور، به اینترنت وصل شوید.")
            }
            else -> key(admin.id) { LiveAdminReports(admin.id) }
        }
    }
}

@Composable
private fun LiveAdminReports(adminId: String) {
    val tabs = listOf("گزارش فروش", "تراکنش‌های مالی", "تاریخچه فعالیت‌ها")
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal)) {
        SegmentedControl(options = tabs, selectedIndex = tab, onSelect = { tab = it })
        Spacer(Modifier.height(12.dp))
    }
    when (tab) {
        0 -> FinanceSummaryTab(adminId)
        1 -> AdminReportList(
            emptyLabel = "هنوز تراکنشی ثبت نشده است.",
            load = { AdminReportingRemote.ledger(adminId, it) }, rowKey = { it.id }
        ) { row ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                TransactionRow(tx = row.asTransaction())
                if (row.reference.isNotBlank()) {
                    Text("مرجع: ${row.reference}", style = ArianaTypography.Caption, modifier = Modifier.padding(horizontal = 10.dp))
                }
            }
        }
        2 -> AdminReportList(
            emptyLabel = "هنوز فعالیتی ثبت نشده است.",
            load = { AdminReportingRemote.audit(adminId, it) }, rowKey = { it.id }
        ) { log ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("${adminFinanceAuditLabel(log.action)} • ${log.actorName}", style = ArianaTypography.CardTitle)
                    if (log.details.isNotBlank()) Text(log.details, style = ArianaTypography.Secondary)
                    Text(
                        formatPersianDateTime(Instant.parse(log.createdAt).toEpochMilliseconds()),
                        style = ArianaTypography.Caption.copy(color = ArianaColors.TextMuted)
                    )
                }
            }
        }
    }
}

internal fun adminFinanceAuditLabel(action: String): String = when (action) {
    "PAYMENT_METHOD_CREATE" -> "افزودن روش پرداخت"
    "PAYMENT_METHOD_EDIT" -> "ویرایش روش پرداخت"
    "PAYMENT_METHOD_ARCHIVE" -> "بایگانی روش پرداخت"
    "APPROVE_DEPOSIT" -> "تأیید شارژ و افزایش موجودی"
    "REJECT_DEPOSIT" -> "رد درخواست شارژ"
    "MANUAL_CREDIT" -> "افزایش دستی موجودی"
    "MANUAL_DEBIT" -> "کسر دستی موجودی"
    "ORDER_STATUS_PROCESSING" -> "شروع بررسی سفارش"
    "ORDER_STATUS_COMPLETED" -> "تکمیل سفارش"
    "ORDER_STATUS_CANCELLED" -> "لغو سفارش"
    "ORDER_STATUS_PENDING" -> "بازگشت سفارش به انتظار"
    "FULFILLMENT_COST_RECORDED" -> "ثبت هزینهٔ انجام سفارش"
    "CUSTOMER_REACTIVATED" -> "فعال‌سازی دوبارهٔ مشتری"
    "CUSTOMER_SUSPENDED" -> "تعلیق دسترسی مشتری"
    "CATALOG_ADD" -> "افزودن به فروشگاه"
    "CATALOG_EDIT" -> "ویرایش فروشگاه"
    "CATALOG_PRICE_CHANGED" -> "تغییر قیمت بسته"
    "CATALOG_RETIRE" -> "بایگانی در فروشگاه"
    else -> action
}

private data class FinanceLoad(
    val rows: List<FinancialSummaryRow>? = null,
    val error: Boolean = false
)

@Composable
private fun rememberFinanceSummary(
    adminId: String?,
    refresh: Int = 0,
    fetch: suspend (String) -> List<FinancialSummaryRow> = AdminReportingRemote::summary
): FinanceLoad {
    var value by remember(adminId, refresh) { mutableStateOf(FinanceLoad()) }
    LaunchedEffect(adminId, refresh) {
        if (adminId != null) {
            value = try {
                FinanceLoad(fetch(adminId))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                FinanceLoad(error = true)
            }
        }
    }
    return value
}

internal fun formatFinancialSummaryTime(asOf: String) =
    formatPersianDateTime(Instant.parse(asOf).toEpochMilliseconds())

@Composable
internal fun rememberAdminDashboardCounts(adminId: String?): AdminDashboardCounts? {
    var counts by remember(adminId) { mutableStateOf<AdminDashboardCounts?>(null) }
    LaunchedEffect(adminId) {
        if (adminId != null) {
            try {
                counts = AdminReportingRemote.dashboardCounts(adminId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                counts = null
            }
        }
    }
    return counts
}

@Composable
internal fun DashboardSalesByCurrency(adminId: String?) {
    val load = rememberFinanceSummary(adminId)
    val rows = load.rows.orEmpty()
    var code by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("AFN") }
    val selected = rows.firstOrNull { it.currency == code } ?: rows.firstOrNull()
    RevenueCard(selected, when { adminId == null -> "برای دریافت راپور به سرور وصل شوید."; load.error -> "دریافت فروش ممکن نشد."; load.rows == null -> "در حال دریافت…"; else -> "هنوز گزارشی موجود نیست." })
    if(rows.size > 1) Row { rows.forEach { row -> androidx.compose.material3.TextButton(onClick={code=row.currency}) { Text(row.currency) } } }

}

@Composable
private fun RevenueCard(row: FinancialSummaryRow?, unavailable: String) {
    Surface(Modifier.fillMaxWidth(),color=ArianaColors.PrimaryBlue,contentColor=androidx.compose.ui.graphics.Color.White,shape=RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text("فروش تکمیل‌شده",color=Color.White)
            Text(row?.let { formatReportingMoney(it.completedSalesMinor.toBigInteger(),it.unit) } ?: unavailable,color=Color.White,style=androidx.compose.material3.MaterialTheme.typography.titleLarge)
            row?.let { Text("سفارش‌های تکمیل‌شده: " + it.completedCount,color=Color.White) }
        }
    }
}

@Composable
internal fun FinanceSummaryTab(
    adminId: String,
    fetch: suspend (String) -> List<FinancialSummaryRow> = AdminReportingRemote::summary
) {
    var refresh by remember { mutableIntStateOf(0) }
    val load = rememberFinanceSummary(adminId, refresh, fetch)
    LazyColumn(
        contentPadding = PaddingValues(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {

        when {
            load.error -> item { ErrorState("گزارش از سرور دریافت نشد. دسترسی مدیر و تأیید دومرحله‌ای را بررسی کنید و دوباره تلاش کنید.") }
            load.rows == null -> item { LoadingState() }
            load.rows.isEmpty() -> item { Text("هنوز گزارشی ثبت نشده است.") }
            else -> {
                item {
                    Text(
                        "تا ${formatFinancialSummaryTime(load.rows.first().asOf)} به وقت دستگاه. جمع هر ارز جدا است؛ شارژ کیف پول فروش نیست.",
                        style = ArianaTypography.Secondary
                    )
                }
                items(load.rows, key = { it.currency }) { row ->
                    val curr = row.unit
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ArianaColors.Surface,
                        border = BorderStroke(1.dp, ArianaColors.Border)
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            fun money(amount: String) = formatReportingMoney(amount.toBigInteger(), curr)
                            Text("گزارش مالی واحد ${curr.persianName} (${curr.code})", style = ArianaTypography.SectionHeading)
                            RevenueCard(row, "")
                            AdminRow("تعداد سفارشات لغوشده", row.cancelledCount.toString())

                            AdminRow("مجموع شارژهای ثبت‌شده", money(row.walletCreditsMinor))
                            AdminRow("مجموع برگشت به کیف پول", money(row.refundsMinor))
                            if (row.grossProfitMinor != null) {
                                AdminRow("هزینهٔ تحویل ثبت‌شده", money(row.recordedCostsMinor))
                                AdminRow("سود ناخالص", money(row.grossProfitMinor))
                                Text("سود ناخالص = فروش تکمیل‌شده منهای هزینهٔ تحویل؛ هزینه‌های عمومی یا سفارش‌های لغوشده در آن حساب نشده‌اند.", style = ArianaTypography.Caption)
                            } else if (row.completedCount == 0L) {
                                Text("سود ناخالص: هنوز سفارشی تکمیل نشده است.", style = ArianaTypography.Secondary)
                            } else {
                                val missingCosts = row.completedCount - row.costedCount
                                Text("سود ناخالص نامشخص است: هزینهٔ تحویل $missingCosts سفارش تکمیل‌شده ثبت نشده. هزینه را در جزئیات همان سفارش وارد کنید.", style = ArianaTypography.Secondary)
                            }
                        }
                    }
                }
            }
        }
        item { SecondaryButton(text = "تازه‌سازی گزارش", onClick = { refresh++ }) }
    }
}

@Composable
private fun <T> AdminReportList(
    emptyLabel: String,
    load: suspend (ReportCursor?) -> AdminReportPage<T>,
    rowKey: (T) -> String,
    displayRow: @Composable (T) -> Unit
) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<T>>(emptyList()) }
    var cursor by remember { mutableStateOf<ReportCursor?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    suspend fun retrieve(replace: Boolean) {
        isLoading = true
        failed = false
        try {
            val result = load(if (replace) null else cursor)
            rows = if (replace) result.rows else (rows + result.rows).distinctBy(rowKey)
            cursor = result.nextCursor
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
            if (replace) { rows = emptyList(); cursor = null }
        } finally {
            isLoading = false
        }
    }
    LaunchedEffect(Unit) { retrieve(replace = true) }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SecondaryButton(text = "تازه‌سازی", enabled = !isLoading, onClick = {
                if (!isLoading) { isLoading = true; scope.launch { retrieve(replace = true) } }
            })
        }
        items(rows, key = rowKey) { row -> displayRow(row) }
        when {
            isLoading -> item { LoadingState() }
            failed -> item { ErrorState("این بخش از سرور دریافت نشد. لطفاً دوباره تلاش کنید.") }
            rows.isEmpty() -> item { Text(emptyLabel, style = ArianaTypography.Secondary) }
        }
        if (cursor != null && !isLoading) item {
            SecondaryButton(text = "مشاهدهٔ موارد قدیمی‌تر", onClick = {
                if (!isLoading) { isLoading = true; scope.launch { retrieve(replace = false) } }
            })
        }
    }
}

@Composable
internal fun AdminFulfillmentCostCard(adminId: String, order: Order) {
    DocumentedCost(orderId=order.id,fixedCurrency=order.currency.code)
    var current by remember(adminId, order.id) { mutableStateOf<Long?>(null) }
    var draft by remember(adminId, order.id) { mutableStateOf("") }
    var loading by remember(adminId, order.id) { mutableStateOf(true) }
    var loaded by remember(adminId, order.id) { mutableStateOf(false) }
    var retry by remember(adminId, order.id) { mutableIntStateOf(0) }
    var error by remember(adminId, order.id) { mutableStateOf<String?>(null) }
    var saved by remember(adminId, order.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun displayCost(minor: Long?) = minor?.let {
        BigDecimal.valueOf(it, if (order.currency == Currency.USD) 2 else 0).stripTrailingZeros().toPlainString()
    }.orEmpty()
    LaunchedEffect(adminId, order.id, retry) {
        loading = true
        error = null
        try {
            current = AdminReportingRemote.currentCost(adminId, order.id)
            draft = displayCost(current)
            loaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            loaded = false
            error = "هزینه از سرور دریافت نشد. دسترسی مدیر و تأیید دومرحله‌ای را بررسی کنید."
        } finally {
            loading = false
        }
    }
    Surface(shape = RoundedCornerShape(16.dp), color = ArianaColors.Surface, border = BorderStroke(1.dp, ArianaColors.Border)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("هزینهٔ تحویل سفارش", style = ArianaTypography.SectionHeading)
            Text("هزینهٔ واقعی تحویل را به همان ارز سفارش وارد کنید. این ثبت، موجودی مشتری را تغییر نمی‌دهد.", style = ArianaTypography.Secondary)
            error?.let { ErrorState(it) }
            if (!loaded) {
                if (loading) LoadingState() else SecondaryButton(text = "تازه‌سازی هزینه", onClick = { retry++ })
            } else {
                val parsedCost = parseReportingCost(draft, order.currency)
                AppTextField(
                    value = draft,
                    onValueChange = { if (!loading) { draft = it; saved = false } },
                    label = "هزینهٔ تحویل (${order.currency.symbolLabel})",
                    placeholder = "مبلغ واقعی"
                )
                PrimaryButton(
                    text = "ثبت هزینه",
                    enabled = !loading && parsedCost != null && parsedCost != current,
                    isLoading = loading,
                    testTag = "admin_save_fulfillment_cost",
                    onClick = {
                        if (!loading && parsedCost != null && parsedCost != current) {
                            loading = true
                            error = null
                            scope.launch {
                                try {
                                    current = AdminReportingRemote.saveCost(adminId, order.id, parsedCost, current)
                                    draft = displayCost(current)
                                    saved = true
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    loaded = false
                                    error = "ثبت هزینه تأیید نشد. آخرین مقدار را از سرور بگیرید و دوباره امتحان کنید."
                                } finally {
                                    loading = false
                                }
                            }
                        }
                    }
                )
                if (saved) Text("هزینه در سرور ثبت شد.", style = ArianaTypography.Secondary, modifier = Modifier.testTag("cost_saved"))
            }
        }
    }
}
