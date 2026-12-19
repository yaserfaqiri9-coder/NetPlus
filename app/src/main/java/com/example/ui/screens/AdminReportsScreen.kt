package com.example.ui.screens
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.sp
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.serialization.json.*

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
fun AdminReportsScreen(state: ArianaAppUiState, onBack: () -> Unit, initialTab: Int = 0) {
    val admin = (state.authState as? AuthUiState.Authenticated)?.user?.takeIf {
        it.role == UserRole.ADMIN && it.isActive
    }
    Column(
        Modifier.fillMaxSize().background(ArianaColors.Background).statusBarsPadding().navigationBarsPadding()
    ) {
        AdminPanelHeader("گزارش‌ها", onBack)
        when {
            admin == null -> Box(Modifier.padding(16.dp)) { ErrorState("شما اجازه دسترسی به گزارش‌ها را ندارید.") }
            state.backendMode != BackendMode.LiveSupabase -> Box(Modifier.padding(16.dp)) {
                ErrorState("گزارش مالی فقط از سرور اصلی این نسخه دریافت می‌شود. هیچ دادهٔ نمونه در این گزارش نمایش داده نمی‌شود.")
            }
            !state.isOnline -> Column(Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal)) {
                OfflineIndicator(lastSyncEpochMs = state.localPrefs.lastSyncEpochMs)
                ErrorState("برای دریافت گزارش معتبر از سرور، به اینترنت وصل شوید.")
            }
            else -> key(admin.id) { LiveAdminReports(admin.id, initialTab) }
        }
    }
}

