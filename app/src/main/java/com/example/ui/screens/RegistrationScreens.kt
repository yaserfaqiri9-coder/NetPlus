package com.example.ui.screens

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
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
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.json.JSONArray
import org.json.JSONObject

internal class IdentityPhoto(val bytes: ByteArray)
internal fun prepareIdentityPhoto(context: Context,uri: Uri): IdentityPhoto {
    require(uri.scheme=="content")
    val bytes=context.contentResolver.openInputStream(uri).use { input ->
        requireNotNull(input);val out=ByteArrayOutputStream();val buffer=ByteArray(16384)
        while(true){val n=input.read(buffer);if(n<0)break;require(out.size()+n<=12_000_000){"تصویر بسیار بزرگ است."};out.write(buffer,0,n)}
        out.toByteArray()
    }
    val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
    require(bounds.outWidth in 1..16000&&bounds.outHeight in 1..16000){"تصویر معتبر انتخاب کنید."}
    var sample=1
    while(maxOf(bounds.outWidth,bounds.outHeight)/sample>2200)sample*=2
    var bitmap=requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample}))
    val orientation=runCatching{ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL)}.getOrDefault(1)
    val matrix=Matrix().apply{when(orientation){2->setScale(-1f,1f);3->setRotate(180f);4->setScale(1f,-1f);5->{setRotate(90f);postScale(-1f,1f)};6->setRotate(90f);7->{setRotate(270f);postScale(-1f,1f)};8->setRotate(270f)}}
    if(!matrix.isIdentity){val rotated=Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,matrix,true);if(rotated!==bitmap)bitmap.recycle();bitmap=rotated}
    val scale=minOf(1f,1600f/maxOf(bitmap.width,bitmap.height))
    if(scale<1){val scaled=Bitmap.createScaledBitmap(bitmap,(bitmap.width*scale).toInt().coerceAtLeast(1),(bitmap.height*scale).toInt().coerceAtLeast(1),true);if(scaled!==bitmap)bitmap.recycle();bitmap=scaled}
    try {
        for(quality in listOf(92,85,76,65)){
            val out=ByteArrayOutputStream();check(bitmap.compress(Bitmap.CompressFormat.JPEG,quality,out))
            if(out.size()<=1_572_864)return IdentityPhoto(out.toByteArray())
        }
        error("تصویر را با حجم کوچک‌تر انتخاب کنید.")
    }finally{bitmap.recycle()}
}
@Composable internal fun PrivateIdentityPreview(bytes: ByteArray,label: String) {
    val context=LocalContext.current
    AsyncImage(ImageRequest.Builder(context).data(bytes).memoryCachePolicy(CachePolicy.DISABLED)
        .diskCachePolicy(CachePolicy.DISABLED).build(),label,Modifier.fillMaxWidth().heightIn(max=230.dp))
}
@Composable private fun IdentityPhotoPicker(label: String,selfie: Boolean,photo: IdentityPhoto?,enabled: Boolean,
    onBusy:(Boolean)->Unit,onPhoto:(IdentityPhoto?)->Unit) {
    val context=LocalContext.current;val scope=rememberCoroutineScope()
    var error by remember{mutableStateOf("")}
    var capturePath by rememberSaveable{mutableStateOf<String?>(null)}
    fun selected(uri: Uri?,captured: Boolean=false) {
        if(uri==null){onBusy(false);return}
        scope.launch {
            try{onPhoto(withContext(Dispatchers.IO){prepareIdentityPhoto(context,uri)});error=""}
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
    OutlinedCard(Modifier.fillMaxWidth()){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(label,style=MaterialTheme.typography.titleSmall)
            photo?.let{PrivateIdentityPreview(it.bytes,label)}
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedButton(enabled=enabled,onClick={
                    onBusy(true);error=""
                    try{
                        val dir=File(context.cacheDir,"identity-capture").apply{mkdirs()}
                        val file=File.createTempFile("capture-",".jpg",dir);capturePath=file.absolutePath
                        camera.launch(FileProvider.getUriForFile(context,context.packageName+".identity-files",file))
                    }catch(_:Exception){capturePath?.let{File(it).delete()};capturePath=null;onBusy(false);error="دوربین این دستگاه در دسترس نیست؛ از انتخاب تصویر استفاده کنید."}
                }){Text(if(selfie)"گرفتن عکس سلفی" else "عکس گرفتن از تذکره")}
                TextButton(enabled=enabled,onClick={onBusy(true);pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))}){Text("انتخاب تصویر")}
            }
            if(photo!=null)TextButton(enabled=enabled,onClick={onPhoto(null)}){Text("حذف یا تعویض تصویر")}
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        }
    }
}
@Composable internal fun PhotoCustomerApplication(back:()->Unit) {
    val scope=rememberCoroutineScope()
    val fields=remember{mutableStateListOf("","","","","")}
    var document by remember{mutableStateOf<IdentityPhoto?>(null)};var selfie by remember{mutableStateOf<IdentityPhoto?>(null)}
    var docBusy by remember{mutableStateOf(false)};var selfieBusy by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)};var notice by remember{mutableStateOf("")}
    var intake by remember{mutableStateOf<RegistrationIntake?>(null)}
    var documentUpload by remember{mutableStateOf<RegistrationImage?>(null)};var selfieUpload by remember{mutableStateOf<RegistrationImage?>(null)}
    var pending by remember{mutableStateOf<JsonObject?>(null)}
    val locked=busy||docBusy||selfieBusy||pending!=null
    ReferenceFrame(Modifier.safeDrawingPadding()){
        Column{
            ReferenceTop("ثبت نام",back,null)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(24.ru),verticalArrangement=Arrangement.spacedBy(14.ru)){
                listOf("نام و تخلص","شماره موبایل","ولایت (اختیاری)","رمز عبور","تأیید رمز عبور").forEachIndexed{i,label->
                    Entry(fields[i],{if(!locked){if(i==1){intake=null;documentUpload=null;selfieUpload=null};fields[i]=it}},label,secret=i>=3)
                }
                IdentityPhotoPicker("تصویر تذکره",false,document,!locked,{docBusy=it}){document=it;documentUpload=null}
                IdentityPhotoPicker("عکس سلفی",true,selfie,!locked,{selfieBusy=it}){selfie=it;selfieUpload=null}
                Label("چهره و نوشته‌های تذکره واضح باشند. هویت توسط مدیر بررسی می‌شود.",size=14)
                if(busy||docBusy||selfieBusy)LinearProgressIndicator(Modifier.fillMaxWidth())
                if(notice.isNotBlank())Label(notice,size=14)
                Action(if(pending!=null)"پیگیری همان درخواست" else "ارسال درخواست",if(busy||docBusy||selfieBusy)null else ({
                    val phone=AfghanPhoneUtils.tryNormalizeToE164(fields[1])
                    if(pending==null&&(fields[0].trim().length<3||phone==null||fields[3].length<12||fields[3]!=fields[4]||document==null||selfie==null))
                        notice="نام، شماره معتبر، رمز حداقل 12 نویسه و هر دو تصویر را کامل کنید."
                    else{
                        busy=true;scope.launch{
                            try{
                                if(pending==null){
                                    val grant=intake?:RegistrationPhotosRemote.intake(checkNotNull(phone)).also{intake=it}
                                    notice="در حال بارگذاری تصاویر خصوصی…"
                                    val doc=documentUpload?:JahanApi.uploadRegistrationImage(grant,"document",checkNotNull(document).bytes,"image/jpeg").also{documentUpload=it}
                                    val face=selfieUpload?:JahanApi.uploadRegistrationImage(grant,"selfie",checkNotNull(selfie).bytes,"image/jpeg").also{selfieUpload=it}
                                    pending=buildJsonObject{
                                        put("name",fields[0].trim());put("phone",phone);put("province",fields[2].trim())
                                        put("password",fields[3]);put("confirmation",fields[4]);put("intake_id",grant.id);put("intake_token",grant.token)
                                        put("document_id",doc.id);put("selfie_id",face.id)
                                    }
                                }
                                notice=RegistrationPhotosRemote.submit(checkNotNull(pending))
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
                }),Modifier.fillMaxWidth())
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
    LaunchedEffect(revision){
        try{val result=JSONArray(JahanApi.request(HttpMethod.Get,"/api/manager/registrations").data);rows=(0 until result.length()).map(result::getJSONObject)}
        catch(e:CancellationException){throw e}catch(_:Exception){message="فهرست دریافت نشد؛ تأیید دومرحله‌ای و اتصال را بررسی کنید."}
    }
    Column(Modifier.fillMaxWidth().padding(12.dp)){
        Text("درخواست‌های ثبت‌نام");TextButton(onClick={revision++},enabled=!busy){Text("تازه‌سازی")}
        if(rows.isEmpty())Text("درخواستی در فهرست نیست.")
        Text(message)
        rows.forEach{row->TextButton(enabled=!busy,onClick={
            busy=true;document=null;selfie=null;legacy="";idChecked=false;faceChecked=false;phoneChecked=false;reason=""
            scope.launch{
                try{
                    val info=JSONObject(JahanApi.request(HttpMethod.Post,"/api/manager/registrations/"+row.getString("id"),buildJsonObject{put("action","inspect")}).data)
                    photos=info.optString("identityMethod")=="photos"
                    if(photos)coroutineScope{
                        val doc=async{JahanApi.downloadRegistrationImage(row.getString("id"),"document")}
                        val face=async{JahanApi.downloadRegistrationImage(row.getString("id"),"selfie")}
                        document=doc.await();selfie=face.await()
                    }else legacy=info.optString("nationalId")
                    selected=row;message=""
                }catch(e:CancellationException){throw e}catch(_:Exception){message="تصاویر خصوصی دریافت نشد؛ درخواست را دوباره بررسی کنید."}
                finally{busy=false}
            }
        }){Text(row.getString("name")+" · "+row.getString("phone"))}}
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
                if(photos){document?.let{PrivateIdentityPreview(it,"تصویر خصوصی تذکره")};selfie?.let{PrivateIdentityPreview(it,"عکس خصوصی سلفی")}
                    Row{Checkbox(faceChecked,{faceChecked=it},enabled=!busy);Text("چهره سلفی را با عکس تذکره مقایسه کردم.")}
                }else Text("مدرک درخواست قدیمی: "+legacy)
                Row{Checkbox(idChecked,{idChecked=it},enabled=!busy);Text("مشخصات و مدرک هویت را بررسی کردم.")}
                Row{Checkbox(phoneChecked,{phoneChecked=it},enabled=!busy);Text("مالکیت شماره را بررسی کردم.")}
                OutlinedTextField(reason,{reason=it.take(300)},label={Text("دلیل رد")},enabled=!busy)
                Text(message)
            }},confirmButton={TextButton(enabled=!busy&&idChecked&&phoneChecked&&(!photos||(faceChecked&&document!=null&&selfie!=null)),onClick={decide("approve")}){Text("تأیید حساب")}},
            dismissButton={TextButton(enabled=!busy&&reason.isNotBlank(),onClick={decide("reject")}){Text("رد درخواست")}})
    }
}
