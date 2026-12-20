package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Storefront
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
 return com.example.ui.components.serviceIllustration(r.optString("title")+" "+r.optString("name"), text) ?: R.drawable.jn_digital
}
@Composable
fun GuestStore(load:(suspend ()->String)?=null,back:(()->Unit)?=null,waiting:Boolean=false,register:(()->Unit)?=null,checkNow:()->Unit={},login:(String?)->Unit) {
    val guestScope=rememberCoroutineScope()
    val context=androidx.compose.ui.platform.LocalContext.current
    var notificationGranted by remember { mutableStateOf(com.example.OrderAlerts.allowed(context)) }
    val permission=androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()){ notificationGranted=it }
    var info by remember { mutableStateOf<String?>(null) }
    var rows by remember { mutableStateOf(emptyList<JSONObject>()) }
    var bannerRows by remember { mutableStateOf(emptyList<JSONObject>()) }
    var service by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var priceUnit by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(Currency.AFN) }
    var pending by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var cursor by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var previous by remember { mutableStateOf(emptyList<String?>()) }
    var nextCursor by remember { mutableStateOf<String?>(null) }
    var serviceTitle by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var market by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("base") }
    LaunchedEffect(retry,service,cursor,market) {
        busy=true
        failed=false
        try {
            val page=withContext(Dispatchers.IO) {
                if(load!=null) JSONObject().put("rows",JSONArray(load()))
                else {
                    val params=mutableListOf("kind="+if(service==null)"service" else "product")
                    if (service.isNullOrBlank()) params += "market=" + if (service == null) market else "base"
                    if(!service.isNullOrBlank())params+="service="+java.net.URLEncoder.encode(service,"UTF-8")
                    cursor?.let { value->val c=JSONObject(value);params+="after_at="+java.net.URLEncoder.encode(c.getString("at"),"UTF-8");params+="after_id="+java.net.URLEncoder.encode(c.getString("id"),"UTF-8") }
                    val page=JSONObject(guestRequest("storefront-page?"+params.joinToString("&")))
                    if(service==null && market=="base")page.put("banners",JSONObject(guestRequest("storefront-page?kind=banner")).getJSONArray("rows"))
                    page
                }
            }
            val result=page.getJSONArray("rows")
            check(load!=null||result.length()<=50)
            rows=(0 until result.length()).map{result.getJSONObject(it)}
            nextCursor=page.optJSONObject("next")?.toString()
            bannerRows=page.optJSONArray("banners")?.let{ list->(0 until list.length()).map{list.getJSONObject(it)} }?:emptyList()
        } catch(e:kotlinx.coroutines.CancellationException) { throw e }
        catch(e:Exception) { failed=true }
        finally { busy=false }
        // Public catalog refresh is explicit; no polling while the app is in the background.
    }
    val units=Currency.entries.filter { unit ->
        val key=when(unit){Currency.AFN->"price_afn";Currency.USD->"price_usd_minor";Currency.TOMAN->"price_toman"}
        rows.any { it.optString("kind")=="product" && it.optLong(key)>0 }
    }
    // Use the selected unit if this page offers it. Never block browsing with a modal.
    val displayedUnit = priceUnit.takeIf { it in units } ?: units.firstOrNull() ?: priceUnit
    val services=rows.filter { row ->
        if (row.optString("kind") != "service") return@filter false
        val id=row.optString("id")
        if (market=="base") !id.startsWith("svc_jn_market_")
        else id=="svc_jn_$market" || row.optString("market_kind")==market ||
            (id.startsWith("svc_jn_market_") && id.endsWith("_$market"))
    }
    val products=rows.filter{it.optString("kind")=="product"}
    val banners=bannerRows+rows.filter{it.optString("kind")=="banner"}
    fun goBack() { cursor=null;previous=emptyList();if(service!=null){service=null;serviceTitle=null}else if(market!="base"){market="base"}else back?.invoke() }
    androidx.activity.compose.BackHandler((service!=null || market!="base") && pending==null){goBack()}
    ReferenceFrame(Modifier.safeDrawingPadding(), surface = ArianaColors.Background) {
        Column(Modifier.fillMaxSize().then(if(pending!=null)Modifier.blur(4.ru) else Modifier)){
            if(waiting) TextButton(onClick=checkNow,modifier=Modifier.fillMaxWidth()) {
                Text("در انتظار تأیید مدیر • بررسی وضعیت")
            }
            Column(Modifier.weight(1f)) { when {
                busy -> {
                    CustomerHeader(serviceTitle ?: "فروشگاه", ::goBack)
                    LoadingState()
                }
                failed -> {
                    CustomerHeader(serviceTitle ?: "فروشگاه", ::goBack)
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                        CustomerEmpty("فروشگاه باز نشد", "اتصال اینترنت را بررسی کنید.", Icons.Outlined.Storefront)
                        PrimaryButton("تلاش دوباره", { retry++ })
                    }
                }
                service==null -> {
                    val groups=buildList {
                        if(services.isNotEmpty()) add(CatalogGroup(if(market=="base") "خدمات فروشگاه" else "انتخاب کشور",services.map { row ->
                            val id=row.getString("id")
                            val country=if(id=="svc_jn_$market") "افغانستان" else row.optString("country_name").ifBlank { row.getString("title") }
                            val kind=id.removePrefix("svc_jn_")
                            CatalogTile(if(market=="base") row.getString("title") else country,shopArt(row),
                                com.example.data.remote.catalogArtworkUrl(row.optString("image_key"))) {
                                cursor=null
                                previous=emptyList()
                                if(market=="base" && id.startsWith("svc_jn_") && kind in listOf("sms","voice","internet")) {
                                    market=kind
                                } else {
                                    serviceTitle=row.getString("title")
                                    service=id
                                }
                            }
                        }))
                        if(market=="base" && banners.isNotEmpty()) add(CatalogGroup("پیشنهادها",banners.map { row ->
                            CatalogTile(row.getString("title"),shopArt(row),com.example.data.remote.catalogArtworkUrl(row.optString("image_key"))){cursor=null; previous=emptyList(); serviceTitle=row.getString("title"); service=row.optString("service_id")}
                        }))
                        if(market=="base") add(CatalogGroup("محصولات دیگر",listOf(
                            CatalogTile("همهٔ بسته‌ها",null){cursor=null;previous=emptyList();service=""})))
                    }
                    CategoryPage(groups,busy,::goBack,null,null,
                        refresh = if (load == null) ({ retry++ }) else null,
                        before = { Text(if(waiting)"تا تأیید حساب می‌توانید بسته‌ها و قیمت‌ها را ببینید." else "شما مهمان هستید. برای خرید، ابتدا وارد حساب شوید.", style = com.example.ui.theme.ArianaTypography.Secondary) })
                }
                else -> {
                    val selected=services.firstOrNull{it.optString("id")==service}
                    val items=products.filter{ service=="" || it.optString("service_id")==service }
                    val operators=items.mapNotNull{if(it.isNull("provider_name"))null else it.optString("provider_name").takeIf(String::isNotBlank)}.distinct()
                    var operator by androidx.compose.runtime.saveable.rememberSaveable(service,cursor) { mutableStateOf<String?>(null) }
                    val current = operator?.takeIf { it in operators }
                    val offers=items.filter{current==null || it.optString("provider_name")==current}.map { row ->
                        val price=row.optLong(when(displayedUnit){
                            Currency.AFN -> "price_afn"
                            Currency.USD -> "price_usd_minor"
                            Currency.TOMAN -> "price_toman"
                        })
                        ReferenceOffer(row.getString("title"),selected?.let(::shopArt),null,
                            if(price>0)formatCurrencyAmount(price,displayedUnit).substringBeforeLast(" ") else "—",
                            displayedUnit.symbolLabel,if(waiting)({info="خرید"})else if(price>0)({pending=row.getString("id")})else null,
                            row.optString("description"),com.example.data.remote.catalogArtworkUrl(row.optString("image_key")))
                    }
                    OffersPage(serviceTitle?:selected?.optString("title")?:"همهٔ بسته‌ها",units.map{it.symbolLabel},
                        units.indexOf(displayedUnit),{priceUnit=units[it]},offers,::goBack,null,
                        filters = {
                            if (operators.isNotEmpty()) {
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    (listOf<String?>(null) + operators).forEach { name ->
                                        FilterChip(selected = name == current, onClick = { operator = name },
                                            label = { Text(name ?: "همهٔ اپراتورها") })
                                    }
                                }
                            }
                        })
                }
            } }
            if(load==null && !busy && !failed && (service!=null || previous.isNotEmpty() || nextCursor!=null))Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),horizontalArrangement=Arrangement.SpaceEvenly){
                if(previous.isNotEmpty()) TextButton(onClick={cursor=previous.last();previous=previous.dropLast(1)}){Text("قبلی")}
                if (service != null) TextButton(onClick={retry++}){Text("تازه‌سازی")}
                if(nextCursor!=null) TextButton(onClick={previous=previous+listOf(cursor);cursor=nextCursor}){Text("بعدی")}
            }
            if(register!=null) {
                var menu by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth(), verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        TextButton(onClick={menu=true},modifier=Modifier.fillMaxWidth()){Text("بخش‌ها ▾")}
                        DropdownMenu(expanded=menu,onDismissRequest={menu=false}) {
                            DropdownMenuItem(text={Text("خدمات")},onClick={menu=false;cursor=null;previous=emptyList();service=null;serviceTitle=null})
                            DropdownMenuItem(text={Text("سفارش‌ها")},onClick={menu=false;info="سفارش‌ها"})
                            DropdownMenuItem(text={Text("کیف پول")},onClick={menu=false;info="کیف پول"})
                            if(waiting) DropdownMenuItem(text={Text("لغو ورود خودکار")},onClick={
                                menu=false
                                guestScope.launch { com.example.data.remote.JahanApi.cancelApproval();back?.invoke() }
                            })
                        }
                    }
                    if(waiting){
                        if(!notificationGranted) TextButton(modifier=Modifier.weight(1.5f),onClick={
                            if(android.os.Build.VERSION.SDK_INT>=33)permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            else com.example.OrderAlerts.openSettings(context)
                        }) { Text("اعلان فعال‌سازی") }
                    } else {
                        TextButton(modifier=Modifier.weight(1f),onClick={login(null)}){Text("ورود")}
                        TextButton(modifier=Modifier.weight(1f),onClick=register){Text("ثبت نام")}
                    }
                }
            }
        }
        info?.let { page ->
            AlertDialog(onDismissRequest={info=null},title={Text(page)},text={
                Text(when(page){
                    "سفارش‌ها" -> "وضعیت سفارش‌ها و رسیدها پس از ورود به حساب فعال اینجا نمایش داده می‌شوند."
                    "کیف پول" -> "برای مشاهدهٔ موجودی، تراکنش‌ها و شارژ، حساب فعال لازم است."
                    else -> "پس از تأیید مدیر، خرید و ثبت سفارش فعال می‌شود."
                })
            },confirmButton={TextButton(onClick={info=null}){Text("بازگشت")}})
        }
        pending?.let { id -> NativeReferenceModal({pending=null}) { LoginPrompt({pending=null}) {pending=null;login(id)} } }
    }
}
@Composable fun CustomerApplication(back:()->Unit) { PhotoCustomerApplication(back) }
@Composable fun RegistrationReview() { PhotoRegistrationReview() }

