package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.remote.JahanApi
import com.example.domain.model.Currency
import com.example.domain.model.formatReportingMoney
import com.example.ui.ArianaAppUiState
import com.example.ui.components.*
import com.example.ui.theme.ArianaColors
import io.ktor.http.HttpMethod
import io.ktor.http.Parameters
import io.ktor.http.formUrlEncode
import java.math.BigInteger
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
private data class LedgerTotal(val currency: String, val credit: String, val debit: String, val count: String)

private val kabulZone get() = TimeZone.getTimeZone("Asia/Kabul")

private fun dayAtKabul(offset: Int, clock: Long = System.currentTimeMillis()): Long =
    Calendar.getInstance(kabulZone, Locale.US).apply {
        timeInMillis = clock
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_MONTH, offset)
    }.timeInMillis

// Both calls use the same half-open interval. Never total a cached or paginated window.
@Composable
internal fun CustomerFinanceReport(state: ArianaAppUiState, owner: String, back: () -> Unit,
                                   charge: () -> Unit, history: () -> Unit) {
    var selected by rememberSaveable(owner) { mutableIntStateOf(2) }
    var start by rememberSaveable(owner) { mutableStateOf<Long?>(dayAtKabul(-29)) }
    var end by rememberSaveable(owner) { mutableStateOf<Long?>(dayAtKabul(0)) }
    val formatter = remember { SimpleDateFormat("yyyy/MM/dd", Locale.US).apply { timeZone = kabulZone } }
    Page("گزارش مالی", back) {
        if (!state.isOnline) CustomerOffline(state.localPrefs.lastSyncEpochMs)
        StoreFilters(listOf("امروز", "۷ روز", "۳۰ روز", "دلخواه"), selected) { index ->
            selected = index
            if (index < 3) {
                val today = dayAtKabul(0)
                start = dayAtKabul(listOf(0, -6, -29)[index], today)
                end = today
            }
        }
        if (selected == 3) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DaySelector("از تاریخ", start, { start = it }, Modifier.weight(1f), kabulZone)
                DaySelector("تا تاریخ", end, { end = it }, Modifier.weight(1f), kabulZone)
            }
        }
        val first = start
        val last = end
        when {
            first == null || last == null -> CustomerLabel("هر دو تاریخ را انتخاب کنید.")
            first > last -> CustomerLabel("تاریخ پایان نمی‌تواند پیش از شروع باشد.", color = ArianaColors.Error)
            else -> {
                CustomerLabel("از " + formatter.format(Date(first)) + " تا " + formatter.format(Date(last)) + " · کابل",
                    Modifier.padding(vertical = 10.dp), color = ArianaColors.TextSecondary)
                key(owner, first, last) { ReportPeriod(state, owner, first, dayAtKabul(1, last)) }
            }
        }
        TextButton(onClick = history) { CustomerLabel("مشاهده تراکنش‌ها", color = LinkBlue) }
        TextButton(enabled = state.isOnline && !state.actionInProgress, onClick = charge) {
            CustomerLabel("افزایش موجودی", color = LinkBlue)
        }
    }
}

@Composable
private fun ReportPeriod(state: ArianaAppUiState, owner: String, first: Long, until: Long) {
    val range = mapOf("from" to Instant.fromEpochMilliseconds(first).toString(),
        "until" to Instant.fromEpochMilliseconds(until).toString())
    val params = range + ("user_id" to owner)
    val cached = state.userLedger.filter { it.userId == owner && it.createdAtEpochMs >= first && it.createdAtEpochMs < until }
    val page = rememberBusinessWindow(state, Pair("report", params), cached) { source, cursor ->
        source.ledger(params, cursor)
    }
    val source = LocalBusinessPages.current
    val changes = source?.changes?.collectAsState()?.value
    var retry by remember { mutableIntStateOf(0) }
    var totals by remember(state.isOnline, source, changes, retry) { mutableStateOf<List<LedgerTotal>?>(null) }
    var failed by remember(state.isOnline, source, changes, retry) { mutableStateOf(false) }
    LaunchedEffect(state.isOnline, source, changes, retry, state.actionInProgress) {
        if (!state.isOnline || source == null || state.actionInProgress) return@LaunchedEffect
        try {
            failed = false
            JahanApi.awaitInitialization()
            val session = checkNotNull(JahanApi.currentSessionOrNull())
            check(session.user.id == owner)
            val query = Parameters.build { range.forEach { (key, value) -> append(key, value) } }.formUrlEncode()
            val result = JahanApi.request(HttpMethod.Get, "/api/ledger-summary?$query").decodeList<LedgerTotal>()
            check(session.sessionId == JahanApi.currentSessionOrNull()?.sessionId)
            check(result.map { it.currency }.distinct().size == result.size)
            check(result.all { total -> Currency.entries.any { it.code == total.currency } &&
                listOf(total.credit, total.debit, total.count).all { it.matches(Regex("[0-9]{1,50}")) } })
            totals = result
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    val rows = totals
    when {
        !state.isOnline || source == null -> CustomerLabel("جمع کامل به اتصال با دفتر مالی نیاز دارد.",
            color = ArianaColors.TextSecondary)
        failed -> TextButton(onClick = { retry++; page.refresh() }) { Text("دریافت دوبارهٔ جمع تراکنش‌ها") }
        rows == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
        else -> rows.forEach { total ->
            val currency = Currency.entries.single { it.code == total.currency }
            Paper(Modifier.padding(bottom = 10.dp)) {
                InfoLine(currency.persianName, total.count + " تراکنش", strongLabel = true)
                HorizontalDivider(color = ArianaColors.Divider)
                InfoLine("جمع ورود", formatReportingMoney(BigInteger(total.credit), currency), true, ArianaColors.Success)
                InfoLine("جمع خروج", formatReportingMoney(BigInteger(total.debit), currency), true)
            }
        }
    }
    CustomerLabel("ریز تراکنش‌ها", Modifier.padding(vertical = 10.dp), size = 16, bold = true)
    if (page.rows.isNotEmpty()) CustomerGroup {
        page.rows.filter { it.userId == owner && it.createdAtEpochMs >= first && it.createdAtEpochMs < until }.forEachIndexed { i, tx ->
            if (i > 0) HorizontalDivider(color = ArianaColors.Divider)
            key(tx.id) { TransactionRow(tx) }
        }
    } else if (!page.loading && page.error == null) {
        CustomerLabel(if (state.isOnline) "در این بازه تراکنشی ثبت نشده است." else "در این بازه تراکنشی روی دستگاه نیست.")
    }
    CustomerPageControls(page)
}
