package com.example.ui.screens

import com.example.ui.theme.JahanStyle

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.remote.JahanApi
import com.example.data.remote.JahanApiException
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

internal fun managerSecretError(e:Exception):String = when((e as? JahanApiException)?.code){
    "secondary_password_rejected" -> "رمز امنیتی دوم پذیرفته نشد."
    "independent_password_required" -> "رمز امنیتی دوم باید با رمز اصلی متفاوت باشد."
    "secondary_recovery_required" -> "مجوز خصوصی فعال‌سازی یا بازیابی معتبر لازم است."
    "primary_login_required" -> "مهلت ورود اولیه پایان یافته؛ دوباره با رمز اصلی وارد شوید."
    "authentication_rate_limit","rate_limit" -> "محدودیت تلاش فعال شده است؛ کمی بعد دوباره تلاش کنید."
    "secondary_password_format" -> "رمز دوم باید حداقل 12 نویسه و حداکثر 72 بایت باشد."
    else -> "تأیید انجام نشد؛ اتصال و مشخصات واردشده را بررسی کنید."
}
@Composable
internal fun ManagerCodeScreen(firstLogin:Boolean,onExit:()->Unit,transfer:Boolean=false,onVerified:()->Unit={}) {
    val scope=rememberCoroutineScope()
    val sessionVersion by JahanApi.sessionStatus.collectAsState()
    var status by remember{mutableStateOf<JsonObject?>(null)}
    var second by remember{mutableStateOf("")}
    var confirmation by remember{mutableStateOf("")}
    var grant by remember{mutableStateOf("")}
    var oldPrimary by remember{mutableStateOf("")}
    var newPrimary by remember{mutableStateOf("")}
    var confirmPrimary by remember{mutableStateOf("")}
    var recovering by remember{mutableStateOf(transfer)}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    fun flag(key:String)=status?.get(key)?.jsonPrimitive?.booleanOrNull==true
    LaunchedEffect(sessionVersion){
        status=null;second="";confirmation="";grant=""
        try{
            val reply=JahanApi.request(HttpMethod.Get,"/api/auth/manager-secret/status")
            status=JahanApi.json.parseToJsonElement(reply.data).jsonObject
        }catch(e:CancellationException){throw e}
        catch(e:Exception){error=managerSecretError(e)}
    }
    val setup=recovering||!flag("enrolled")
    fun valid(value:String)=value.length>=12&&value.toByteArray(Charsets.UTF_8).size<=72
    @Composable fun password(value:String,change:(String)->Unit,label:String){
        OutlinedTextField(value,change,shape = JahanStyle.ControlShape, colors = JahanStyle.fieldColors(), label={Text(label)},singleLine=true,
            modifier=Modifier.fillMaxWidth(),visualTransformation=PasswordVisualTransformation(),
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)){
        Text(if(setup)"تعیین رمز امنیتی دوم" else "رمز امنیتی دوم",style=MaterialTheme.typography.headlineSmall)
        Text(if(setup)"رمز شخصی و متفاوت از رمز اصلی تعیین کنید؛ حداقل 12 نویسه." else "رمز امنیتی دوم شخصی خود را وارد کنید.")
        if(status==null)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(status!=null){
            val needsGrant=setup&&!flag("can_enroll")
            if(needsGrant){
                Text("ثبت اولیه یا بازیابی فقط پس از احراز مستقل هویت مالک انجام می‌شود.")
                password(grant,{grant=it.trim()},"مجوز خصوصی فعال‌سازی یا بازیابی")
            }
            if(setup&&flag("bootstrap")){
                password(oldPrimary,{oldPrimary=it},"رمز موقت فعلی")
                password(newPrimary,{newPrimary=it},"رمز اصلی شخصی جدید")
                password(confirmPrimary,{confirmPrimary=it},"تکرار رمز اصلی جدید")
            }
            password(second,{second=it},"رمز امنیتی دوم")
            if(setup)password(confirmation,{confirmation=it},"تکرار رمز امنیتی دوم")
            val ready=valid(second)&&(!setup||second==confirmation)&&(!needsGrant||grant.length==43)&&
                (!setup||!flag("bootstrap")||(oldPrimary.isNotBlank()&&valid(newPrimary)&&newPrimary==confirmPrimary&&newPrimary!=second))
            Button(enabled=!busy&&ready,onClick={
                busy=true;error=""
                scope.launch{
                    try{
                        JahanApi.completeManagerSecondary(if(setup)"enroll" else "verify",buildJsonObject{
                            put("second_password",second)
                            if(needsGrant)put("grant",grant)
                            if(setup&&flag("bootstrap")){put("current_password",oldPrimary);put("password",newPrimary)}
                        })
                        second="";confirmation="";grant="";oldPrimary="";newPrimary="";confirmPrimary=""
                        onVerified()
                    }catch(e:CancellationException){throw e}
                    catch(e:Exception){error=managerSecretError(e);second="";confirmation=""}
                    finally{busy=false}
                }
            }){Text(if(busy)"در حال بررسی…" else if(setup)"ثبت رمز امنیتی دوم" else "تأیید و ادامه")}
            if(!setup)TextButton(enabled=!busy,onClick={recovering=true;second="";error=""}){Text("بازیابی رمز امنیتی دوم")}
        }
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        TextButton(enabled=!busy,onClick=onExit){Text(if(transfer)"بستن" else "خروج از حساب")}
    }
}