@Composable
private fun LiveAdminReports(adminId: String, initialTab: Int) {
    val tabs = listOf("فروش", "تراکنش‌ها", "فعالیت‌ها")
    var tab by rememberSaveable(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    Column(Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal)) {
        SegmentedControl(options = tabs, selectedIndex = tab, onSelect = { tab = it })
        Spacer(Modifier.height(12.dp))
    }
    when (tab) {
        0 -> FinanceSummaryTab(adminId, liveWeek = true)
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
    "CUSTOMER_CURRENCY_CHANGED" -> "تغییر ارز حساب مشتری"
    "TREASURY_POST" -> "ثبت سند صندوق"
    "COST_DOCUMENT" -> "ثبت سند هزینه"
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

internal data class SalesDay(val day: String, val amount: java.math.BigInteger, val count: Long)

internal fun parseSalesWeek(raw: String): Map<Currency, List<SalesDay>> {
    val rows = Json.parseToJsonElement(raw).jsonArray.map { it.jsonObject }
    require(rows.size == 21)
    val result = Currency.entries.associateWith { currency ->
        rows.filter { it.getValue("currency").jsonPrimitive.content == currency.code }.map { row ->
            val day = row.getValue("day").jsonPrimitive.content
            require(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(day))
            val amount = row.getValue("amount").jsonPrimitive.content.toBigInteger()
            val count = row.getValue("count").jsonPrimitive.long
            require(amount.signum() >= 0 && count >= 0)
            SalesDay(day, amount, count)
        }.also { week ->
            require(week.size == 7 && week.zipWithNext().all { (earlier, later) -> earlier.day < later.day })
        }
    }
    require(result.values.map { week -> week.map { it.day } }.distinct().size == 1)
    return result
}

@Composable
private fun rememberSalesWeek(adminId: String?, refresh: Int = 0): Map<Currency, List<SalesDay>>? {
    var value by remember(adminId, refresh) { mutableStateOf<Map<Currency, List<SalesDay>>?>(null) }
    LaunchedEffect(adminId, refresh) {
        if (adminId == null) return@LaunchedEffect
        try {
            val client = requireNotNull(JahanConfig.client)
            client.awaitInitialization()
            check(client.currentUserOrNull()?.id == adminId)
            value = parseSalesWeek(client.rpc("admin_sales_week").data)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { value = emptyMap() }
    }
    return value
}

@Composable
private fun SalesGraph(week: List<SalesDay>, modifier: Modifier, bars: Boolean) {
    val max = week.maxOf { it.amount }.max(java.math.BigInteger.ONE).toDouble()
    androidx.compose.foundation.Canvas(modifier) {
        val step = (size.width - 16f) / (week.size - 1)
        val bottom = size.height - 8f
        val points = week.mapIndexed { i, amount ->
            androidx.compose.ui.geometry.Offset(8f + i * step, bottom - (amount.amount.toDouble() / max * (bottom - 8f)).toFloat())
        }
        if (bars) {
            val column = size.width / week.size
            points.forEachIndexed { i, point ->
                val top = point.y.coerceAtMost(bottom - 2f)
                drawRoundRect(if (i == week.lastIndex) PanelBlue else Color(0xFFB9D2FD),
                    topLeft = androidx.compose.ui.geometry.Offset(column * (i + .17f), top),
                    size = androidx.compose.ui.geometry.Size(column * .66f, bottom - top),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()))
            }
        } else {
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(points.first().x, points.first().y)
                points.zipWithNext().forEach { (a,b) ->
                    cubicTo(a.x + step * .5f, a.y, b.x - step * .5f, b.y, b.x, b.y)
                }
            }
            drawPath(path, Color(0xFFB1F3FF), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            path.lineTo(points.last().x, bottom); path.lineTo(points.first().x, bottom); path.close()
            drawPath(path, Brush.verticalGradient(listOf(Color(0x66B2F6FF), Color.Transparent)))
            drawCircle(Color.White, 3.dp.toPx(), points.last())
        }
    }
}

@Composable
internal fun DashboardSalesByCurrency(adminId: String?, onReports: () -> Unit = {}) {
    var selected by rememberSaveable { mutableStateOf(Currency.AFN) }
    val weeks = rememberSalesWeek(adminId)
    val week = weeks?.get(selected)
    val fallback = rememberFinanceSummary(adminId?.takeIf { weeks?.isEmpty() == true })
    val total = fallback.rows?.firstOrNull { it.unit == selected }
    Surface(Modifier.fillMaxWidth().clickable(onClick = onReports), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.background(Brush.horizontalGradient(listOf(Color(0xFF146DF4), Color(0xFF0736BF))))
            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (week == null) "فروش تکمیل‌شده" else "فروش امروز", color = Color.White, style = ArianaTypography.BodyMedium)
                Text("گزارش فروش  ‹", color = Color.White, style = ArianaTypography.BodyMedium)
            }
            when {
                adminId == null -> Text("برای دیدن فروش به اینترنت وصل شوید.", color = Color.White)
                fallback.error -> Text("گزارش فروش دریافت نشد.", color = Color.White)
                week == null && total == null -> Text("در حال دریافت…", color = Color.White)
                else -> {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val amount = week?.last()?.amount ?: requireNotNull(total).completedSalesMinor.toBigInteger()
                            Text(formatReportingMoney(amount, selected), color = Color.White,
                                style = ArianaTypography.ScreenTitle.copy(fontSize = 23.sp, lineHeight = 33.sp))
                            if (week != null) {
                                val previous = week[5].amount
                                val percent = if (previous.signum() > 0) (amount - previous).abs() * 100.toBigInteger() / previous else null
                                val text = when {
                                    amount == previous -> "برابر با دیروز"
                                    percent == null || percent.signum() == 0 -> "دیروز " + formatReportingMoney(previous, selected)
                                    amount > previous -> "$percent٪ بیشتر از دیروز"
                                    else -> "$percent٪ کمتر از دیروز"
                                }
                                Text(text, color = Color.White, style = ArianaTypography.Caption)
                            }
                        }
                        if (week != null) SalesGraph(week, Modifier.fillMaxWidth(.35f).height(60.dp), false)
                    }
                }
            }
            if (adminId != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Currency.entries.forEach { curr ->
                    TextButton(onClick = { selected = curr }, modifier = Modifier.weight(1f)
                        .background(if (curr == selected) Color.White.copy(alpha = .22f) else Color.Transparent, RoundedCornerShape(12.dp))) {
                        Text(curr.symbolLabel, color = Color.White, style = ArianaTypography.BodyMedium)
                    }
                }
            }
        }
    }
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
    liveWeek: Boolean = false,
    fetch: suspend (String) -> List<FinancialSummaryRow> = AdminReportingRemote::summary
) {
    var refresh by remember { mutableIntStateOf(0) }
    val load = rememberFinanceSummary(adminId, refresh, fetch)
    val weekly = rememberSalesWeek(adminId.takeIf { liveWeek }, refresh)
    var selected by rememberSaveable(adminId) { mutableStateOf("AFN") }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {

        when {
            load.error -> item { ErrorState("گزارش دریافت نشد. اتصال و دسترسی مدیر را بررسی کنید.") }
            load.rows == null -> item { LoadingState() }
            load.rows.isEmpty() -> item { Text("هنوز گزارشی ثبت نشده است.") }
            else -> {
                item {
                    Text(
                        "تا ${formatFinancialSummaryTime(load.rows.first().asOf)} به وقت دستگاه. جمع هر ارز جدا است؛ شارژ کیف پول فروش نیست.",
                        style = ArianaTypography.Secondary
                    )
                }
                val current = load.rows.firstOrNull { it.currency == selected } ?: load.rows.first()
                if (load.rows.size > 1) item {
                    SegmentedControl(load.rows.map { it.unit.symbolLabel }, load.rows.indexOf(current), { selected = load.rows[it].currency })
                }
                weekly?.get(current.unit)?.let { week ->
                    item {
                        AdminPanelGroup {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("فروش هفت روز اخیر", style = ArianaTypography.Secondary)
                                Text(formatReportingMoney(week.sumOf { it.amount }, current.unit), style = ArianaTypography.ScreenTitle)
                                SalesGraph(week, Modifier.fillMaxWidth().height(112.dp), true)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("امروز", style = ArianaTypography.Caption)
                                    Text("شش روز پیش", style = ArianaTypography.Caption)
                                }
                                AdminRow("سفارش تکمیل‌شده", week.sumOf { it.count }.toString())
                            }
                        }
                    }
                }
                item(key = current.currency) {
                    val row = current
                    val curr = row.unit
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ArianaColors.Surface,
                        border = BorderStroke(1.dp, ArianaColors.Border)
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            fun money(amount: String) = formatReportingMoney(amount.toBigInteger(), curr)
                            Text("${curr.persianName} · ${curr.code}", style = ArianaTypography.SectionHeading)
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
    var query by rememberSaveable { mutableStateOf("") }
    val visible = rows.filter { row ->
        val text = when (row) {
            is AdminReportLedgerRow -> listOf(row.description, row.reference, row.currency).joinToString(" ")
            is AdminReportAuditRow -> listOf(adminFinanceAuditLabel(row.action), row.actorName, row.details).joinToString(" ")
            else -> ""
        }
        text.contains(query.trim(), ignoreCase = true)
    }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SecondaryButton(text = "تازه‌سازی", enabled = !isLoading, onClick = {
                if (!isLoading) { isLoading = true; scope.launch { retrieve(replace = true) } }
            })
        }
        item { AppTextField(query, { query = it.take(100) }, "", "جستجو در موارد دریافت‌شده") }
        items(visible, key = rowKey) { row -> displayRow(row) }
        when {
            isLoading -> item { LoadingState() }
            failed -> item { ErrorState("این بخش از سرور دریافت نشد. لطفاً دوباره تلاش کنید.") }
            rows.isEmpty() -> item { Text(emptyLabel, style = ArianaTypography.Secondary) }
            visible.isEmpty() -> item { Text("در موارد دریافت‌شده نتیجه‌ای پیدا نشد.", style = ArianaTypography.Secondary) }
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
