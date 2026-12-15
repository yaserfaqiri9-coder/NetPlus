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
internal fun ManagerPasswordSettings(){
    val scope=rememberCoroutineScope()
    var mode by remember{mutableStateOf(0)}
    var primary by remember{mutableStateOf("")}
    var second by remember{mutableStateOf("")}
    var next by remember{mutableStateOf("")}
    var confirmation by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    fun choose(value:Int){primary="";second="";next="";confirmation="";message="";mode=if(mode==value)0 else value}
    TextButton(enabled=!busy,onClick={choose(1)}){Text("تغییر رمز اصلی")}
    TextButton(enabled=!busy,onClick={choose(2)}){Text("تغییر رمز امنیتی دوم")}
    if(mode!=0)Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text(if(mode==1)"تغییر رمز اصلی" else "تغییر رمز امنیتی دوم")
        OutlinedTextField(primary,{primary=it},label={Text("رمز اصلی فعلی")},singleLine=true,visualTransformation=PasswordVisualTransformation())
        OutlinedTextField(second,{second=it},label={Text("رمز امنیتی دوم فعلی")},singleLine=true,visualTransformation=PasswordVisualTransformation())
        OutlinedTextField(next,{next=it},label={Text(if(mode==1)"رمز اصلی جدید" else "رمز امنیتی دوم جدید")},singleLine=true,visualTransformation=PasswordVisualTransformation())
        OutlinedTextField(confirmation,{confirmation=it},label={Text("تکرار رمز جدید")},singleLine=true,visualTransformation=PasswordVisualTransformation())
        val ready=primary.isNotBlank()&&second.length>=12&&next.length>=12&&next.toByteArray(Charsets.UTF_8).size<=72&&next==confirmation&&next!=primary&&next!=second
        Button(enabled=!busy&&ready,onClick={
            busy=true;message=""
            scope.launch{
                try{
                    if(mode==1)JahanApi.request(HttpMethod.Post,"/api/auth/password/change",buildJsonObject{put("current_password",primary);put("second_password",second);put("password",next)})
                    else JahanApi.completeManagerSecondary("change",buildJsonObject{put("current_password",primary);put("current_second_password",second);put("second_password",next)})
                    primary="";second="";next="";confirmation="";mode=0;message="رمز تغییر کرد؛ نشست‌های دیگر باطل شدند."
                }catch(e:CancellationException){throw e}
                catch(e:Exception){message=managerSecretError(e);second=""}
                finally{busy=false}
            }
        }){Text("تأیید تغییر رمز")}
    }
    if(message.isNotEmpty())Text(message)
}
