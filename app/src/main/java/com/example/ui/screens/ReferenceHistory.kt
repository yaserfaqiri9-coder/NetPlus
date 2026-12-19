package com.example.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaTypography
import com.example.ui.ArianaAppUiState
import com.example.ui.components.*
import com.example.ui.AuthUiState
import java.util.Calendar
import java.util.Date
import java.text.DateFormat

@Composable
internal fun DaySelector(title:String, value:Long?, change:(Long?)->Unit, modifier:Modifier,
                         zone: java.util.TimeZone = java.util.TimeZone.getDefault()) {
    val context=LocalContext.current
    OutlinedButton(modifier = modifier.heightIn(min = 48.dp), onClick = {
        val date=Calendar.getInstance(zone)
        if(value!=null)date.timeInMillis=value
        val dialog=DatePickerDialog(context,{ _,year,month,day ->
            date.clear();date.set(year,month,day);change(date.timeInMillis)
        },date.get(Calendar.YEAR),date.get(Calendar.MONTH),date.get(Calendar.DAY_OF_MONTH))
        dialog.setButton(DatePickerDialog.BUTTON_NEUTRAL,"پاک کردن"){ _,_-> change(null) }
        dialog.show()
    }) {
        Text(value?.let { DateFormat.getDateInstance(DateFormat.SHORT).apply { timeZone = zone }.format(Date(it)) } ?: title)
    }
}

@Composable
internal fun HistoryPage(state:ArianaAppUiState,back:()->Unit,home:(()->Unit)?) {
    var number by rememberSaveable{mutableStateOf("")};var query by rememberSaveable{mutableStateOf("")}
    var start by rememberSaveable{mutableStateOf<Long?>(null)};var end by rememberSaveable{mutableStateOf<Long?>(null)}
    var findNumber by rememberSaveable{mutableStateOf("")};var findText by rememberSaveable{mutableStateOf("")}
    var first by rememberSaveable{mutableStateOf<Long?>(null)};var until by rememberSaveable{mutableStateOf<Long?>(null)}
    val owner=(state.authState as? AuthUiState.Authenticated)?.user?.id.orEmpty()
    val recipients=state.userOrders.filter { it.userId == owner }.associate{it.orderNumber to com.example.domain.model.AfghanPhoneUtils.toAsciiDigits(it.recipientId)}
    val cachedFiltered=state.userLedger.filter{tx->
        tx.userId == owner && (first?.let{tx.createdAtEpochMs>=it}?:true) && (until?.let{tx.createdAtEpochMs<it}?:true) &&
        (findNumber.isBlank()||recipients[tx.referenceId]?.contains(findNumber)==true) &&
        (findText.isBlank()||listOf(tx.referenceId,tx.notes,tx.amountMinor.toString()).any{it.contains(findText,true)})
    }
    val params=mapOf("user_id" to owner,"q" to findText,"recipient" to findNumber,
        "from" to (first?.let{kotlin.time.Instant.fromEpochMilliseconds(it).toString()}?:""),
        "until" to (until?.let{kotlin.time.Instant.fromEpochMilliseconds(it).toString()}?:""))
    val page=rememberBusinessWindow(state,Pair("ledger",params),cachedFiltered){source,cursor->source.ledger(params,cursor)}
    val filtered=page.rows
    var expanded by rememberSaveable { mutableStateOf(false) }
    val active = findNumber.isNotBlank() || findText.isNotBlank() || first != null || until != null
    val invalidRange = start != null && end != null && requireNotNull(start) > requireNotNull(end)
    Column(Modifier.fillMaxSize().background(ArianaColors.Background).safeDrawingPadding().imePadding()) {
        CustomerHeader("تاریخچه", back) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "بستن" else if (active) "فیلتر فعال" else "جستجو و فیلتر")
            }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
            .padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!state.isOnline) CustomerOffline(state.localPrefs.lastSyncEpochMs)
            if (expanded) CustomerGroup {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppTextField(query, { query = it.take(100) }, "شماره پیگیری یا توضیحات", testTag = "ledger_search")
                    AppTextField(number, { number = it.take(32) }, "شماره دریافت‌کننده",
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DaySelector("از تاریخ", start, { start = it }, Modifier.weight(1f))
                        DaySelector("تا تاریخ", end, { end = it }, Modifier.weight(1f))
                    }
                    if (invalidRange) Text("تاریخ پایان نمی‌تواند قبل از شروع باشد.", color = ArianaColors.Error)
                    PrimaryButton("نمایش نتیجه", {
                        findNumber = com.example.domain.model.AfghanPhoneUtils.toAsciiDigits(number.trim())
                        findText = query.trim()
                        first = start
                        until = end?.let { Calendar.getInstance().apply { timeInMillis = it; add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis }
                        expanded = false
                    }, enabled = !invalidRange)
                }
            }
            if (active || expanded) TextButton(onClick = {
                number = ""; query = ""; findNumber = ""; findText = ""
                first = null; until = null; start = null; end = null; expanded = false
            }) { Text("پاک کردن فیلترها") }
            CustomerPageControls(page)
            if (filtered.isEmpty() && !page.loading && page.error == null) {
                CustomerEmpty(if (active) "نتیجه‌ای پیدا نشد" else "تراکنشی ثبت نشده است",
                    if (active) "فیلترها را تغییر دهید." else "شارژ، خرید و برگشت وجه را اینجا می‌بینید.",
                    Icons.AutoMirrored.Outlined.ReceiptLong)
            } else if (filtered.isNotEmpty()) CustomerGroup {
                filtered.forEachIndexed { index, tx ->
                    if (index > 0) HorizontalDivider(color = ArianaColors.Divider)
                    key(tx.id) { TransactionRow(tx) }
                }
            }
        }
    }
}
