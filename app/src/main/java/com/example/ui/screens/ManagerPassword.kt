package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.remote.JahanApi
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

@Composable
internal fun ManagerPasswordSettings() {
    val scope=rememberCoroutineScope()
    var open by remember{mutableStateOf(false)}
    var transfer by remember{mutableStateOf(false)}
    var old by remember{mutableStateOf("")}
    var next by remember{mutableStateOf("")}
    var confirmation by remember{mutableStateOf("")}
    var code by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    TextButton(enabled=!busy,onClick={old="";next="";confirmation="";code="";message="";open=!open}){Text(if(open)"بستن" else "تغییر رمز مدیر")}
    TextButton(enabled=!busy,onClick={transfer=true}){Text("ثبت رمزساز روی گوشی جدید")}
    if(transfer)AlertDialog(onDismissRequest={transfer=false},confirmButton={},text={
        Box(Modifier.heightIn(max=520.dp)){
            ManagerCodeScreen(false,{transfer=false},transfer=true,onVerified={transfer=false;message="رمزساز جدید تأیید شد؛ نشست‌های قبلی باطل شدند."})
        }
    })
    if(open)Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedTextField(old,{old=it},label={Text("رمز فعلی")},singleLine=true,visualTransformation=PasswordVisualTransformation())
        OutlinedTextField(next,{next=it},label={Text("رمز جدید")},singleLine=true,visualTransformation=PasswordVisualTransformation())
        OutlinedTextField(confirmation,{confirmation=it},label={Text("تکرار رمز جدید")},singleLine=true,visualTransformation=PasswordVisualTransformation())
        OutlinedTextField(code,{code=com.example.domain.model.AfghanPhoneUtils.toAsciiDigits(it).filter(Char::isDigit).take(6)},label={Text("کد تازهٔ رمزساز")},singleLine=true)
        Button(enabled=!busy&&old.isNotBlank()&&next.length>=12&&next==confirmation&&old!=next&&code.length==6,onClick={
            busy=true
            scope.launch {
                try{
                    JahanApi.request(HttpMethod.Post,"/api/auth/password/change",buildJsonObject{put("current_password",old);put("password",next);put("code",code)})
                    old="";next="";confirmation="";code="";open=false;message="رمز اصلی تغییر کرد."
                }catch(e:CancellationException){throw e}
                catch(_:Exception){message="تغییر رمز تأیید نشد؛ رمز فعلی و کد تازه را بررسی کنید.";code=""}
                finally{busy=false}
            }
        }){Text("تأیید تغییر رمز")}
    }
    if(message.isNotEmpty())Text(message)
}
