package com.example.ui.screens

import com.example.ui.theme.JahanStyle

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.testTag
import com.example.ui.components.PrimaryButton
import com.example.ui.components.AppTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.ui.Alignment
import com.example.ui.theme.ArianaTypography
import com.example.ui.theme.ArianaColors
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.remote.*
import com.example.domain.model.AfghanPhoneUtils
import io.ktor.http.HttpMethod
import java.io.File
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.json.JSONArray
import org.json.JSONObject

internal class IdentityPhoto(val bytes: ByteArray)
internal suspend fun prepareIdentityPhoto(context: Context,uri: Uri,selfie: Boolean=false): IdentityPhoto =
    IdentityPhoto(prepareUploadImage(context.contentResolver,uri,
        if(selfie) UploadImagePurpose.SELFIE else UploadImagePurpose.DOCUMENT))
@Composable internal fun PrivateIdentityPreview(bytes: ByteArray,label: String) {
    val context=LocalContext.current
    var zoom by remember(bytes){mutableStateOf(false)}
    if(zoom) androidx.compose.ui.window.Dialog(onDismissRequest={zoom=false}) {
        Column { TextButton(onClick={zoom=false}){Text("بستن")}
            Box(Modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())){
                AsyncImage(ImageRequest.Builder(context).data(bytes).memoryCachePolicy(CachePolicy.DISABLED).diskCachePolicy(CachePolicy.DISABLED).build(),label,Modifier.width(850.dp))
            }
        }
    }
    AsyncImage(ImageRequest.Builder(context).data(bytes).memoryCachePolicy(CachePolicy.DISABLED)
        .diskCachePolicy(CachePolicy.DISABLED).build(),label,Modifier.fillMaxWidth().heightIn(max=230.dp).clickable{zoom=true})
}
@Composable internal fun IdentityPhotoPicker(label: String,selfie: Boolean,photo: IdentityPhoto?,enabled: Boolean,
    onBusy:(Boolean)->Unit,onPhoto:(IdentityPhoto?)->Unit) {
    val context=LocalContext.current;val scope=rememberCoroutineScope()
    var error by remember{mutableStateOf("")}
    var capturePath by rememberSaveable{mutableStateOf<String?>(null)}
    fun selected(uri: Uri?,captured: Boolean=false) {
        if(uri==null){onBusy(false);return}
        scope.launch {
            try{onPhoto(withContext(Dispatchers.IO){prepareIdentityPhoto(context,uri,selfie)});error=""}
            catch(e:CancellationException){throw e}
            catch(_:Exception){error="تصویر خوانده نشد؛ تصویر روشن‌تر و کوچک‌تر انتخاب کنید."}
            finally{
                if(captured){runCatching{context.revokeUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)};capturePath?.let{File(it).delete()};capturePath=null}
                onBusy(false)
            }
        }
    }
    val pick=rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()){selected(it)}
    val cameraContract=remember(selfie){object:ActivityResultContracts.TakePicture(){
        override fun createIntent(context: Context,input: Uri):Intent=super.createIntent(context,input).apply{
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            clipData=ClipData.newRawUri("identity capture",input)
            if(selfie){putExtra("android.intent.extras.CAMERA_FACING",1);putExtra("android.intent.extra.USE_FRONT_CAMERA",true)}
        }
    }}
    val camera=rememberLauncherForActivityResult(cameraContract){ok->
        val file=capturePath?.let(::File)
        if(ok&&file!=null)selected(FileProvider.getUriForFile(context,context.packageName+".identity-files",file),true)
        else{file?.delete();capturePath=null;onBusy(false)}
    }
    CustomerGroup {
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(label,style=MaterialTheme.typography.titleSmall)
            photo?.let{PrivateIdentityPreview(it.bytes,label)}
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedButton(modifier=Modifier.weight(1f).heightIn(min=48.dp),enabled=enabled,onClick={
                    onBusy(true);error=""
                    try{
                        val dir=File(context.cacheDir,"identity-capture").apply{mkdirs()}
                        val file=File.createTempFile("capture-",".jpg",dir);capturePath=file.absolutePath
                        camera.launch(FileProvider.getUriForFile(context,context.packageName+".identity-files",file))
                    }catch(_:Exception){capturePath?.let{File(it).delete()};capturePath=null;onBusy(false);error="دوربین این دستگاه در دسترس نیست؛ از انتخاب تصویر استفاده کنید."}
                }){Text("دوربین")}
                TextButton(modifier=Modifier.weight(1f).heightIn(min=48.dp),enabled=enabled,onClick={
                    onBusy(true)
                    try { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    catch (_: Exception) { onBusy(false);error="انتخاب تصویر ممکن نشد. دوربین را امتحان کنید." }
                }) { Text("انتخاب تصویر") }
            }
            if(photo!=null)TextButton(enabled=enabled,onClick={onPhoto(null)}){Text("حذف یا تعویض تصویر")}
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        }
    }
}
@Composable internal fun PhotoCustomerApplication(back:()->Unit) {
    val scope=rememberCoroutineScope()
    val fields=remember{mutableStateListOf("","","","","","","","")}
    var document by remember{mutableStateOf<IdentityPhoto?>(null)};var selfie by remember{mutableStateOf<IdentityPhoto?>(null)}
    var docBusy by remember{mutableStateOf(false)};var selfieBusy by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)};var notice by remember{mutableStateOf("")}
    var intake by remember{mutableStateOf<RegistrationIntake?>(null)}
    var documentUpload by remember{mutableStateOf<RegistrationImage?>(null)};var selfieUpload by remember{mutableStateOf<RegistrationImage?>(null)}
    var pending by remember{mutableStateOf<JsonObject?>(null)}
    val locked=busy||docBusy||selfieBusy||pending!=null
    var photos by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    var unit by remember { mutableStateOf("AFN") }
    var country by remember { mutableStateOf("AF") }
    val phone = com.example.domain.model.accountMobile(fields[1],country)
    val error = when {
        fields[0].trim().length !in 3..100 -> "نام و تخلص باید بین 3 تا 100 نویسه باشد."
        phone == null -> "شمارهٔ موبایل را با پیش‌شمارهٔ کشور انتخاب‌شده بررسی کنید."
        fields[2].trim().length > 60 -> "نام ولایت را کوتاه‌تر بنویسید."
        fields[3].length < 12 -> "رمز عبور باید حداقل 12 نویسه باشد."
        fields[3].toByteArray(Charsets.UTF_8).size > 72 -> "رمز عبور طولانی است. آن را کوتاه‌تر کنید."
        !fields[5].matches(Regex("[0-9]{4}")) || fields[5]!=fields[6] -> "پین چهاررقمی و تکرار آن باید یکسان باشند."
        !fields[7].matches(Regex("[0-9]{5,32}")) -> "شماره تذکره را بررسی کنید."
        fields[3] != fields[4] -> "تکرار رمز عبور یکسان نیست."
        else -> null
    }
    fun leave() {
        if (busy || docBusy || selfieBusy) return
        if (photos && !submitted && pending == null) { photos = false; notice = "" }
        else back()
    }
    androidx.activity.compose.BackHandler(photos || locked) { leave() }
    Column(Modifier.fillMaxSize().background(ArianaColors.Background).safeDrawingPadding().imePadding()) {
        if(WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current)==0) {
        CustomerHeader("ثبت نام", ::leave)
        SupportWhatsAppButton("registration_whatsapp")
        }
        if (submitted) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("درخواست ارسال شد", style = ArianaTypography.ScreenTitle, color = CustomerInk)
                Text(notice, style = ArianaTypography.Body)
                PrimaryButton("بازگشت", back)
            }
            return
        }
        key(photos) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) stage@{
                Text(if (photos) "2 از 2  ·  تأیید هویت" else "1 از 2  ·  معلومات حساب",
                    style = ArianaTypography.SectionHeading, color = CustomerInk)
                LinearProgressIndicator(progress = { if (photos) 1f else .5f }, modifier = Modifier.fillMaxWidth(), color = CustomerBlue)
                if (!photos) {
                    Text("در مرحلهٔ بعد، عکس تذکره و سلفی لازم است.", style = ArianaTypography.Secondary)
                    CustomerGroup {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CatalogChoice("کشور شمارهٔ موبایل",remember { com.example.domain.model.accountCountries.map { it.iso to (it.name+" "+it.dial) } },country,!locked,"registration_country"){
                                if(country!=it){country=it;intake=null;documentUpload=null;selfieUpload=null;notice=""}
                            }
                            CatalogChoice("ارز حساب",com.example.domain.model.Currency.entries.map { it.code to it.symbolLabel },unit,!locked,"registration_currency"){unit=it}
                            val tags = listOf("name", "phone", "province", "password", "confirm","pin","repeat_pin","document")
                            listOf("نام و تخلص","شماره موبایل","ولایت (اختیاری)","رمز عبور","تأیید رمز عبور","پین خرید چهاررقمی","تکرار پین خرید","شماره تذکره").forEachIndexed { i,label ->
                                AppTextField(fields[i], { value ->
                                    if (!locked) {
                                        if (i == 1) { intake = null; documentUpload = null; selfieUpload = null }
                                        fields[i] = if(i>=5) AfghanPhoneUtils.toAsciiDigits(value).trim() else value
                                        notice = ""
                                    }
                                }, label, isPassword = i in 3..6, keyboardType = when (i) {
                                    1 -> KeyboardType.Phone
                                    3,4 -> KeyboardType.Password
                                    5,6 -> KeyboardType.NumberPassword
                                    7 -> KeyboardType.Number
                                    else -> KeyboardType.Text
                                }, testTag = "registration_" + tags[i])
                                if (i == 3) Text("حداقل 12 نویسه", style = ArianaTypography.Caption)
                            }
                        }
                    }
                    if (notice.isNotBlank()) Text(notice, color = ArianaColors.Error)
                    PrimaryButton("ادامه", {
                        if (error != null) notice = error else { notice = ""; photos = true }
                    }, enabled = !locked, testTag = "registration_next")
                    return@stage
                }
                Text("چهره و نوشته‌های تذکره واضح باشند. مدیر هویت شما را بررسی می‌کند.", style = ArianaTypography.Secondary)
                IdentityPhotoPicker("تصویر تذکره",false,document,!locked,{docBusy=it}){document=it;documentUpload=null}
                IdentityPhotoPicker("عکس سلفی",true,selfie,!locked,{selfieBusy=it}){selfie=it;selfieUpload=null}
                if (docBusy || selfieBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (notice.isNotBlank()) Text(notice, style = ArianaTypography.Secondary, color = if (busy) CustomerInk else ArianaColors.Error)
                PrimaryButton(if (pending != null) "پیگیری همان درخواست" else "ارسال درخواست",
                    enabled = !busy && !docBusy && !selfieBusy && (pending != null || (document != null && selfie != null)),
                    isLoading = busy, testTag = "registration_submit", onClick = {
                    if (pending == null && (error != null || document == null || selfie == null))
                        notice = error ?: "هر دو تصویر را انتخاب کنید."
                    else {
                        busy=true;scope.launch{
                            try{
                                if(pending==null){
                                    val grant=intake?:RegistrationPhotosRemote.intake(checkNotNull(phone)).also{intake=it}
                                    notice="در حال بارگذاری تصاویر خصوصی…"
                                    val doc=documentUpload?:JahanApi.uploadRegistrationImage(grant,"document",checkNotNull(document).bytes,"image/jpeg").also{documentUpload=it}
                                    val face=selfieUpload?:JahanApi.uploadRegistrationImage(grant,"selfie",checkNotNull(selfie).bytes,"image/jpeg").also{selfieUpload=it}
                                    pending=buildJsonObject{
                                        put("name",fields[0].trim());put("phone",phone);put("province",fields[2].trim())
                                        put("pin",fields[5]);put("pin_confirmation",fields[6]);put("document_number",fields[7]);put("currency",unit);put("country",country)
                                        put("password",fields[3]);put("confirmation",fields[4]);put("intake_id",grant.id);put("intake_token",grant.token)
                                        put("document_id",doc.id);put("selfie_id",face.id)
                                    }
                                }
                                notice=RegistrationPhotosRemote.submit(checkNotNull(pending))
                                submitted=true
                                pending=null;intake=null;document=null;selfie=null;documentUpload=null;selfieUpload=null
                                fields.indices.forEach{fields[it]=""}
                            }catch(e:CancellationException){throw e}
                            catch(e:JahanApiException){
                                if(e.statusCode in setOf(400,401,409,426)){pending=null;intake=null;documentUpload=null;selfieUpload=null}
                                notice=if(e.code=="registration_already_exists")"برای این شماره قبلاً درخواست یا حساب ثبت شده؛ از ورود، نتیجه را بررسی کنید."
                                    else "ثبت تأیید نشد. مشخصات، تصاویر و اتصال را بررسی کنید؛ برای نتیجه نامعلوم همان درخواست را پیگیری کنید."
                            }catch(_:Exception){notice="ارتباط کامل نشد. اگر درخواست فرستاده شده، همان درخواست را پیگیری کنید یا از ورود نتیجه را بررسی کنید."}
                            finally{busy=false}
                        }
                    }
                })
            }
        }
    }
}
@Composable internal fun PhotoRegistrationReview(){
    val scope=rememberCoroutineScope()
    var rows by remember{mutableStateOf(emptyList<JSONObject>())};var selected by remember{mutableStateOf<JSONObject?>(null)}
    var document by remember{mutableStateOf<ByteArray?>(null)};var selfie by remember{mutableStateOf<ByteArray?>(null)}
    var legacy by remember{mutableStateOf("")};var photos by remember{mutableStateOf(false)}
    var idChecked by remember{mutableStateOf(false)};var faceChecked by remember{mutableStateOf(false)};var phoneChecked by remember{mutableStateOf(false)}
    var reason by remember{mutableStateOf("")};var message by remember{mutableStateOf("")};var busy by remember{mutableStateOf(false)};var revision by remember{mutableIntStateOf(0)}
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(revision) {
        loading = true
        failed = false
        try {
            val result = JSONArray(JahanApi.request(HttpMethod.Get, "/api/manager/registrations").data)
            rows = (0 until result.length()).map(result::getJSONObject)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true; rows = emptyList() }
        finally { loading = false }
    }
    Column(Modifier.fillMaxWidth().padding(8.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("درخواست‌های ثبت‌نام", Modifier.weight(1f), style = ArianaTypography.CardTitle)
            TextButton(onClick = { revision++ }, enabled = !busy && !loading) { Text("تازه‌سازی") }
        }
        if (loading || busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        else if (failed) Text("فهرست دریافت نشد. اتصال و ورود مدیریت را بررسی کنید.", Modifier.padding(8.dp), color = ArianaColors.Error)
        else if (rows.isEmpty()) Text("درخواست جدیدی وجود ندارد.", Modifier.padding(8.dp), style = ArianaTypography.Secondary)
        if (message.isNotBlank()) Text(message, Modifier.padding(8.dp), style = ArianaTypography.BodyMedium)
        rows.forEach { row ->
            HorizontalDivider(color = ArianaColors.Divider)
            AdminPanelRow(row.getString("name"), Icons.Outlined.PersonAdd, row.getString("phone")) {
            if (busy || loading) return@AdminPanelRow
            busy=true;document=null;selfie=null;legacy="";idChecked=false;faceChecked=false;phoneChecked=false;reason=""
            scope.launch{
                try{
                    val info=JSONObject(JahanApi.request(HttpMethod.Post,"/api/manager/registrations/"+row.getString("id"),buildJsonObject{put("action","inspect")}).data)
                    photos=info.optString("identityMethod")=="photos"
                    if(photos)coroutineScope{
                        val doc=async{JahanApi.downloadRegistrationImage(row.getString("id"),"document")}
                        val face=async{JahanApi.downloadRegistrationImage(row.getString("id"),"selfie")}
                        document=doc.await();selfie=face.await()
                    }
                    legacy=if(info.isNull("nationalId")) "" else info.getString("nationalId")
                    selected=row;message=""
                }catch(e:CancellationException){throw e}catch(_:Exception){message="تصاویر خصوصی دریافت نشد؛ درخواست را دوباره بررسی کنید."}
                finally{busy=false}
            }
            }
        }
        HorizontalDivider(color = ArianaColors.Divider)
        DirectCustomerCreation()
    }
    selected?.let{row->
        fun decide(action:String){
            if(busy)return;busy=true;scope.launch{
                try{
                    JahanApi.request(HttpMethod.Post,"/api/manager/registrations/"+row.getString("id"),buildJsonObject{
                        put("action",action);put("identityVerified",idChecked&&(!photos||faceChecked));put("phoneVerified",phoneChecked)
                        put("verifiedPhone",row.getString("phone"));put("documentReviewed",idChecked);put("selfieReviewed",faceChecked);put("reason",reason.trim())
                    })
                    selected=null;document=null;selfie=null;legacy="";message="تصمیم ثبت شد.";revision++
                }catch(e:CancellationException){throw e}catch(_:Exception){message="تصمیم تأیید نشد؛ فهرست و نتیجه را تازه کنید."}
                finally{busy=false}
            }
        }
        AlertDialog(onDismissRequest={if(!busy){selected=null;document=null;selfie=null;legacy=""}},title={Text(row.getString("name"))},
            text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(row.getString("phone"))
                com.example.domain.model.accountCountries.find{it.iso==row.optString("country")}?.let{Text(it.name)}
                if(!row.isNull("requested_currency"))Text(row.getString("requested_currency"))
                if(photos&&legacy.isNotBlank())Text("شماره تذکره "+legacy)
                if(photos){document?.let{PrivateIdentityPreview(it,"تصویر خصوصی تذکره")};selfie?.let{PrivateIdentityPreview(it,"عکس خصوصی سلفی")}
                    Row{Checkbox(faceChecked,{faceChecked=it},enabled=!busy);Text("چهره سلفی را با عکس تذکره مقایسه کردم.")}
                }else Text("مدرک درخواست قدیمی: "+legacy)
                Row{Checkbox(idChecked,{idChecked=it},enabled=!busy);Text("مشخصات و مدرک هویت را بررسی کردم.")}
                Row{Checkbox(phoneChecked,{phoneChecked=it},enabled=!busy);Text("مالکیت شماره را بررسی کردم.")}
                OutlinedTextField(reason,{reason=it.take(300)},shape = JahanStyle.ControlShape, colors = JahanStyle.fieldColors(), label={Text("دلیل رد")},enabled=!busy)
                Text(message)
            }},confirmButton={TextButton(enabled=!busy&&idChecked&&phoneChecked&&(!photos||(faceChecked&&document!=null&&selfie!=null)),onClick={decide("approve")}){Text("تأیید حساب")}},
            dismissButton={TextButton(enabled=!busy&&reason.isNotBlank(),onClick={decide("reject")}){Text("رد درخواست")}})
    }
}