@Composable fun LegacyPhoneRecovery(customerId:String){
 var open by remember(customerId){mutableStateOf(false)};var phone by remember(customerId){mutableStateOf("")};var confirmed by remember(customerId){mutableStateOf(false)};var result by remember(customerId){mutableStateOf("")};val scope=rememberCoroutineScope()
 TextButton(onClick={open=true;confirmed=false;result=""}){Text("بازیابی حساب با شمارهٔ تأییدشده")}
 if(open)AlertDialog(onDismissRequest={open=false;result=""},title={Text("بازیابی همین حساب")},text={Column(Modifier.verticalScroll(rememberScrollState())){OutlinedTextField(phone,{phone=it},label={Text("شماره با پیش‌شمارهٔ کشور")});Row{Checkbox(confirmed,{confirmed=it});Text("هویت این مشتری و مالکیت شماره را بررسی کردم.")};Text(result)}},confirmButton={TextButton(enabled=confirmed&&result.isEmpty(),onClick={scope.launch{runCatching{JahanApi.request(HttpMethod.Post,"/api/assistance",buildJsonObject{put("action","recover_legacy_customer");put("targetUserId",customerId);put("phone",requireNotNull(com.example.domain.model.accountMobile(phone)));put("identityVerified",true);put("phoneOwnershipVerified",true)})}.onSuccess{result="کد خصوصی تعیین رمز، معتبر تا ۱۵ دقیقه: "+JSONObject(it.data).getString("code")}.onFailure{result="صدور کد ممکن نشد."}}}){Text("صدور کد بازیابی")}},dismissButton={TextButton(onClick={open=false;result=""}){Text("بستن")}})
}

