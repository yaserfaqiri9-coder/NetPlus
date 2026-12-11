package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import com.example.R
import com.example.ui.components.*
import com.example.ui.theme.ArianaColors
import com.example.domain.model.Currency
import com.example.domain.model.formatCurrencyAmount
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.draw.blur
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import com.example.data.remote.JahanApi
import io.ktor.http.HttpMethod
import kotlinx.serialization.json.*
import java.net.URL
import javax.net.ssl.HttpsURLConnection

private suspend fun guestRequest(path:String, payload:JSONObject?=null):String = withContext(Dispatchers.IO) {
    val origin=java.net.URI(com.example.data.remote.JahanConfig.url)
    require(origin.scheme=="https" && origin.host!=null && origin.userInfo==null &&
         origin.path in listOf("","/") && origin.query==null && origin.fragment==null)
    require(com.example.data.remote.JahanConfig.isConfigured)
    if(com.example.BuildConfig.DEBUG) {
        require(com.example.BuildConfig.APPLICATION_ID.endsWith(".staging") && !origin.host.trimEnd('.').equals("netplus.novatechsoft.com",true))
    } else require(com.example.data.remote.JahanConfig.isConfigured)
    val conn=origin.resolve("/api/"+path).toURL().openConnection() as HttpsURLConnection
    try {
        conn.instanceFollowRedirects=false
        conn.connectTimeout=8000
        conn.readTimeout=12000
        if(payload!=null){
            conn.requestMethod="POST"
            conn.doOutput=true
            conn.setRequestProperty("Content-Type","application/json")
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        }
        check(conn.responseCode in 200..299)
        conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } finally { conn.disconnect() }
}
private fun shopArt(r:JSONObject):Int {
 val text=(r.optString("image_key")+" "+r.optString("service_id")+" "+r.optString("id")).lowercase()
 return when{ "pubg" in text->R.drawable.ref_gamepubg; "free" in text->R.drawable.ref_gamefree; "duty" in text||"cod" in text->R.drawable.ref_gamecod;"internet" in text->R.drawable.ref_wifi;"social" in text->R.drawable.ref_social;"recharge" in text->R.drawable.ref_charge;else->R.drawable.ref_tools}
}
@Composable
fun GuestStore(load:suspend ()->String={guestRequest("storefront")},back:(()->Unit)?=null,login:(String?)->Unit) {
    var rows by remember { mutableStateOf(emptyList<JSONObject>()) }
    var service by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var priceUnit by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(Currency.AFN) }
    var pending by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) {
        busy=true
        failed=false
        try {
            val result=JSONArray(load())
            rows=(0 until result.length()).map{result.getJSONObject(it)}
        } catch(e:kotlinx.coroutines.CancellationException) { throw e }
        catch(e:Exception) { failed=true }
        finally { busy=false }
        kotlinx.coroutines.delay(30_000)
        retry++
    }
    val units=Currency.entries.filter { unit ->
        val key=when(unit){Currency.AFN->"price_afn";Currency.USD->"price_usd_minor";Currency.TOMAN->"price_toman"}
        rows.any { it.optString("kind")=="product" && it.optLong(key)>0 }
    }
    var unitChosen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(units){if(units.isNotEmpty() && priceUnit !in units) priceUnit=units.first()}
    if(!busy && !failed && units.size>1 && !unitChosen){
        AlertDialog(onDismissRequest={back?.invoke()},title={Text("ارز نمایش قیمت‌ها")},text={Column{units.forEach{unit->
            TextButton(onClick={priceUnit=unit;unitChosen=true}){Text(unit.symbolLabel)}
        }}},confirmButton={})
    }
    val services=rows.filter{it.optString("kind")=="service"}
    val products=rows.filter{it.optString("kind")=="product"}
    val banners=rows.filter{it.optString("kind")=="banner"}
    fun goBack() { if(service!=null)service=null else back?.invoke() }
    androidx.activity.compose.BackHandler(service!=null && pending==null){goBack()}
    ReferenceFrame(Modifier.safeDrawingPadding()) {
        Column(Modifier.fillMaxSize().then(if(pending!=null)Modifier.blur(4.ru) else Modifier)){
            when {
                failed -> {
                    ReferenceTop("دسته بندی ها",::goBack,null)
                    Label("دریافت فروشگاه ممکن نشد.",Modifier.padding(24.ru))
                    Action("تلاش دوباره",{retry++},Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally))
                }
                service==null -> {
                    val groups=buildList {
                        if(!busy) add(CatalogGroup("خدمات فروشگاه",services.map { row ->
                            CatalogTile(row.getString("title"),shopArt(row),com.example.data.remote.catalogArtworkUrl(row.optString("image_key"))){service=row.getString("id")}
                        }))
                        if(banners.isNotEmpty()) add(CatalogGroup("پیشنهادها",banners.map { row ->
                            CatalogTile(row.getString("title"),shopArt(row),com.example.data.remote.catalogArtworkUrl(row.optString("image_key"))){service=row.optString("service_id")}
                        }))
                        if(products.isNotEmpty()) add(CatalogGroup("محصولات دیگر",listOf(
                            CatalogTile("همهٔ بسته‌ها",null){service=""})))
                    }
                    CategoryPage(groups,busy,::goBack,null,null)
                }
                else -> {
                    val selected=services.firstOrNull{it.optString("id")==service}
                    val items=products.filter{ service=="" || it.optString("service_id")==service }
                    val operators=items.mapNotNull{if(it.isNull("provider_name"))null else it.optString("provider_name").takeIf(String::isNotBlank)}.distinct()
                    var operator by androidx.compose.runtime.saveable.rememberSaveable(service){mutableStateOf<String?>(null)}
                    if(operators.isNotEmpty()){
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())){
                            (listOf<String?>(null)+operators).forEach { name ->
                                TextButton(onClick={operator=name}){Text((if(operator==name)"✓ " else "")+(name?:"همهٔ اپراتورها"))}
                            }
                        }
                    }
                    val offers=items.filter{operator==null || it.optString("provider_name")==operator}.map { row ->
                        val price=row.optLong(when(priceUnit){
                            Currency.AFN -> "price_afn"
                            Currency.USD -> "price_usd_minor"
                            Currency.TOMAN -> "price_toman"
                        })
                        ReferenceOffer(row.getString("title"),selected?.let(::shopArt),null,
                            if(price>0)formatCurrencyAmount(price,priceUnit).substringBeforeLast(" ") else "—",
                            priceUnit.symbolLabel,if(price>0)({pending=row.getString("id")})else null,
                            row.optString("description"),com.example.data.remote.catalogArtworkUrl(row.optString("image_key")))
                    }
                    OffersPage(selected?.optString("title")?:"همهٔ بسته‌ها",units.map{it.symbolLabel},
                        units.indexOf(priceUnit),{priceUnit=units[it]},offers,::goBack,null)
                }
            }
        }
        pending?.let { id -> NativeReferenceModal({pending=null}) { LoginPrompt({pending=null}) {pending=null;login(id)} } }
    }
}
@Composable fun CustomerApplication(back:()->Unit){
    val labels=listOf("نام و تخلص","شماره موبایل","شماره تذکره","ولایت (اختیاری)","رمز عبور","تأیید رمز عبور")
    val fields= remember { mutableStateListOf("","","","","","") }
    val scope= rememberCoroutineScope();var busy by remember { mutableStateOf(false) };var notice by remember { mutableStateOf("") }
    ReferenceFrame(Modifier.safeDrawingPadding()) {
        Column {
            ReferenceTop("ثبت نام", back, null)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.ru),verticalArrangement=Arrangement.spacedBy(16.ru)) {
                labels.forEachIndexed { i, label ->
                    Entry(fields[i], { fields[i]=it }, label, secret=i>=4, ltr=i==1, keyboard=if(i==1) androidx.compose.ui.text.input.KeyboardType.Phone else androidx.compose.ui.text.input.KeyboardType.Text)
                }
                Label("رمز عبور حداقل ۶ نویسه باشد.",size=14)
                if(notice.isNotBlank()) Label(notice)
                Action("ارسال درخواست",if(busy)null else ({
                    if(fields[4]!=fields[5]) notice="رمزها یکسان نیستند."
                    else if(fields[0].trim().length<3 || com.example.domain.model.AfghanPhoneUtils.tryNormalizeToE164(fields[1])==null || fields[2].count(Char::isDigit)<5 || !com.example.domain.model.validPersonalPassword(fields[4])) notice="نام، شمارهٔ معتبر افغانستان، شمارهٔ تذکره و رمز حداقل ۶ نویسه را بررسی کنید."
                    else {
                        fields[1]=com.example.domain.model.AfghanPhoneUtils.normalizeToE164(fields[1]);busy=true
                        scope.launch {
                            try {
                                val body=JSONObject()
                                listOf("name","phone","nationalId","province","password","confirmation").forEachIndexed { i,key -> body.put(key,fields[i]) }
                                notice=JSONObject(guestRequest("auth/register",body)).getString("message")
                                fields.indices.forEach { fields[it]="" }
                            } catch(e:Exception){notice="درخواست ارسال نشد. مشخصات و اتصال اینترنت را بررسی کنید."}
                            finally{busy=false}
                        }
                    }
                }),Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable fun RegistrationReview() {
    val scope = rememberCoroutineScope()
    var requests by remember { mutableStateOf(emptyList<JSONObject>()) }
    var selected by remember { mutableStateOf<JSONObject?>(null) }
    var document by remember { mutableStateOf("") }
    var verified by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh) {
        try {
            val rows = JSONArray(JahanApi.request(HttpMethod.Get,"/api/manager/registrations").data)
            requests = (0 until rows.length()).map(rows::getJSONObject)
        } catch (e: Exception) { message = "دریافت فهرست ممکن نشد؛ تازه‌سازی کنید." }
    }
    Column(Modifier.fillMaxWidth().padding(12.dp)) {
        Text("درخواست‌های ثبت‌نام")
        TextButton(onClick={refresh++}) { Text("تازه‌سازی درخواست‌ها") }
        if(requests.isEmpty()) Text("درخواستی برای بررسی در فهرست نیست.")
        Text(message)
        requests.forEach { row ->
            TextButton(enabled=!busy,onClick={
                busy=true
                scope.launch {
                    try {
                        val response=JahanApi.request(HttpMethod.Post,"/api/manager/registrations/"+row.getString("id"),buildJsonObject{put("action","inspect")})
                        document=JSONObject(response.data).getString("nationalId")
                        verified=false;reason="";message="";selected=row
                    } catch(e:Exception){ message="بازکردن درخواست ممکن نشد.";refresh++ }
                    finally {busy=false}
                }
            }) {Text(row.getString("name")+" · "+row.getString("phone"))}
        }
        DirectCustomerCreation()
    }
    selected?.let { row ->
        fun decide(action:String) {
            if(busy)return
            busy=true
            scope.launch {
                try {
                    val response=JahanApi.request(HttpMethod.Post,"/api/manager/registrations/"+row.getString("id"),buildJsonObject{
                        put("action",action);put("phoneVerified",verified);put("identityVerified",verified)
                        put("verifiedPhone",row.getString("phone"));put("reason",reason.trim())
                    })
                    check(JSONObject(response.data).getBoolean("ok"))
                    message="تصمیم ثبت شد.";selected=null;document="";refresh++
                } catch(e:Exception){message="نتیجه تأیید نشد. درخواست را تازه کنید یا همان تصمیم را دوباره بفرستید."}
                finally {busy=false}
            }
        }
        AlertDialog(onDismissRequest={if(!busy){selected=null;document=""}},title={Text(row.getString("name"))},
            text={Column(Modifier.verticalScroll(rememberScrollState())){
                Text("شماره: "+row.getString("phone"));Text("تذکره: "+document)
                Row{Checkbox(verified,{verified=it});Text("هویت و مالکیت این شماره را بررسی کردم.")}
                OutlinedTextField(reason,{reason=it.take(300)},label={Text("دلیل رد، در صورت رد درخواست")})
                Text(message)
            }},confirmButton={TextButton(enabled=verified&&!busy,onClick={decide("approve")}){Text("تأیید حساب")}},
            dismissButton={TextButton(enabled=reason.isNotBlank()&&!busy,onClick={decide("reject")}){Text("رد درخواست")}})
    }
}

@Composable fun LegacyPhoneRecovery(customerId:String){
 var open by remember(customerId){mutableStateOf(false)};var phone by remember(customerId){mutableStateOf("")};var confirmed by remember(customerId){mutableStateOf(false)};var result by remember(customerId){mutableStateOf("")};val scope=rememberCoroutineScope()
 TextButton(onClick={open=true;confirmed=false;result=""}){Text("بازیابی حساب با شمارهٔ تأییدشده")}
 if(open)AlertDialog(onDismissRequest={open=false;result=""},title={Text("بازیابی همین حساب")},text={Column(Modifier.verticalScroll(rememberScrollState())){OutlinedTextField(phone,{phone=it},label={Text("شماره به شکل +937…")});Row{Checkbox(confirmed,{confirmed=it});Text("هویت این مشتری و مالکیت شماره را بررسی کردم.")};Text(result)}},confirmButton={TextButton(enabled=confirmed&&result.isEmpty(),onClick={scope.launch{runCatching{JahanApi.request(HttpMethod.Post,"/api/assistance",buildJsonObject{put("action","recover_legacy_customer");put("targetUserId",customerId);put("phone",phone);put("identityVerified",true);put("phoneOwnershipVerified",true)})}.onSuccess{result="کد خصوصی تعیین رمز، معتبر تا ۱۵ دقیقه: "+JSONObject(it.data).getString("code")}.onFailure{result="صدور کد ممکن نشد."}}}){Text("صدور کد بازیابی")}},dismissButton={TextButton(onClick={open=false;result=""}){Text("بستن")}})
}

@Composable private fun DirectCustomerCreation(){
 var visible by remember{mutableStateOf(false)};val scope=rememberCoroutineScope()
 TextButton(onClick={visible=true}){Text("ایجاد مستقیم حساب مشتری")}
 if(!visible)return
 var name by remember{mutableStateOf("")};var phone by remember{mutableStateOf("")};var document by remember{mutableStateOf("")};var unit by remember{mutableStateOf("AFN")};var verified by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)};var code by remember{mutableStateOf("")};var msg by remember{mutableStateOf("")}
 AlertDialog(onDismissRequest={if(!busy)visible=false},title={Text("حساب مشتری جدید")},text={Column(Modifier.verticalScroll(rememberScrollState())){if(code.isEmpty()){
 OutlinedTextField(name,{name=it;verified=false},label={Text("نام و تخلص")});OutlinedTextField(phone,{phone=it;verified=false},label={Text("شماره به شکل +937…")});OutlinedTextField(document,{document=it;verified=false},label={Text("شماره تذکره")});Row{Currency.entries.forEach{u->TextButton(onClick={unit=u.code;verified=false}){Text(if(unit==u.code)"✓ "+u.code else u.code)}}}
 Row{Checkbox(verified,{verified=it});Text("هویت و مالکیت این شماره را بررسی کردم.")};Text(msg)
 }else{Text("حساب ایجاد شد. این کد خصوصی را فقط به مشتری بدهید تا ظرف ۱۵ دقیقه رمز خود را تعیین کند.");androidx.compose.foundation.text.selection.SelectionContainer{Text(code)}}}},confirmButton={TextButton(enabled=verified&&!busy&&code.isEmpty(),onClick={busy=true;scope.launch{try{val r=JahanApi.request(HttpMethod.Post,"/api/manager/customers/create",buildJsonObject{put("name",name);put("phone",phone);put("nationalId",document);put("currency",unit);put("identityVerified",true);put("phoneVerified",true)});code=JSONObject(r.data).getString("code");document=""}catch(e:Exception){msg="ایجاد حساب تأیید نشد. شماره و فهرست مشتریان را بررسی کنید."}finally{busy=false}}}){Text("ایجاد حساب")}},dismissButton={TextButton(enabled=!busy,onClick={visible=false}){Text("بستن")}})
}
