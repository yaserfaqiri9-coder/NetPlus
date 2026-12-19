package com.example.ui.screens

import com.example.ui.theme.JahanStyle

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.text.input.KeyboardType
import com.example.ui.components.AppTextField
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SecondaryButton
import com.example.ui.components.LoadingState
import com.example.ui.components.ErrorState
import com.example.ui.components.SegmentedControl
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaTypography
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.remote.JahanApi
import com.example.domain.model.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.text.SimpleDateFormat
import java.util.UUID

/** Kabul calendar boundaries, including Android API 24/25 without a desugaring dependency. */
internal fun treasuryPeriodStart(period: String, nowMillis: Long = System.currentTimeMillis()): String? {
 if(period !in listOf("روزانه","ماهانه")) return null
 val calendar=Calendar.getInstance(TimeZone.getTimeZone("Asia/Kabul"),Locale.US).apply {
  timeInMillis=nowMillis
  if(period=="ماهانه") set(Calendar.DAY_OF_MONTH,1)
  set(Calendar.HOUR_OF_DAY,0);set(Calendar.MINUTE,0);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0)
 }
 return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'",Locale.US).apply {
  timeZone=TimeZone.getTimeZone("UTC")
 }.format(calendar.time)
}

internal data class TreasuryFilters(
    val customer: String = "", val manager: String = "", val kind: String = "", val amount: String = ""
)

internal fun treasuryReportArgs(currency: Currency, period: String, offset: Int, filters: TreasuryFilters) =
    buildJsonObject {
        put("p_currency", currency.code)
        put("p_offset", offset)
        put("p_from", treasuryPeriodStart(period))
        put("p_to", JsonNull)
        put("p_customer", filters.customer.trim().ifBlank { null })
        put("p_manager", filters.manager.trim().ifBlank { null })
        put("p_kind", filters.kind.ifBlank { null })
        put("p_amount", if (filters.amount.isBlank()) null else
            requireNotNull(parseCurrencyInputToMinor(filters.amount, currency)).toString())
    }

internal fun parseTreasuryReport(raw: String, currency: Currency): JsonObject =
    Json.parseToJsonElement(raw).jsonObject.also { report ->
        require(report["currency"]?.jsonPrimitive?.content == currency.code)
        require(report["opened"]?.jsonPrimitive?.booleanOrNull != null)
        require(report["balance"]?.jsonPrimitive?.longOrNull?.let { it >= 0 } == true)
        require(report.getValue("entries").jsonArray.all { entry ->
            val row = entry.jsonObject
            row["currency"]?.jsonPrimitive?.content == currency.code &&
                row["id"]?.jsonPrimitive?.contentOrNull != null && row["kind"]?.jsonPrimitive?.contentOrNull != null
        })
    }

internal fun treasuryMinor(input: String, currency: Currency, opened: Boolean): Long? {
    val normalized = AfghanPhoneUtils.toAsciiDigits(input.trim()).replace('٫', '.')
    if (!opened && (normalized == "0" || currency == Currency.USD && normalized in setOf("0.0", "0.00"))) return 0L
    return parseCurrencyInputToMinor(normalized, currency)
}

internal fun treasuryFundArgs(currency: Currency, opened: Boolean, amount: String, document: String, note: String, key: String) =
    buildJsonObject {
        require(document.trim().length in 1..200 && note.trim().length in 1..500)
        put("p_currency", currency.code)
        put("p_kind", if (opened) "funding" else "opening")
        // Bind an exact bigint through the JSON/JavaScript API, including large toman values.
        put("p_amount", requireNotNull(treasuryMinor(amount, currency, opened)).toString())
        put("p_document", document.trim())
        put("p_reason", note.trim())
        put("p_key", key)
    }

private val treasuryKinds = mapOf("opening" to "افتتاحیه", "funding" to "تأمین اعتبار",
    "allocation" to "تخصیص به مشتری", "return" to "برگشت از مشتری", "correction" to "اصلاح سند")

@Composable
fun TreasuryPanel(initialCurrency: Currency = Currency.AFN, onBack: () -> Unit = {}) {
    var selected by rememberSaveable(initialCurrency) { mutableStateOf(initialCurrency) }
    var writing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(ArianaColors.Background).statusBarsPadding().navigationBarsPadding()) {
        AdminPanelHeader("صندوق اصلی", onBack)
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            SegmentedControl(Currency.entries.map { it.symbolLabel }, selected.ordinal, { if (!writing) selected = Currency.entries[it] })
        }
        // Isolate all report state, cached filters, drafts and requests for this currency.
        key(selected) { TreasuryBook(selected, writing) { writing = it } }
    }
}

