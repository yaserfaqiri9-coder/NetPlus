package com.example.data.remote

import io.ktor.http.HttpMethod
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable data class RegistrationIntake(val id: String,val token: String,val expires_in: Int)
@Serializable data class RegistrationImage(val id: String,val kind: String,val mime: String,val size: Int)
object RegistrationPhotosRemote {
    suspend fun intake(phone: String): RegistrationIntake {
        check(JahanConfig.isConfigured)
        return JahanApi.request(HttpMethod.Post,"/api/auth/registration-intake",
            buildJsonObject{put("phone",phone)},authenticated=false).decodeAs()
    }
    suspend fun submit(payload: JsonObject): String {
        check(JahanConfig.isConfigured)
        val result=JahanApi.request(HttpMethod.Post,"/api/auth/register",buildJsonObject{
            payload.forEach { (name,value)->put(name,value) };put("auto_activate",true)
        },authenticated=false).decodeAs<JsonObject>()
        JahanApi.rememberApproval(result)
        return result.getValue("message").jsonPrimitive.content
    }
}