@Composable internal fun DirectCustomerCreation(){
 var visible by remember{mutableStateOf(false)};val scope=rememberCoroutineScope()
 TextButton(onClick={visible=true}){Text("ایجاد مستقیم حساب مشتری")}
 if(!visible)return
 var face by remember{mutableStateOf<IdentityPhoto?>(null)};var doc by remember{mutableStateOf<IdentityPhoto?>(null)}
 var name by remember{mutableStateOf("")};var phone by remember{mutableStateOf("")};var document by remember{mutableStateOf("")};var unit by remember{mutableStateOf("AFN")};var verified by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)};var created by remember{mutableStateOf(false)}
 var password by remember{mutableStateOf("")}
 var confirmation by remember{mutableStateOf("")}
 val passwordValid=password.length>=12 && password.toByteArray().size<=72 && password==confirmation;var msg by remember{mutableStateOf("")}
 AlertDialog(onDismissRequest={if(!busy)visible=false},title={Text("حساب مشتری جدید")},text={Column(Modifier.verticalScroll(rememberScrollState())){if(!created){
 OutlinedTextField(name,{name=it;verified=false},label={Text("نام و تخلص")});OutlinedTextField(phone,{phone=it;verified=false},label={Text("شماره با پیش‌شمارهٔ کشور")});OutlinedTextField(document,{document=it;verified=false},label={Text("شماره تذکره")});Row{Currency.entries.forEach{u->TextButton(onClick={unit=u.code;verified=false}){Text(if(unit==u.code)"✓ "+u.code else u.code)}}}
 listOf("رمز عبور مشتری", "تکرار رمز عبور").forEachIndexed { index, label ->
    OutlinedTextField(
        value=if(index==0) password else confirmation,
        onValueChange={ if(index==0) password=it else confirmation=it },
        label={Text(label)}, enabled=!busy, singleLine=true,
        keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Password),
        visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),
        modifier=Modifier.fillMaxWidth()
    )
 }
 Text(when {
    password.toByteArray().size>72 -> "رمز طولانی است. آن را کوتاه‌تر کنید."
    confirmation.isNotEmpty() && password!=confirmation -> "رمز و تکرار آن یکسان نیستند."
    else -> "رمز باید حداقل ۱۲ نویسه باشد."
 })
 IdentityPhotoPicker("عکس تذکره",false,doc,!busy,{busy=it}){doc=it;verified=false}
 IdentityPhotoPicker("عکس شخص",true,face,!busy,{busy=it}){face=it;verified=false}
 Row{Checkbox(verified,{verified=it});Text("هویت و مالکیت این شماره را بررسی کردم.")};Text(msg)
 }else{Text("حساب ایجاد شد. مشتری می‌تواند با شماره و رمز تعیین‌شده وارد شود.")}}},confirmButton={if(!created)TextButton(enabled=verified&&!busy&&passwordValid&&face!=null&&doc!=null,onClick={busy=true
 val submittedName=name
 val submittedPhone=phone
 val submittedDocument=document
 val submittedUnit=unit
 scope.launch{try{
 val normalized=com.example.domain.model.accountMobile(submittedPhone)?:error("phone")
 val grant=com.example.data.remote.RegistrationPhotosRemote.intake(normalized)
 val front=JahanApi.uploadRegistrationImage(grant,"document",checkNotNull(doc).bytes,"image/jpeg")
 val person=JahanApi.uploadRegistrationImage(grant,"selfie",checkNotNull(face).bytes,"image/jpeg")
 val r=JahanApi.request(HttpMethod.Post,"/api/manager/customers/create",buildJsonObject{
 put("intake_id",grant.id);put("intake_token",grant.token);put("document_id",front.id);put("selfie_id",person.id)
 put("password",password);put("confirmation",confirmation);put("name",submittedName);put("phone",normalized);put("nationalId",submittedDocument);put("currency",submittedUnit);put("identityVerified",true);put("phoneVerified",true)});check(JSONObject(r.data).getBoolean("created"));password="";confirmation="";created=true;document="";face=null;doc=null}catch(e:Exception){msg=when((e as? com.example.data.remote.JahanApiException)?.code){
 "registration_pending"->"درخواست این شماره در انتظار بررسی است."
 "registration_already_exists","23505"->"حساب این شماره موجود است."
 "identity_images_required","intake_expired"->"بارگذاری هر دو تصویر را دوباره انجام دهید."
 else->if(e.message=="phone")"شماره را با پیش‌شماره کشور وارد کنید." else "اتصال، معلومات و دسترسی مدیر را بررسی کنید."
 }}finally{busy=false}}}){Text("ایجاد حساب")}},dismissButton={TextButton(enabled=!busy,onClick={visible=false}){Text("بستن")}})
}