@Composable
internal fun TreasuryBook(currency: Currency, busy: Boolean, customerId:String?=null,customerName:String="",changed:()->Unit={},setBusy: (Boolean) -> Unit) {
    var period by rememberSaveable { mutableStateOf("مجموع") }
    var offset by remember { mutableIntStateOf(0) }
    val initial=if(customerId==null) TreasuryFilters() else TreasuryFilters(customer=customerId,kind="allocation")
    var filters by remember { mutableStateOf(initial) }
    var refresh by remember { mutableIntStateOf(0) }
    var report by remember(period, offset, filters, refresh) { mutableStateOf<JsonObject?>(null) }
    var loadFailed by remember(period, offset, filters, refresh) { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var form by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var document by rememberSaveable { mutableStateOf("") }
    var reason by rememberSaveable { mutableStateOf("") }
    var requestKey by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var correcting by rememberSaveable { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun money(value: JsonElement?) = value?.jsonPrimitive?.longOrNull?.let { formatCurrencyAmount(it, currency) } ?: "—"
    fun closeForm() {
        form = ""; correcting = false; confirming = false; amount = ""; document = ""; reason = ""
        requestKey = UUID.randomUUID().toString()
    }
    LaunchedEffect(period, offset, filters, refresh) {
        try {
            val result = JahanApi.rpc("jahan_treasury_report", treasuryReportArgs(currency, period, offset, filters))
            report = parseTreasuryReport(result.data, currency)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { loadFailed = true }
    }
    val data = report
    if (data == null) {
        if (loadFailed) Column(Modifier.padding(16.dp)) {
            ErrorState("دریافت دفتر ${currency.symbolLabel} ممکن نشد. اتصال و فیلترها را بررسی کنید.")
            SecondaryButton("تلاش دوباره", { refresh++ })
            if (customerId==null && filters != TreasuryFilters()) TextButton(onClick = { filters = TreasuryFilters(); offset = 0 }) { Text("پاک کردن فیلترها") }
        } else LoadingState()
        return
    }
    val opened = data.getValue("opened").jsonPrimitive.boolean
    val entries = data.getValue("entries").jsonArray.map { it.jsonObject }
    val reversal = entries.firstOrNull { it["id"]?.jsonPrimitive?.content == form }
    val operation = if (opened) "تأمین اعتبار" else "ثبت موجودی اول دوره"
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (message.isNotBlank() && form.isEmpty()) Text(message, style = ArianaTypography.BodyMedium)
        if(customerId!=null){
            Text(customerName,style=ArianaTypography.SectionHeading)
            Text("شارژ را انتخاب کنید. برگشت، مبلغ همان سند را از کیف پول به صندوق برمی‌گرداند.")
        } else {
        AdminPanelGroup {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("اعتبار قابل تخصیص · " + currency.code, style = ArianaTypography.Secondary)
                Text(money(data["balance"]), style = ArianaTypography.ScreenTitle)
                if (!opened) Text("برای شروع، موجودی اول دورهٔ این ارز را ثبت کنید.", style = ArianaTypography.Secondary)
            }
        }
        PrimaryButton(operation, { message = ""; form = "fund" }, enabled = !busy, testTag = "treasury_fund")
        AdminPanelGroup {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminRow("موجودی مشتریان", money(data["wallet_total"]))
                AdminRow("شارژهای در انتظار", data["pending_payments"]?.jsonPrimitive?.contentOrNull ?: "—")
            }
        }
        Text("گردش صندوق", style = ArianaTypography.SectionHeading)
        val periods = listOf("روزانه", "ماهانه", "مجموع")
        SegmentedControl(periods, periods.indexOf(period), { period = periods[it]; offset = 0 })
        AdminPanelGroup {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AdminRow("فروش تکمیل‌شده", money(data["sales"]))
                AdminRow("مفاد پس از مصارف", money(data["profit"]))
                if (data["profit"] == JsonNull) Text("بهای تحویل یا مصارف بعضی سفارش‌ها ثبت نشده است.", style = ArianaTypography.Secondary)
                data["totals"]?.jsonObject?.forEach { (kind, value) -> AdminRow(treasuryKinds[kind] ?: kind, money(value)) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { form = "filter" }) { Text("جستجوی اسناد") }
            TextButton(onClick = { refresh++ }) { Text("تازه‌سازی") }
        }
        if (customerId==null && filters != TreasuryFilters()) SecondaryButton("پاک کردن فیلترها", { filters = TreasuryFilters(); offset = 0 })
        }
        if (entries.isEmpty()) Text("سندی در این بازه پیدا نشد.", style = ArianaTypography.Secondary)
        entries.forEach { row ->
            val kind = row.getValue("kind").jsonPrimitive.content
            AdminPanelGroup {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AdminRow(treasuryKinds[kind] ?: kind, money(row["delta"]))
                    Text(row["reference"]?.jsonPrimitive?.content.orEmpty(), style = ArianaTypography.BodyMedium)
                    if(customerId==null){
                        AdminRow("پیش از ثبت", money(row["before_minor"]))
                        AdminRow("پس از ثبت", money(row["after_minor"]))
                    } else Text(row["created_at"]?.jsonPrimitive?.content.orEmpty().take(10))
                    if(row["reversed"]?.jsonPrimitive?.booleanOrNull==true) Text("برگشت داده شده")
                    else if (kind in listOf("opening","funding","allocation") && row["delta"]?.jsonPrimitive?.longOrNull != 0L)
                        Row {
                            if(kind=="allocation") TextButton(enabled=!busy,onClick={
                                correcting=true;message="";form=row.getValue("id").jsonPrimitive.content
                            }) { Text("اصلاح مبلغ") }
                            TextButton(enabled = !busy, onClick = { correcting=false;message = ""; form = row.getValue("id").jsonPrimitive.content }) { Text(if(customerId!=null)"برگشت اعتبار" else "لغو با سند معکوس", color = ArianaColors.Error) }
                        }
                }
            }
        }
        Row {
            if (offset > 0) TextButton(onClick = { offset -= 50 }) { Text("قبلی") }
            if (entries.size == 50) TextButton(onClick = { offset += 50 }) { Text("بعدی") }
        }
    }
    if (form == "filter") TreasurySearch(filters, currency, { closeForm() }) { filters = it; offset = 0; closeForm() }
    if (form != "fund" && reversal == null) return
    val funding = form == "fund"
    val minor = treasuryMinor(amount, currency, opened)
    val title = if (funding) operation else if(correcting) "اصلاح شارژ مشتری" else "برگشت سند"
    AlertDialog(
        onDismissRequest = { if (!busy) { if (confirming) confirming = false else closeForm() } },
        title = { Text((if (confirming) "تأیید " else "") + title + " · " + currency.symbolLabel) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (reversal != null) {
                    Text("مرجع: " + reversal["reference"]?.jsonPrimitive?.content.orEmpty())
                    Text("مبلغ سند: " + money(reversal["delta"]))
                    if(correcting) {
                        if(confirming) Text("مبلغ جایگزین: "+formatCurrencyAmount(requireNotNull(minor),currency))
                        else AppTextField(amount,{amount=it},"مبلغ صحیح به "+currency.symbolLabel,keyboardType=KeyboardType.Decimal)
                        Text("سند قبلی برگشت داده شده و مبلغ صحیح در یک عملیات ثبت می‌شود.")
                    }
                } else if (confirming) {
                    Text(formatCurrencyAmount(requireNotNull(minor), currency), style = ArianaTypography.SectionHeading)
                    Text("مرجع: $document")
                } else {
                    AppTextField(amount, { amount = it.take(32) }, "مبلغ به " + currency.symbolLabel,
                        keyboardType = if (currency == Currency.USD) KeyboardType.Decimal else KeyboardType.Number,
                        errorText = if (amount.isNotBlank() && minor == null) "مبلغ معتبر وارد کنید." else null, testTag = "treasury_amount")
                    AppTextField(document, { document = it.take(200) }, "شماره سند", testTag = "treasury_document")
                }
                if (confirming) Text("دلیل: $reason")
                else AppTextField(reason, { reason = it.take(500) }, "دلیل ثبت سند", singleLine = false, testTag = "treasury_reason")
                if (message.isNotBlank()) Text(message, color = ArianaColors.Error)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && reason.isNotBlank() && (!correcting || minor!=null && minor>0) && (!funding || minor != null && document.isNotBlank()), onClick = {
                if (submitting) return@TextButton
                if (!confirming) { confirming = true; return@TextButton }
                val payload = if (funding) treasuryFundArgs(currency, opened, amount, document, reason, requestKey)
                    else buildJsonObject { if(correcting) put("p_amount",requireNotNull(minor).toString()); put("p_entry", form); put("p_reason", reason.trim()); put("p_key", requestKey) }
                submitting = true
                setBusy(true)
                scope.launch {
                    try {
                        val result = JahanApi.rpc(if (funding) "jahan_treasury_fund" else if(correcting) "jahan_allocation_replace" else "jahan_treasury_reverse", payload)
                        UUID.fromString(Json.parseToJsonElement(result.data).jsonPrimitive.content)
                        closeForm(); message = "سند ${currency.symbolLabel} ثبت شد."
                        offset = 0; filters = initial; period = "مجموع"; refresh++;changed()
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) {
                        message = "ثبت تأیید نشد. پیش از تلاش دوباره، اسناد صندوق و شماره سند را بررسی کنید."
                        confirming = false
                    } finally { submitting = false; setBusy(false) }
                }
            }) { Text(if (busy) "در حال ثبت…" else if (confirming) "تأیید ثبت" else "بررسی سند") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { if (confirming) confirming = false else closeForm() }) { Text(if (confirming) "بازگشت" else "انصراف") } }
    )
}

