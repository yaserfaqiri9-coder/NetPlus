package com.example.ui.screens

import androidx.compose.foundation.layout.*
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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

// A reporting day starts in Kabul regardless of the device's time zone (API 24+).
internal fun treasuryStartUtc(period: String, nowMillis: Long = System.currentTimeMillis()): String? {
    if (period != "روزانه" && period != "ماهانه") return null
    val start = GregorianCalendar(TimeZone.getTimeZone("Asia/Kabul"), Locale.US).apply {
        timeInMillis = nowMillis
        if (period == "ماهانه") set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(start.time)
}

@Composable fun TreasuryPanel() {
 var show by rememberSaveable { mutableStateOf(false) }
 TextButton(onClick={show=!show}){Text(if(show)"بستن دفتر صندوق" else "صندوق اصلی و اسناد تخصیص اعتبار")}
 if(!show)return
 var unit by rememberSaveable{mutableStateOf("AFN")}; val currency=Currency.fromCode(unit)
 var period by rememberSaveable{mutableStateOf("مجموع")};var offset by remember{mutableIntStateOf(0)}
 var filter by remember{mutableStateOf(false)};var customer by remember{mutableStateOf("")};var manager by remember{mutableStateOf("")};var typ by remember{mutableStateOf("")};var exact by remember{mutableStateOf("")}
 var rep by remember(unit,period,offset){mutableStateOf<JsonObject?>(null)}
 var seq by remember{mutableIntStateOf(0)};var note by rememberSaveable{mutableStateOf("")};var doc by rememberSaveable{mutableStateOf("")};var amount by rememberSaveable{mutableStateOf("")}
 var err by remember{mutableStateOf("")};var confirm by remember{mutableStateOf("")};var busy by remember{mutableStateOf(false)}
 var key by rememberSaveable{mutableStateOf(UUID.randomUUID().toString())};val scope=rememberCoroutineScope()
 val money:(JsonElement?)->String={it?.jsonPrimitive?.longOrNull?.let{v->formatCurrencyAmount(v,currency)}?:"—"}
 val kindLabel=mapOf("opening" to "افتتاحیه","funding" to "تأمین اعتبار","allocation" to "تخصیص به مشتری","return" to "برگشت از مشتری","correction" to "اصلاح سند")
 val opened=rep?.get("opened")?.jsonPrimitive?.booleanOrNull==true
 val kind=if(opened)"funding" else "opening"
 val minor=if(!opened && amount.trim() in listOf("0","۰","٠")) 0L else parseCurrencyInputToMinor(amount,currency)
 LaunchedEffect(unit,period,offset,seq){
  try{
   val p=buildJsonObject{put("p_currency",unit);put("p_offset",offset);put("p_from",treasuryStartUtc(period));put("p_to",JsonNull);put("p_customer",customer.ifBlank{null});put("p_manager",manager.ifBlank{null});put("p_kind",typ.ifBlank{null});put("p_amount",if(exact.isBlank())null else requireNotNull(parseCurrencyInputToMinor(exact,currency)))}
   rep=Json.parseToJsonElement(JahanApi.rpc("jahan_treasury_report",p).data).jsonObject;err=""
  }catch(e:Exception){err="دفتر صندوق دریافت نشد."}
 }
 Row{Currency.entries.forEach{TextButton(enabled=!busy,onClick={if(unit!=it.code){unit=it.code;offset=0;amount="";doc="";note="";confirm="";key=UUID.randomUUID().toString()}}){Text(it.code)}}}
 Row{listOf("روزانه","ماهانه","مجموع").forEach{TextButton(onClick={period=it;offset=0}){Text(if(it==period)"✓ "+it else it)}}}
 Text("موجودی قابل تخصیص: "+money(rep?.get("balance")),style=MaterialTheme.typography.titleLarge)
 Text("خالص نقد ثبت‌شده: "+money(rep?.get("cash_net")))
 Text("خالص اعتبار تخصیص‌یافته: "+money(rep?.get("allocated_net")))
 Text("مصارف مستند: "+money(rep?.get("expenses")))
 Text("مجموع کیف پول مشتریان: "+money(rep?.get("wallet_total")))
 rep?.get("totals")?.jsonObject?.forEach{(k,v)->Text((kindLabel[k]?:k)+" · "+money(v))}
 if(rep!=null&&!opened)Text("تا ثبت افتتاحیه با سند معتبر، تخصیص اعتبار این ارز بسته است.")
 Text(if(opened)"ثبت سند تأمین اعتبار" else "ثبت افتتاحیهٔ مستند صندوق · "+unit,style=MaterialTheme.typography.titleMedium)
 OutlinedTextField(amount,{amount=it},modifier=Modifier.fillMaxWidth(),keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Decimal),label={Text("مبلغ "+currency.symbolLabel)},singleLine=true)
 OutlinedTextField(doc,{doc=it},modifier=Modifier.fillMaxWidth(),label={Text("مرجع سند تأمین اعتبار")},singleLine=true)
 OutlinedTextField(note,{note=it},modifier=Modifier.fillMaxWidth(),label={Text("دلیل ثبت یا برگشت")})
 Button(enabled=!busy&&rep!=null&&minor!=null&&(minor>0||(!opened&&minor==0L))&&doc.trim().length in 1..200&&note.trim().length in 1..500,onClick={confirm="fund"}){Text(kindLabel[kind]!!)}
 if(err.isNotBlank()){Text(err);TextButton(onClick={seq++}){Text("دریافت دوبارهٔ دفتر")}}
 TextButton(onClick={filter=!filter}){Text("فیلتر تاریخچه")}
 if(filter){OutlinedTextField(customer,{customer=it},label={Text("شناسه مشتری (اختیاری)")});OutlinedTextField(manager,{manager=it},label={Text("شناسه مدیر (اختیاری)")});OutlinedTextField(exact,{exact=it},label={Text("مبلغ دقیق")});TextButton(onClick={val keys=listOf("")+kindLabel.keys;typ=keys[(keys.indexOf(typ)+1)%keys.size]}){Text(kindLabel[typ]?:"همه عملیات")};Button(onClick={offset=0;seq++;filter=false}){Text("اعمال فیلتر")}}
 Text("فروش تکمیل‌شده: "+money(rep?.get("sales")))
 Text("مفاد پس از بهای تحویل و مصارف ثبت‌شده: "+money(rep?.get("profit")))
 if(rep?.get("profit")==JsonNull)Text("بهای تحویل یا سند مصارف بعضی سفارش‌ها هنوز ثبت نشده است.")
 Text("درخواست‌های پرداخت در انتظار: "+(rep?.get("pending_payments")?.jsonPrimitive?.contentOrNull?:"—"))
 val entries=rep?.get("entries")?.jsonArray?:JsonArray(emptyList())
 entries.forEach{e->val x=e.jsonObject;val k=x.getValue("kind").jsonPrimitive.content;Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
 Text((kindLabel[k]?:k)+" · "+money(x["delta"]));Text(x.getValue("reference").jsonPrimitive.content)
 Text(listOf("actor_name","created_at","reason").mapNotNull{x[it]?.jsonPrimitive?.contentOrNull}.joinToString(" · "),style=MaterialTheme.typography.bodySmall)
 Text("قبل "+money(x["before_minor"])+"   بعد "+money(x["after_minor"]))
 if(k in listOf("opening","funding","allocation"))TextButton(enabled=note.isNotBlank()&&!busy,onClick={confirm=x.getValue("id").jsonPrimitive.content}){Text("ثبت سند معکوس")}
 }}}
 Row{if(offset>0)TextButton(onClick={offset-=50}){Text("قبلی")};if(entries.size==50)TextButton(onClick={offset+=50}){Text("بعدی")}}
 if(confirm.isNotEmpty()){
 val reversal=entries.map{it.jsonObject}.find{it["id"]?.jsonPrimitive?.content==confirm}
 AlertDialog(onDismissRequest={if(!busy)confirm=""},title={Text("تأیید سند صندوق")},text={Column(Modifier.verticalScroll(rememberScrollState())){Text(if(confirm=="fund") "${kindLabel[kind]} · ${minor?.let{formatCurrencyAmount(it,currency)}}\n$doc\n$note" else "برگشت سند ${reversal?.get("reference")} · ${money(reversal?.get("delta"))}\n$note")}},
 confirmButton={TextButton(enabled=!busy,onClick={busy=true;scope.launch{try{
 if(confirm=="fund")JahanApi.rpc("jahan_treasury_fund",buildJsonObject{put("p_currency",unit);put("p_kind",kind);put("p_amount",requireNotNull(minor));put("p_document",doc);put("p_reason",note);put("p_key",key)})
 else JahanApi.rpc("jahan_treasury_reverse",buildJsonObject{put("p_entry",confirm);put("p_reason",note);put("p_key",key)})
 key=UUID.randomUUID().toString();amount="";doc="";note="";confirm="";seq++
 }catch(e:Exception){confirm="";err=AuthErrorTranslator.toDariMessage(e,"ثبت تأیید نشد. پیش از تلاش دوباره، اسناد صندوق را بررسی کنید.")}finally{busy=false}}}){Text("تأیید ثبت")}},dismissButton={TextButton(enabled=!busy,onClick={confirm=""}){Text("انصراف")}})
 }
}

