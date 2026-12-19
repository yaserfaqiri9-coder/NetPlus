package com.example.ui.screens

import com.example.ui.theme.JahanStyle

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.remote.JahanApi
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

/** Password + independently held TOTP; neither a saved password nor a device-lock prompt. */
@Composable
internal fun LegacyManagerCodeScreen(firstLogin:Boolean,onExit:()->Unit,transfer:Boolean=false,onVerified:()->Unit={}) {
    val scope=rememberCoroutineScope();val context=LocalContext.current
    val sessionVersion by JahanApi.sessionStatus.collectAsState()
    var status by remember { mutableStateOf<JsonObject?>(null) }
    var secret by remember { mutableStateOf<String?>(null) }
    var factor by remember { mutableStateOf<String?>(null) }
    var importUri by remember { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf("") }
    var grant by remember { mutableStateOf("") }
    var primary by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var recovering by remember { mutableStateOf(false) }
    var legacy by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    fun flag(key:String)=status?.get(key)?.jsonPrimitive?.booleanOrNull==true
    LaunchedEffect(sessionVersion) {
        legacy=false;status=null;secret=null;factor=null;importUri=null;code=""
        try {
            val reply=JahanApi.request(HttpMethod.Get,"/api/auth/manager-code/status")
            status=JahanApi.json.parseToJsonElement(reply.data).jsonObject
        }catch(e:CancellationException){throw e}
        catch(_:Exception){error="وضعیت رمزساز دریافت نشد؛ اتصال را بررسی و دوباره وارد شوید."}
    }
    if(legacy) { ManagerPasskeyScreen(firstLogin,onExit);return }
    val setup=transfer||recovering||!flag("enrolled")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(24.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(if(setup)"فعال‌سازی رمزساز مدیر" else "کد امنیتی مدیر",style=MaterialTheme.typography.headlineSmall)
        Text("کد شش‌رقمی رمزساز شخصی خود را وارد کنید. Google Authenticator اجباری نیست.")
        if(status==null)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(setup&&secret==null&&status!=null) {
            val needsGrant=!flag("can_enroll")&&!flag("bootstrap")
            if(needsGrant) {
                Text("ثبت یا بازیابی رمزساز به احراز هویت مستقل مالک نیاز دارد. رمز اصلی به‌تنهایی کافی نیست.")
                OutlinedTextField(grant,{grant=it.trim()},shape = JahanStyle.ControlShape, colors = JahanStyle.fieldColors(), label={Text("کد خصوصی انتقال یا بازیابی")},singleLine=true,
                    visualTransformation=PasswordVisualTransformation())
            }
            Button(enabled=!busy&&(!needsGrant||grant.length==43),onClick={
                busy=true;error=""
                scope.launch {
                    try {
                        val reply=JahanApi.request(HttpMethod.Post,"/api/auth/manager-code/enroll",buildJsonObject{
                            put("label","رمزساز شخصی جهان‌نت")
                            if(needsGrant)put("grant",grant)
                        })
                        val value=JahanApi.json.parseToJsonElement(reply.data).jsonObject
                        secret=value.getValue("secret").jsonPrimitive.content
                        factor=value.getValue("id").jsonPrimitive.content
                        importUri=value["uri"]?.jsonPrimitive?.content
                        grant=""
                    }catch(e:CancellationException){throw e}
                    catch(_:Exception){error="فعال‌سازی تأیید نشد. اعتبار مجوز، اتصال و تازه‌بودن ورود را بررسی کنید."}
                    finally{busy=false}
                }
            }) { Text(if(busy)"در حال بررسی…" else "آماده‌سازی رمزساز") }
            if(flag("legacy_available")&&!flag("can_enroll")&&!recovering) {
                TextButton(enabled=!busy,onClick={legacy=true}) { Text("انتقال با کلید معتبر قبلی (اختیاری)") }
            }
        }
        secret?.let { value->
            Text("این کلید را فقط در رمزساز استاندارد خود ثبت کنید؛ آن را برای دیگران نفرستید.")
            SelectionContainer { Text(value) }
            importUri?.let { uri->
                TextButton(onClick={
                    try{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
                    catch(_:Exception){error="رمزساز نصب‌شده این پیوند را باز نکرد؛ کلید بالا را دستی ثبت کنید."}
                }) { Text("افزودن به رمزساز نصب‌شده") }
            }
        }
        if((!setup||secret!=null)&&status!=null) {
            if(flag("bootstrap")) {
                OutlinedTextField(primary,{primary=it},shape = JahanStyle.ControlShape, colors = JahanStyle.fieldColors(), label={Text("رمز موقت فعلی")},singleLine=true,visualTransformation=PasswordVisualTransformation())
                OutlinedTextField(next,{next=it},shape = JahanStyle.ControlShape, colors = JahanStyle.fieldColors(), label={Text("رمز اصلی شخصی جدید")},singleLine=true,visualTransformation=PasswordVisualTransformation())
                OutlinedTextField(confirmation,{confirmation=it},shape = JahanStyle.ControlShape, colors = JahanStyle.fieldColors(), label={Text("تکرار رمز اصلی جدید")},singleLine=true,visualTransformation=PasswordVisualTransformation())
            }
            OutlinedTextField(code,{code=com.example.domain.model.AfghanPhoneUtils.toAsciiDigits(it).filter(Char::isDigit).take(6)},
                shape = JahanStyle.ControlShape, colors = JahanStyle.fieldColors(), label={Text("کد امنیتی شش‌رقمی")},singleLine=true,
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword))
            Button(enabled=!busy&&code.length==6&&(!flag("bootstrap")||(primary.isNotBlank()&&next.length>=12&&next==confirmation&&next!=primary)),
                onClick={
                    busy=true;error=""
                    scope.launch {
                        try {
                            JahanApi.completeManagerCode(buildJsonObject {
                                put("code",code);factor?.let{put("factor_id",it)}
                                if(flag("bootstrap")){put("current_password",primary);put("password",next)}
                            },activate=flag("bootstrap"))
                            code="";primary="";next="";confirmation="";secret=null;importUri=null
                            onVerified()
                        }catch(e:CancellationException){throw e}
                        catch(_:Exception){error="کد تأیید نشد؛ کد تازه و ساعت رمزساز را بررسی کنید. پس از تلاش‌های زیاد یا ورود قدیمی، دوباره وارد شوید.";code=""}
                        finally{busy=false}
                    }
                }) { Text(if(busy)"در حال تأیید…" else "تأیید و ادامه") }
        }
        if(!setup&&status!=null)TextButton(enabled=!busy,onClick={recovering=true;code="";error=""}) { Text("انتقال به گوشی جدید یا بازیابی رمزساز") }
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        TextButton(enabled=!busy,onClick=onExit) { Text(if(transfer)"بستن" else "خروج از حساب") }
    }
}