@Composable
private fun TreasurySearch(current: TreasuryFilters, currency: Currency, onDismiss: () -> Unit, apply: (TreasuryFilters) -> Unit) {
    var draft by remember { mutableStateOf(current) }
    val choices = listOf("") + treasuryKinds.keys
    AlertDialog(onDismissRequest = onDismiss, title = { Text("جستجوی اسناد") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AppTextField(draft.customer, { draft = draft.copy(customer = it) }, "شناسه مشتری (اختیاری)")
            AppTextField(draft.manager, { draft = draft.copy(manager = it) }, "شناسه مدیر (اختیاری)")
            AppTextField(draft.amount, { draft = draft.copy(amount = it) }, "مبلغ دقیق به " + currency.symbolLabel, keyboardType = KeyboardType.Decimal)
            TextButton(onClick = { draft = draft.copy(kind = choices[(choices.indexOf(draft.kind) + 1) % choices.size]) }) {
                Text(treasuryKinds[draft.kind] ?: "همه عملیات")
            }
        }
    }, confirmButton = {
        TextButton(enabled = draft.amount.isBlank() || parseCurrencyInputToMinor(draft.amount, currency) != null,
            onClick = { apply(draft) }) { Text("اعمال فیلتر") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}


@Composable fun DocumentedCost(product:String?=null, orderId:String?=null, fixedCurrency:String?=null){
 var opened by remember{mutableStateOf(false)}
 TextButton(onClick={opened=true}){Text(if(product!=null)"قیمت خرید داخلی" else "مصارف مرتبط سفارش")}
 if(!opened)return
 var unit by remember{mutableStateOf(fixedCurrency?:"AFN")};var value by remember{mutableStateOf("")};var reference by remember{mutableStateOf("")};var prior by remember(unit){mutableStateOf<String?>(null)};var ready by remember(unit){mutableStateOf(false)};var error by remember{mutableStateOf("")};var key by rememberSaveable{mutableStateOf(UUID.randomUUID().toString())};val scope=rememberCoroutineScope()
 fun args(amount:Long?)=buildJsonObject{put("p_product",product);put("p_order",orderId);put("p_currency",unit);put("p_amount",amount);put("p_key",key);put("p_document",reference);put("p_previous",prior)}
 LaunchedEffect(unit){try{val data=Json.parseToJsonElement(JahanApi.rpc("jahan_cost",args(null)).data);val obj=data as? JsonObject;prior=obj?.get("id")?.jsonPrimitive?.contentOrNull;val minor=obj?.get("amount_minor")?.jsonPrimitive?.longOrNull;value=minor?.let{java.math.BigDecimal.valueOf(it,if(unit=="USD")2 else 0).toPlainString()}?:"";ready=true}catch(e:Exception){error="دریافت سند ممکن نشد."}}
 val amount=runCatching{java.math.BigDecimal(value.map{it.digitToIntOrNull()?.digitToChar()?:it}.joinToString("")).movePointRight(if(unit=="USD")2 else 0).longValueExact()}.getOrNull()
 AlertDialog(onDismissRequest={opened=false},title={Text(if(product!=null)"قیمت خرید خصوصی" else "مجموع مصارف مرتبط همین سفارش")},text={Column(Modifier.verticalScroll(rememberScrollState())){if(fixedCurrency==null)Row{Currency.entries.forEach{TextButton(onClick={unit=it.code}){Text(it.code)}}};OutlinedTextField(value,{value=it},shape = JahanStyle.ControlShape, colors = JahanStyle.fieldColors(), label={Text("مبلغ "+unit)});OutlinedTextField(reference,{reference=it},shape = JahanStyle.ControlShape, colors = JahanStyle.fieldColors(), label={Text("مرجع سند")});Text(error)}},confirmButton={TextButton(enabled=ready&&amount!=null&&amount>=0&&reference.trim().length>=2,onClick={ready=false;scope.launch{try{JahanApi.rpc("jahan_cost",args(amount));opened=false;key=UUID.randomUUID().toString()}catch(e:Exception){error="ثبت تأیید نشد. سند را دوباره بررسی کنید.";ready=true}}}){Text("ثبت سند")}},dismissButton={TextButton(onClick={opened=false}){Text("بستن")}})
}