@Composable fun DocumentedCost(product:String?=null, orderId:String?=null, fixedCurrency:String?=null){
 var opened by remember{mutableStateOf(false)}
 TextButton(onClick={opened=true}){Text(if(product!=null)"قیمت خرید داخلی" else "مصارف مرتبط سفارش")}
 if(!opened)return
 var unit by remember{mutableStateOf(fixedCurrency?:"AFN")};var value by remember{mutableStateOf("")};var reference by remember{mutableStateOf("")};var prior by remember(unit){mutableStateOf<String?>(null)};var ready by remember(unit){mutableStateOf(false)};var error by remember{mutableStateOf("")};var key by rememberSaveable{mutableStateOf(UUID.randomUUID().toString())};val scope=rememberCoroutineScope()
 fun args(amount:Long?)=buildJsonObject{put("p_product",product);put("p_order",orderId);put("p_currency",unit);put("p_amount",amount);put("p_key",key);put("p_document",reference);put("p_previous",prior)}
 LaunchedEffect(unit){try{val data=Json.parseToJsonElement(JahanApi.rpc("jahan_cost",args(null)).data);val obj=data as? JsonObject;prior=obj?.get("id")?.jsonPrimitive?.contentOrNull;val minor=obj?.get("amount_minor")?.jsonPrimitive?.longOrNull;value=minor?.let{java.math.BigDecimal.valueOf(it,if(unit=="USD")2 else 0).toPlainString()}?:"";ready=true}catch(e:Exception){error="دریافت سند ممکن نشد."}}
 val amount=runCatching{java.math.BigDecimal(value.map{it.digitToIntOrNull()?.digitToChar()?:it}.joinToString("")).movePointRight(if(unit=="USD")2 else 0).longValueExact()}.getOrNull()
 AlertDialog(onDismissRequest={opened=false},title={Text(if(product!=null)"قیمت خرید خصوصی" else "مجموع مصارف مرتبط همین سفارش")},text={Column(Modifier.verticalScroll(rememberScrollState())){if(fixedCurrency==null)Row{Currency.entries.forEach{TextButton(onClick={unit=it.code}){Text(it.code)}}};OutlinedTextField(value,{value=it},label={Text("مبلغ "+unit)});OutlinedTextField(reference,{reference=it},label={Text("مرجع سند")});Text(error)}},confirmButton={TextButton(enabled=ready&&amount!=null&&amount>=0&&reference.trim().length>=2,onClick={ready=false;scope.launch{try{JahanApi.rpc("jahan_cost",args(amount));opened=false;key=UUID.randomUUID().toString()}catch(e:Exception){error="ثبت تأیید نشد. سند را دوباره بررسی کنید.";ready=true}}}){Text("ثبت سند")}},dismissButton={TextButton(onClick={opened=false}){Text("بستن")}})
}
