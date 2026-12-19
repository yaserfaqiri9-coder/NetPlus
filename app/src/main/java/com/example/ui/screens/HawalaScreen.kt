package com.example.ui.screens

import com.example.ui.theme.JahanStyle

import android.content.ContentResolver
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Refresh
import com.example.ui.components.formatPersianDateTime
import com.example.ui.components.SegmentedControl
import androidx.compose.ui.Alignment
import com.example.ui.components.AppTextField
import com.example.ui.theme.ArianaTypography
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.remote.*
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import com.example.ui.components.AppHeader
import com.example.ui.theme.ArianaColors
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

@Composable
private fun HawalaText(text: String, modifier: Modifier = Modifier,
    color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
    style: androidx.compose.ui.text.TextStyle = LocalTextStyle.current) {
    Text(com.example.ui.components.latinDigitText(text),modifier,color=color,style=style)
}

private data class ReceiptSelection(val bytes: ByteArray, val mime: String, val name: String)
private suspend fun readHawalaReceipt(resolver: ContentResolver, uri: Uri): ReceiptSelection {
    require(uri.scheme=="content")
    val mime=resolver.getType(uri).orEmpty()
    require(mime in setOf("image/jpeg","image/png","image/webp","application/pdf")) { "تصویر JPG، PNG، WebP یا PDF انتخاب کنید." }
    if(mime!="application/pdf") return ReceiptSelection(
        prepareUploadImage(resolver,uri,UploadImagePurpose.RECEIPT),"image/jpeg","تصویر رسید")
    val bytes=resolver.openInputStream(uri).use { input ->
        requireNotNull(input)
        val out=ByteArrayOutputStream(); val chunk=ByteArray(16384)
        while(true) { val n=input.read(chunk); if(n<0) break
            require(out.size()+n<=2_097_152) { "حجم رسید باید حداکثر 2 MB باشد." };out.write(chunk,0,n)
        }
        out.toByteArray()
    }
    require(bytes.isNotEmpty())
    return ReceiptSelection(bytes,mime,"رسید PDF")
}
private fun hawalaError(e: Exception): String = when {
    e is JahanApiException && (e.statusCode==409 || e.code=="PT409") -> "درخواست تغییر کرده یا خدمت غیرفعال است. تازه‌سازی کنید؛ نتیجه درخواست قبلی را پیش از ارسال مجدد بررسی کنید."
    e is JahanApiException && e.statusCode in setOf(401,403) -> "نشست یا صلاحیت شما معتبر نیست. دوباره وارد شوید."
    e is IllegalArgumentException -> e.message ?: "معلومات فورم را بررسی کنید."
    else -> "ارتباط کامل نشد. اگر درخواست فرستاده‌اید، نتیجه را از تاریخچه یا دکمه پیگیری بررسی کنید."
}