@Composable internal fun CustomerEvidence(id:String) {
    val scope=rememberCoroutineScope()
    var pictures by remember(id){mutableStateOf<List<ByteArray>>(emptyList())}
    var notice by remember(id){mutableStateOf("")}
    TextButton(onClick={
        if(pictures.isNotEmpty()) {pictures=emptyList();notice=""} else scope.launch{
            try {
                val item=JSONObject(JahanApi.request(HttpMethod.Get,"/api/manager/customer-evidence/$id").data)
                if(item.isNull("registration")) notice="عکس تأییدشده برای این حساب موجود نیست."
                else {
                    val key=item.getString("registration")
                    pictures=listOf("document","selfie").map{JahanApi.downloadRegistrationImage(key,it)}
                    notice=if(item.isNull("nationalId")) "" else "شماره تذکره "+item.getString("nationalId")
                }
            }catch(e:CancellationException){throw e}catch(_:Exception){notice="عکس‌ها دریافت نشد. دسترسی و اتصال را بررسی کنید."}
        }
    }){Text(if(pictures.isEmpty())"دیدن تذکره و عکس مشتری" else "بستن عکس‌ها")}
    if(notice.isNotBlank())Text(notice)
    pictures.forEachIndexed{i,bytes->PrivateIdentityPreview(bytes,if(i==0)"تذکره" else "عکس مشتری")}
}


@Composable
internal fun SupportWhatsAppButton(tag: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    TextButton(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag),
        onClick = {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/93731436000"))) }
                .onFailure {
                    android.widget.Toast.makeText(context, "واتسپ پشتیبانی  +93 731 436 000", android.widget.Toast.LENGTH_LONG).show()
                }
        }
    ) {
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(com.example.R.drawable.ic_support_whatsapp),
            contentDescription = null, modifier = Modifier.size(26.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text("پشتیبانی واتسپ", color = androidx.compose.ui.graphics.Color(0xFF08784A))
    }
}