@Composable
fun HawalaScreen(user: UserProfile, onBack: () -> Unit) {
    val manager=user.role==UserRole.ADMIN
    val context=LocalContext.current; val scope=rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(if(manager)1 else 0) }
    var settings by remember { mutableStateOf<HawalaSettings?>(null) }
    var rows by remember { mutableStateOf(emptyList<HawalaRequest>()) }
    var detail by remember { mutableStateOf<HawalaDetail?>(null) }
    var report by remember { mutableStateOf(emptyList<HawalaReport>()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("") }
    var currencyFilter by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var pending by remember(user.id) { mutableStateOf(JahanApi.pendingHawala()) }
    var receipt by remember(user.id) { mutableStateOf<ReceiptSelection?>(null) }
    var review by remember(user.id) { mutableStateOf<Map<String,JsonElement>?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var download by remember { mutableStateOf<ByteArray?>(null) }
    var saveName by remember { mutableStateOf("receipt.pdf") }
    suspend fun refresh() {
        settings=HawalaRemote.settings()
        rows=HawalaRemote.list(status,currencyFilter,query,page*50)
        val pendingKey=pending?.get("key")?.jsonPrimitive?.content
        if(pendingKey!=null && rows.any{it.request_key==pendingKey}) {
            JahanApi.rememberHawala(null);pending=null;receipt=null
        }
        if(manager) report=HawalaRemote.report(status,currencyFilter)
    }
    fun work(block: suspend () -> Unit) {
        if(busy) return
        busy=true;message=""
        scope.launch { try { block() } catch(e: CancellationException) { throw e }
            catch(e: Exception) { message=hawalaError(e) } finally { busy=false } }
    }
    LaunchedEffect(user.id) {
        busy=true
        try { refresh() } catch(e: CancellationException) { throw e }
        catch(e: Exception) { message=hawalaError(e) } finally { busy=false }
    }
    val fileSave=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val bytes=download
        if(uri!=null && bytes!=null) work { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri).use { requireNotNull(it).write(bytes) } };download=null;message="رسید در محل انتخاب‌شده ذخیره شد." }
        else download=null
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) work { receipt=withContext(Dispatchers.IO) { readHawalaReceipt(context.contentResolver,uri) } }
    }
    var capture by rememberSaveable { mutableStateOf<String?>(null) }
    fun captureUri(file:File)=androidx.core.content.FileProvider.getUriForFile(context,context.packageName+".identity-files",file)
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()){ok->
        val file=capture?.let{File(it)}
        capture=null
        if(file!=null&&ok)work{
            try{receipt=withContext(Dispatchers.IO){readHawalaReceipt(context.contentResolver,captureUri(file))}}
            finally{file.delete()}
        }else file?.delete()
    }
    fun managerBack() {
        when {
            detail != null -> { detail = null; preview = null }
            tab != 1 -> tab = 1
            else -> onBack()
        }
    }
    BackHandler(enabled = manager && (detail != null || tab != 1)) { if (!busy) managerBack() }
    fun customerBack() {
        if (detail != null) { detail = null; preview = null; tab = 1 } else onBack()
    }
    BackHandler(enabled = !manager && detail != null) { if (!busy) customerBack() }
    Column(Modifier.fillMaxSize().background(if (manager) ArianaColors.Background else androidx.compose.ui.graphics.Color.White).safeDrawingPadding()
        .then(if (manager) Modifier else Modifier.imePadding())) {
        if (manager) {
            AdminPanelHeader(when { detail != null -> "جزئیات حواله"; tab == 2 -> "تنظیمات حواله"; else -> "حواله‌ها" }) {
                if (!busy) managerBack()
            }
        } else {
            Box(Modifier.fillMaxWidth().padding(horizontal = 15.dp).padding(top = 10.dp)) {
                PageTitle(if (detail == null) "درخواست حواله" else "جزئیات حواله") { if (!busy) customerBack() }
            }
        }
        if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if(message.isNotEmpty()) HawalaText(message,Modifier.padding(16.dp),color=ArianaColors.PrimaryBlue)
        val scroll = rememberScrollState()
        LaunchedEffect(detail?.request?.id, tab, page) { scroll.scrollTo(0) }
        Column(Modifier.weight(1f).verticalScroll(scroll).then(if (manager) Modifier.padding(16.dp)
            else Modifier.padding(horizontal = 15.dp).padding(bottom = 36.dp)),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            val current=detail
            if(current!=null) {
                val row=current.request
                if (manager) {
                    AdminPanelGroup {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            AdminRow("فرستنده", row.sender_name)
                            AdminRow("گیرنده", row.recipient_name)
                            AdminRow("مبلغ", row.amount + " " + row.currency)
                            AdminRow("مقصد", row.destination_country + "، " + row.destination_city)
                            AdminRow("وضعیت", HawalaRemote.statuses[row.status].orEmpty())
                            AdminRow("تماس فرستنده", row.sender_phone)
                            AdminRow("تماس گیرنده", row.recipient_phone)
                            if (row.description.isNotBlank()) HawalaText(row.description)
                            HawalaText(row.created_at, style = ArianaTypography.Caption)
                        }
                    }
                    TextButton(enabled = !busy, onClick = { work { detail = HawalaRemote.detail(row.id); refresh() } }) { HawalaText("تازه‌سازی") }
                } else {
                    CustomerGroup {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            HawalaText(row.amount + " " + row.currency, style = ArianaTypography.ScreenTitle)
                            HawalaText(HawalaRemote.statuses[row.status].orEmpty(), color = CustomerBlue)
                            MoneyField("فرستنده", row.sender_name + "\n" + row.sender_phone)
                            MoneyField("گیرنده", row.recipient_name + "\n" + row.recipient_phone)
                            MoneyField("مقصد", row.destination_country + "، " + row.destination_city)
                            if (row.description.isNotBlank()) MoneyField("توضیحات", row.description)
                            MoneyField("ثبت درخواست", customerHawalaDate(row.created_at))
                        }
                    }
                }
                if(!manager) JahanReceipt(Receipt("رسید درخواست حواله",listOf(
                    "شناسه" to row.id,"مبلغ" to (row.amount+" "+row.currency),
                    "گیرنده" to row.recipient_name,"شماره" to row.recipient_phone,
                    "وضعیت" to HawalaRemote.statuses[row.status].orEmpty(),"تاریخ" to customerHawalaDate(row.created_at))))
                if(row.admin_note.isNotBlank()) HawalaText(row.admin_note)
                if(row.rejection_reason.isNotBlank()) HawalaText("دلیل رد: "+row.rejection_reason)
                OutlinedButton(onClick={work {
                    download=JahanApi.downloadHawala(row.receipt_id)
                    // The save dialog gives the customer explicit control of the private export.
                    saveName="receipt-"+row.id+".pdf"
                    val bytes=checkNotNull(download)
                    val extension=when { bytes.take(5).toByteArray().contentEquals("%PDF-".toByteArray())->"pdf";bytes.firstOrNull()==0x89.toByte()->"png";bytes.firstOrNull()==0xff.toByte()->"jpg";else->"webp" }
                    saveName="receipt-"+row.id+"."+extension;fileSave.launch(saveName)
                }},enabled=!busy) { HawalaText("دانلود اصل رسید بانکی") }
                OutlinedButton(onClick={work {
                    val bytes=JahanApi.downloadHawala(row.receipt_id)
                    preview=withContext(Dispatchers.IO) { receiptPreview(bytes,context.cacheDir) }
                }},enabled=!busy) { HawalaText("پیش‌نمایش رسید") }
                preview?.let { Image(it.asImageBitmap(),"پیش‌نمایش رسید خصوصی",Modifier.fillMaxWidth().heightIn(max=320.dp)) }
                current.history.forEach { h -> HawalaText(h.revision.toString()+" · "+HawalaRemote.statuses[h.status]+" · "+h.created_at+"\n"+h.note+" "+h.reason) }
                if(manager && HawalaRemote.nextStatuses(row.status).isNotEmpty()) {
                    var note by rememberSaveable(row.id,row.revision) { mutableStateOf(row.admin_note) }
                    var reason by rememberSaveable(row.id,row.revision) { mutableStateOf("") }
                    HawalaField("توضیحات مدیر",note,!busy) { note=it.take(2000) }
                    HawalaField("دلیل رد",reason,!busy) { reason=it.take(500) }
                    var pendingAction by remember(row.id, row.revision) { mutableStateOf<String?>(null) }
                    HawalaRemote.nextStatuses(row.status).forEach { next ->
                        OutlinedButton(onClick = { pendingAction = next }, modifier = Modifier.fillMaxWidth(),
                            enabled = !busy && (next != "rejected" || reason.isNotBlank())) {
                            HawalaText(HawalaRemote.statuses[next].orEmpty(), color = if (next == "rejected") ArianaColors.Error else PanelBlue)
                        }
                    }
                    pendingAction?.let { next ->
                        AlertDialog(onDismissRequest = { pendingAction = null },
                            title = { HawalaText("تأیید تغییر وضعیت حواله") },
                            text = { HawalaText(row.recipient_name + "\n" + row.amount + " " + row.currency + "\n" + HawalaRemote.statuses[next].orEmpty()) },
                            confirmButton = { TextButton(enabled = !busy, onClick = {
                                pendingAction = null
                                work {
                                    require(next != "rejected" || reason.isNotBlank()) { "دلیل رد را وارد کنید." }
                                    HawalaRemote.review(row, next, note, if (next == "rejected") reason else "")
                                    detail = HawalaRemote.detail(row.id); refresh()
                                }
                            }) { HawalaText("تأیید") } },
                            dismissButton = { TextButton(onClick = { pendingAction = null }) { HawalaText("انصراف") } })
                    }
                    OutlinedButton(onClick={work { HawalaRemote.review(row,row.status,note,"");detail=HawalaRemote.detail(row.id) }},enabled=!busy) { HawalaText("ثبت توضیحات") }
                }
                TextButton(onClick={detail=null;preview=null;if(!manager)tab=1}) { HawalaText("بازگشت به فهرست") }
            } else if(tab==0 && !manager) {
                settings?.let { s ->
                    if(!s.enabled) HawalaText("خدمت حواله فعلاً غیرفعال است.")
                    if (!s.enabled) HawalaContacts(s)
                }
                if(pending!=null) {
                    HawalaText("یک درخواست در انتظار دریافت نتیجه است. پیش از درخواست جدید، نتیجه آن را پیگیری کنید.")
                    Button(onClick={work {
                        val accepted=HawalaRemote.submit(checkNotNull(pending))
                        JahanApi.rememberHawala(null);pending=null;receipt=null
                        detail=HawalaRemote.detail(accepted.id);refresh()
                    }},enabled=!busy) { HawalaText("پیگیری و ارسال مجدد همان درخواست") }
                    OutlinedButton(onClick={work {
                        val id=checkNotNull(pending).getValue("payload").jsonObject.getValue("receipt_id").jsonPrimitive.content
                        JahanApi.request(io.ktor.http.HttpMethod.Delete,"/api/hawala/receipts/"+id)
                        JahanApi.rememberHawala(null);pending=null;receipt=null
                        message="پیش‌نویس ثبت‌نشده حذف شد."
                    }},enabled=!busy) { HawalaText("لغو پیش‌نویس ثبت‌نشده") }
                } else if (settings?.enabled == true) HawalaForm(user,receipt?.name,receipt?.bytes,receipt?.mime,
                    enabled=!busy && settings?.enabled==true,
                    choose={picker.launch(arrayOf("image/jpeg","image/png","image/webp","application/pdf"))},
                    capturePhoto={
                        runCatching {
                            val dir=File(context.cacheDir,"identity-capture").apply{mkdirs()}
                            val file=File.createTempFile("hawala-",".jpg",dir)
                            capture=file.path;camera.launch(captureUri(file))
                        }.onFailure{capture?.let{File(it).delete()};capture=null;message="دوربین در دسترس نیست."}
                    },
                    remove={receipt=null},
                    submit = { fields -> review = fields })
                settings?.takeIf { it.enabled }?.let { HawalaContacts(it) }
                review?.let { fields ->
                    AlertDialog(onDismissRequest = { review = null }, title = { HawalaText("بررسی حواله") },
                        text = {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                fun value(key: String) = fields.getValue(key).jsonPrimitive.content
                                MoneyField("مبلغ", value("amount") + " " + value("currency"))
                                MoneyField("فرستنده", value("sender_name") + " · " + value("sender_phone"))
                                MoneyField("گیرنده", value("recipient_name") + " · " + value("recipient_phone"))
                                MoneyField("مقصد", value("destination_country") + "، " + value("destination_city"))
                                receipt?.let { MoneyField("رسید", it.name) }
                            }
                        },
                        dismissButton = { TextButton(onClick = { review = null }) { HawalaText("ویرایش") } },
                        confirmButton = { TextButton(enabled = !busy && settings?.enabled == true && receipt != null,
                            onClick = {
                            if (review == null) return@TextButton
                            review = null
                            work {
                                val selected=requireNotNull(receipt) { "رسید بانکی را انتخاب کنید." }
                                val uploaded=JahanApi.uploadHawala(selected.bytes,selected.mime).decodeAs<HawalaReceipt>()
                                val request=buildJsonObject {
                                    put("key",UUID.randomUUID().toString())
                                    put("payload",JsonObject(fields+("receipt_id" to JsonPrimitive(uploaded.id))))
                                }
                                JahanApi.rememberHawala(request);pending=request
                                val accepted=HawalaRemote.submit(request)
                                JahanApi.rememberHawala(null);pending=null;receipt=null
                                detail=HawalaRemote.detail(accepted.id);refresh()
                            }
                        }) { HawalaText("تأیید و ارسال") } })
                }
            } else if(tab==1) {
                var expanded by rememberSaveable { mutableStateOf(false) }
                if (manager) {
                    AdminPanelGroup {
                        AdminPanelRow("تنظیمات و گزارش حواله", Icons.Outlined.Settings) { if (!busy) tab = 2 }
                    }
                    AppTextField(query, { if (!busy) query = it.take(100) }, "", "جستجوی نام یا شماره")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { expanded = !expanded }, enabled = !busy) {
                            HawalaText(if (expanded) "بستن فیلتر" else if (status.isBlank() && currencyFilter.isBlank()) "وضعیت و ارز" else "فیلتر فعال")
                        }
                        TextButton(onClick = { page = 0; work { refresh() } }, enabled = !busy) { HawalaText("جستجو و تازه‌سازی") }
                    }
                }
                if (!manager) {
                    HawalaField("جستجوی نام یا شماره", query, !busy) { query = it.take(100) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { expanded = !expanded }, enabled = !busy) {
                            HawalaText(if (expanded) "بستن فیلتر" else if (status.isBlank() && currencyFilter.isBlank()) "وضعیت و ارز" else "فیلتر فعال")
                        }
                        TextButton(enabled = !busy, onClick = { page = 0; work { refresh() } }) { HawalaText("جستجو") }
                    }
                }
                if (expanded) {
                    HawalaChoice("وضعیت",status,listOf("")+HawalaRemote.statuses.keys.toList(),!busy,{if(it.isEmpty())"همه" else HawalaRemote.statuses[it].orEmpty()}){status=it}
                    HawalaChoice("ارز",currencyFilter,listOf("")+HawalaRemote.currencies,!busy,{it.ifEmpty{"همه"}}){currencyFilter=it}
                }
                if(rows.isEmpty() && !busy && message.isBlank()) HawalaText("درخواستی یافت نشد.")
                rows.forEach { row ->
                    if (manager) AdminPanelGroup {
                        AdminNavigationRow(row.recipient_name, Icons.AutoMirrored.Outlined.Send, row.amount + " " + row.currency + "\n" + row.created_at,
                            HawalaRemote.statuses[row.status].orEmpty()) {
                            work { detail = HawalaRemote.detail(row.id); preview = null }
                        }
                    } else OutlinedCard(onClick={work { detail=HawalaRemote.detail(row.id);preview=null }},Modifier.fillMaxWidth(),enabled=!busy) {
                        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            HawalaText(row.recipient_name, style = ArianaTypography.CardTitle)
                            HawalaText(row.amount+" "+row.currency, color = CustomerInk)
                            HawalaText(HawalaRemote.statuses[row.status].orEmpty() + " · " + customerHawalaDate(row.created_at), style = ArianaTypography.Secondary)
                        }
                    }
                }
                Row {
                    if(page>0) TextButton(onClick={page--;work{refresh()}},enabled=!busy){HawalaText("قبلی")}
                    if(rows.size==50) TextButton(onClick={page++;work{refresh()}},enabled=!busy){HawalaText("بعدی")}
                }
            } else if(manager) {
                TextButton(onClick = { work { refresh() } }, enabled = !busy) { HawalaText("تازه‌سازی") }
                settings?.let { s ->
                    var enabled by remember(s.revision) { mutableStateOf(s.enabled) }
                    var whatsapp by remember(s.revision) { mutableStateOf(s.whatsapp) }
                    var imo by remember(s.revision) { mutableStateOf(s.imo) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        HawalaText("فعال بودن حواله")
                        Switch(enabled, onCheckedChange = { enabled = it }, enabled = !busy)
                    }
                    HawalaField("شماره WhatsApp با کد کشور",whatsapp,!busy){whatsapp=it.take(16)}
                    HawalaField("شماره IMO با کد کشور",imo,!busy){imo=it.take(16)}
                    Button(onClick={work {
                        val wa=HawalaRemote.normalizedPhone(whatsapp);val im=HawalaRemote.normalizedPhone(imo)
                        require((wa.isBlank()||HawalaRemote.validPhone(wa))&&(im.isBlank()||HawalaRemote.validPhone(im))){"شماره‌ها را با کد کشور وارد کنید."}
                        settings=HawalaRemote.save(s.copy(enabled=enabled,whatsapp=wa,imo=im));message="تنظیمات ثبت شد."
                    }},enabled=!busy){HawalaText("ثبت تنظیمات")}
                }
                HawalaText("گزارش براساس وضعیت و ارز",style=MaterialTheme.typography.titleMedium)
                report.forEach { r -> HawalaText(HawalaRemote.statuses[r.status]+" · "+r.currency+" · "+r.count+" درخواست · "+r.amount) }
                HawalaText("مبالغ حواله از کیف پول کسر نمی‌شوند. رسید، تأیید پرداخت محسوب نمی‌شود.")
            }
            if (!manager) {
                if (detail == null) SegmentedControl(listOf("درخواست جدید", "درخواست‌های من"), tab, { if (!busy) tab = it })
                TextButton(onClick = { work { detail?.let { detail = HawalaRemote.detail(it.request.id) }; refresh() } },
                    enabled = !busy) { CustomerLabel("تازه‌سازی",color = LinkBlue) }
            }
        }
    }
}
@Composable
internal fun HawalaForm(user: UserProfile,receiptName: String?,bytes: ByteArray?,mime: String?,enabled: Boolean,
    choose: ()->Unit,remove: ()->Unit,submit: (Map<String,JsonElement>)->Unit,capturePhoto:(()->Unit)?=null) {
    var sender by rememberSaveable(user.id){mutableStateOf(user.fullName)}
    var senderPhone by rememberSaveable(user.id){mutableStateOf(user.phone)}
    var recipient by rememberSaveable{mutableStateOf("")};var recipientPhone by rememberSaveable{mutableStateOf("")}
    var country by rememberSaveable{mutableStateOf("")};var city by rememberSaveable{mutableStateOf("")}
    var amount by rememberSaveable{mutableStateOf("")};var currency by rememberSaveable{mutableStateOf(user.currency.name)}
    var description by rememberSaveable{mutableStateOf("")};var error by remember{mutableStateOf("")}
    Paper {
        Entry(amount, { amount = it.take(15) }, "مبلغ حواله", androidx.compose.ui.text.input.KeyboardType.Decimal, enabled = enabled)
        Entry(recipientPhone, { recipientPhone = it.take(20) }, "شماره تماس گیرنده", androidx.compose.ui.text.input.KeyboardType.Phone, enabled = enabled)
        BlueAction(if (receiptName == null) "افزودن رسید" else "تعویض رسید",enabled,onClick = choose)
    }
    var showDetails by rememberSaveable(user.id) { mutableStateOf(false) }
    if (!showDetails && enabled && receiptName == null) {
        TextButton(onClick = { showDetails = true }) {
            CustomerLabel("ادامه · ارز، مشخصات حواله و دوربین", color = LinkBlue)
        }
        return
    }
    HawalaChoice("نوع ارز",currency,HawalaRemote.currencies,enabled,{it}){currency=it}
    capturePhoto?.let { TextButton(onClick = it,enabled = enabled) { CustomerLabel("گرفتن عکس رسید حواله",color = LinkBlue) } }
    Paper {
        CustomerLabel("فرستنده",bold = true)
        Entry(sender,{sender=it.take(100)},"نام فرستنده",enabled = enabled)
        Entry(senderPhone,{senderPhone=it.take(20)},"شماره تماس فرستنده",androidx.compose.ui.text.input.KeyboardType.Phone,enabled = enabled)
        CustomerLabel("گیرنده و مقصد",bold = true)
        Entry(recipient,{recipient=it.take(100)},"نام گیرنده",enabled = enabled)
        Entry(country,{country=it.take(80)},"کشور مقصد",enabled = enabled)
        Entry(city,{city=it.take(80)},"شهر مقصد",enabled = enabled)
        HawalaField("توضیحات",description,enabled){description=it.take(2000)}
    }
    if(receiptName!=null) {
        HawalaText(receiptName+" · "+((bytes?.size?:0)/1024).toString()+" KB")
        if(mime?.startsWith("image/")==true && bytes!=null) coil.compose.AsyncImage(bytes,"پیش‌نمایش رسید",Modifier.fillMaxWidth().heightIn(max=240.dp))
        if(mime=="application/pdf" && bytes!=null) {
            val context=LocalContext.current
            var image by remember(bytes){mutableStateOf<Bitmap?>(null)}
            LaunchedEffect(bytes) { image=withContext(Dispatchers.IO){runCatching{receiptPreview(bytes,context.cacheDir)}.getOrNull()} }
            image?.let{Image(it.asImageBitmap(),"صفحه اول رسید PDF",Modifier.fillMaxWidth().heightIn(max=240.dp))}
        }
        TextButton(onClick=remove,enabled=enabled){HawalaText("حذف رسید")}
    }
    HawalaText("فرستادن رسید به‌معنای تأیید پرداخت نیست.", style = ArianaTypography.Secondary)
    if(error.isNotBlank()) HawalaText(error,color=ArianaColors.Error)
    Button(onClick={
        val sp=HawalaRemote.normalizedPhone(senderPhone);val rp=HawalaRemote.normalizedPhone(recipientPhone)
        if(listOf(sender,recipient,country,city).any{it.trim().length<2} || !HawalaRemote.validPhone(sp) ||
            !HawalaRemote.validPhone(rp)|| !HawalaRemote.validAmount(amount)||receiptName==null) error="نام‌ها، مقصد، شماره‌ها با کد کشور، مبلغ و رسید را کامل کنید."
        else { error="";submit(mapOf("sender_name" to sender.trim(),"sender_phone" to sp,"recipient_name" to recipient.trim(),
            "recipient_phone" to rp,"destination_country" to country.trim(),"destination_city" to city.trim(),
            "amount" to amount,"currency" to currency,"description" to description).mapValues{JsonPrimitive(it.value)}) }
    },enabled=enabled,modifier=Modifier.fillMaxWidth()){
        Icon(Icons.AutoMirrored.Outlined.Send,null);Spacer(Modifier.width(8.dp));HawalaText("ارسال درخواست حواله")
    }
}
@Composable
private fun HawalaField(label: String,value: String,enabled: Boolean,change: (String)->Unit) {
    OutlinedTextField(value,change,Modifier.fillMaxWidth(),enabled=enabled,shape = JahanStyle.ControlShape, colors = JahanStyle.fieldColors(), label={HawalaText(label)},singleLine=label!="توضیحات"&&label!="توضیحات مدیر",
        visualTransformation=androidx.compose.ui.text.input.VisualTransformation { value ->
            androidx.compose.ui.text.input.TransformedText(com.example.ui.components.latinDigitText(value.text),
                androidx.compose.ui.text.input.OffsetMapping.Identity)
        })
}
@Composable
private fun HawalaChoice(label: String,value: String,options: List<String>,enabled: Boolean,text: (String)->String,change: (String)->Unit) {
    var open by remember{mutableStateOf(false)}
    Box {
        OutlinedButton(onClick={open=true},enabled=enabled){HawalaText(label+": "+text(value))}
        DropdownMenu(open,{open=false}){options.forEach{item->DropdownMenuItem(text={HawalaText(text(item))},onClick={change(item);open=false})}}
    }
}
@Composable
private fun HawalaContacts(settings: HawalaSettings) {
    val context=LocalContext.current;val clipboard=LocalClipboardManager.current
    var fallback by remember{mutableStateOf("")}
    if(settings.whatsapp.isNotBlank()) OutlinedButton(onClick={
        val uri=Uri.parse("https://wa.me/"+settings.whatsapp.removePrefix("+"))
        try { context.startActivity(Intent(Intent.ACTION_VIEW,uri).setPackage("com.whatsapp")) }
        catch(_: Exception) { fallback=settings.whatsapp;runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,uri))} }
    }) { HawalaText("WhatsApp") }
    if(settings.imo.isNotBlank()) OutlinedButton(onClick={
        // IMO does not provide a verified public phone-chat deep link. Open the installed app,
        // copy the configured number, and show it explicitly instead of inventing a chat URL.
        fallback=settings.imo;clipboard.setText(AnnotatedString(settings.imo))
        val intent=context.packageManager.getLaunchIntentForPackage("com.imo.android.imoim")
        if(intent!=null) runCatching{context.startActivity(intent)}
    }) { androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.af_imo),"IMO",Modifier.size(24.dp));HawalaText(" IMO") }
    if(fallback.isNotBlank()) {
        HawalaText("شماره مسئول حواله: "+fallback)
        TextButton(onClick={clipboard.setText(AnnotatedString(fallback))}){HawalaText("کپی شماره")}
    }
}
private fun receiptPreview(bytes: ByteArray,cache: File): Bitmap {
    if(bytes.take(5).toByteArray().contentEquals("%PDF-".toByteArray())) {
        val file=File.createTempFile("hawala-preview-",".pdf",cache)
        try {
            file.writeBytes(bytes)
            ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use{fd->
                PdfRenderer(fd).use{renderer->renderer.openPage(0).use{page->
                    val width=900;val height=(width.toLong()*page.height/page.width).coerceIn(1,1600).toInt()
                    return Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888).also{it.eraseColor(android.graphics.Color.WHITE);page.render(it,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)}
                }}
            }
        } finally { file.delete() }
    }
    val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
    require(bounds.outWidth>0&&bounds.outHeight>0)
    var sample=1
    while(maxOf(bounds.outWidth,bounds.outHeight)/sample>1200) sample*=2
    return requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample}))
}

private fun customerHawalaDate(raw: String): String = runCatching {
    formatPersianDateTime(kotlin.time.Instant.parse(raw).toEpochMilliseconds())
}.getOrDefault(raw)
