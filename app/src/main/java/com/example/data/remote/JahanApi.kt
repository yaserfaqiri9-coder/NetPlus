package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

class JahanApiException(val statusCode: Int, val code: String, message: String) : IllegalStateException(message)

@Serializable
data class JahanUser(val id: String, val email: String? = null, val phone: String? = null,
    @SerialName("app_metadata") val appMetadata: JsonObject = JsonObject(emptyMap()))
@Serializable
data class JahanSession(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresIn: Int = 900,
    val user: JahanUser,
    val aal: String,
    @SerialName("session_id") val sessionId: String,
    val expiresAt: Long = 0,
    val amr: List<JahanAuthMethod> = emptyList(),
    @SerialName("manager_auth_policy") val managerAuthPolicy: String? = null,
)
@Serializable data class JahanAuthMethod(val method:String)
@Serializable
data class JahanFactor(val id: String, @SerialName("friendly_name") val friendlyName: String? = null,
    @SerialName("factor_type") val factorType: String, val status: String) {
    val isVerified get() = status == "verified"
}
@Serializable
data class JahanEnrollment(val id: String, val secret: String)

class JahanResult(val data: String) {
    inline fun <reified T> decodeAs(): T = JahanApi.json.decodeFromString(data)
    inline fun <reified T> decodeList(): List<T> = JahanApi.json.decodeFromString(data)
    inline fun <reified T> decodeSingle(): T = if (data.trimStart().startsWith("[")) decodeList<T>().single() else decodeAs()
    inline fun <reified T> decodeSingleOrNull(): T? = if (data.trim() == "null") null else
        if (data.trimStart().startsWith("[")) decodeList<T>().singleOrNull() else decodeAs()
}

/** One bounded HTTP client; persisted credentials are encrypted by the Android Keystore. */
@Serializable
data class PendingPurchase(val product:String,val custom:Long?,val recipient:String,val notes:String,val key:String,val currency:String,val price:Long,val submitted:Boolean=true,val finalCustomer:String?=null)

object JahanApi {
    fun pendingPurchase(user:String):PendingPurchase? =
        if(currentUserOrNull()?.id!=user) null else drafts["purchase-"+user]?.let { json.decodeFromString<PendingPurchase>(it) }
    suspend fun rememberPurchase(user:String,purchase:PendingPurchase) = withContext(Dispatchers.IO) {
        draftLock.withLock {
            check(currentUserOrNull()?.id==user)
            val old=pendingPurchase(user)
            check(old==null || !old.submitted || old==purchase) { "ابتدا نتیجهٔ خرید قبلی را پیگیری کنید." }
            persistDraft("purchase-"+user,json.encodeToString(PendingPurchase.serializer(),purchase))
        }
    }
    suspend fun finishPurchase(user:String,key:String) = withContext(Dispatchers.IO) {
        draftLock.withLock {
            if(pendingPurchase(user)?.key==key) persistDraft("purchase-"+user,null)
        }
    }
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private lateinit var context: android.app.Application
    private val lock = Mutex()
    private val draftLock = Mutex()
    @Volatile private var drafts: Map<String,String> = emptyMap()
    private fun restoreDrafts(user: String?) {
        drafts = if(user==null) emptyMap() else listOf("purchase-"+user,"hawala-"+user)
            .mapNotNull { name -> readSecret(name)?.let { name to it } }.toMap()
    }
    // Update memory only after the encrypted write is durable. Never send a mutation first.
    private fun persistDraft(name: String,value: String?) {
        storeSecret(name,value)
        drafts = if(value==null) drafts-name else drafts+(name to value)
    }
    @Volatile private var session: JahanSession? = null
    private val persistenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var initialization: Deferred<Unit>? = null
    val sessionStatus = MutableStateFlow(0)
    val awaitingApproval = MutableStateFlow(false)
    private val approvalLock = Mutex()
    private val approvalKey = "pending-approval-v1"

    suspend fun rememberApproval(reply:JsonObject) = withContext(Dispatchers.IO) {
        awaitInitialization()
        val id=reply["approval_id"]?.jsonPrimitive?.content ?: return@withContext
        val proof=reply["approval_token"]?.jsonPrimitive?.content ?: return@withContext
        approvalLock.withLock {
            if(session!=null)return@withLock
            storeSecret(approvalKey,buildJsonObject{ put("approval_id",id);put("approval_token",proof) }.toString())
            awaitingApproval.value=true
            runCatching { com.example.OrderAlerts.schedule(context) }
        }
    }

    private fun forgetApproval() {
        if(awaitingApproval.value) {
            storeSecret(approvalKey,null)
            awaitingApproval.value=false
            context.getSystemService(android.app.NotificationManager::class.java).cancel(719)
        }
    }
    suspend fun cancelApproval() = withContext(Dispatchers.IO) { approvalLock.withLock { forgetApproval() } }

    // Only the foreground can redeem a claim. A background job can notify, never start a session.
    suspend fun checkApproval(checkOnly:Boolean):String? = withContext(Dispatchers.IO) {
        awaitInitialization()
        approvalLock.withLock {
            if(session!=null || !awaitingApproval.value)return@withLock null
            val stored=readSecret(approvalKey) ?: return@withLock null
            val payload=json.parseToJsonElement(stored).jsonObject
            val response=try {
                request(HttpMethod.Post,"/api/auth/approval",buildJsonObject {
                    payload.forEach { (name,value)->put(name,value) };put("check_only",checkOnly)
                },false)
            } catch(e:JahanApiException) {
                if(e.code!="approval_expired") throw e
                if(!checkOnly)forgetApproval()
                return@withLock "expired"
            }
            val status=response.decodeAs<JsonObject>()["registration_status"]?.jsonPrimitive?.content
            if(status!=null) {
                if(status=="rejected" && !checkOnly)forgetApproval()
                return@withLock status
            }
            if(checkOnly || session!=null)return@withLock null
            save(response)
            "activated"
        }
    }
    private val http = HttpClient(OkHttp) {
        followRedirects = false
        engine { config { connectTimeout(8, TimeUnit.SECONDS); callTimeout(15, TimeUnit.SECONDS) } }
    }
    @Synchronized fun initialize(value: Context) {
        if (::context.isInitialized) return
        context = value.applicationContext as android.app.Application
        // Keystore access and disk reads must not block Activity.onCreate.
        initialization = persistenceScope.async {
            session = runCatching { readSecret("session")?.let { json.decodeFromString<JahanSession>(it) } }.getOrNull()
            awaitingApproval.value=session==null && runCatching { readSecret(approvalKey)!=null }.getOrDefault(false)
            restoreDrafts(session?.user?.id)
            sessionStatus.value++
        }
    }
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "jahannet-native-session-v1"
        return (store.getKey(alias, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    private fun storeSecret(name: String, value: String?) {
        if (!::context.isInitialized) return
        val prefs = context.getSharedPreferences("jahannet-private-v1", Context.MODE_PRIVATE)
        if (value == null) { check(prefs.edit().remove(name).commit()); return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        check(prefs.edit().putString(name, Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit())
    }
    private fun readSecret(name: String): String? {
        if (!::context.isInitialized) return null
        val text = context.getSharedPreferences("jahannet-private-v1", Context.MODE_PRIVATE).getString(name, null) ?: return null
        val bytes = Base64.decode(text, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12))) }
        return cipher.doFinal(bytes.copyOfRange(12, bytes.size)).toString(Charsets.UTF_8)
    }
    fun currentSessionOrNull() = session
    fun currentUserOrNull() = session?.user
    fun currentAccessTokenOrNull() = session?.accessToken
    val mfaActive get() = session?.aal == "aal2"
    val managerSecondaryActive get() = session?.aal == "aal1" && session?.managerAuthPolicy == "dual-static-password-v2" &&
        session?.amr?.any { it.method == "password" } == true && session?.amr?.any { it.method == "secondary_password" } == true &&
        session?.amr?.none { it.method == "oauth" } == true
    val managerVerified get() = managerSecondaryActive || mfaActive
    val managerCodeActive get() = mfaActive && session?.amr?.any { it.method=="totp" }==true
    suspend fun awaitInitialization() { initialization?.await() }
    suspend fun clearSession() = withContext(Dispatchers.IO) {
        awaitInitialization()
        if(::context.isInitialized) com.example.OrderAlerts.clear(context)
        session = null; drafts = emptyMap(); storeSecret("session", null); sessionStatus.value++
    }
    private suspend fun save(result: JahanResult) = withContext(Dispatchers.IO) {
        val fresh = result.decodeAs<JahanSession>()
        val stored = fresh.copy(expiresAt = System.currentTimeMillis() + fresh.expiresIn * 1000L)
        if (session != null && session?.sessionId != stored.sessionId) com.example.OrderAlerts.clear(context)
        storeSecret("session", json.encodeToString(JahanSession.serializer(), stored))
        if(session?.user?.id != stored.user.id) restoreDrafts(stored.user.id)
        session = stored; forgetApproval(); sessionStatus.value++
    }
    private suspend fun validToken(expired: String? = null): String = lock.withLock {
        val old = checkNotNull(session) { "Authentication required" }
        if (old.accessToken == expired || old.expiresAt <= System.currentTimeMillis() + 60_000) {
            try { save(request(HttpMethod.Post, "/api/auth/refresh", buildJsonObject { put("refresh_token", old.refreshToken) }, false)) }
            catch (e: JahanApiException) { if (session === old && e.statusCode in setOf(401, 403)) clearSession(); throw e }
        }
        checkNotNull(session).accessToken
    }
    suspend fun request(method: HttpMethod, path: String, payload: JsonObject? = null, authenticated: Boolean = true): JahanResult = withContext(Dispatchers.IO) {
        require(path.startsWith("/api/") && !path.contains(".."))
        awaitInitialization()
        val ownerSession = session?.sessionId
        val bearer = if (authenticated) validToken() else null
        if (authenticated) check(session?.sessionId == ownerSession)
        suspend fun send(bearer: String?) = http.request(JahanConfig.url.trimEnd('/') + path) {
            this.method = method
            if (bearer != null) header(HttpHeaders.Authorization, "Bearer $bearer")
            if (payload != null) { contentType(ContentType.Application.Json); setBody(payload.toString()) }
        }
        var response = send(bearer)
        var text = response.bodyAsText()
        if (bearer != null && response.status.value == 401 && session?.sessionId == ownerSession &&
            runCatching { json.parseToJsonElement(text).jsonObject["code"]?.jsonPrimitive?.content }.getOrNull() == "session_expired") {
            val renewed = validToken(bearer)
            check(session?.sessionId == ownerSession)
            response = send(renewed)
            text = response.bodyAsText()
        }
        if (response.status.value !in 200..299) {
            val error = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            throw JahanApiException(response.status.value, error?.get("code")?.jsonPrimitive?.content ?: "http_error",
                error?.get("message")?.jsonPrimitive?.content ?: "Server request failed")
        }
        JahanResult(text)
    }
    suspend fun select(table: String, filters: Map<String, String> = emptyMap(), order: String = "id.asc", limit: Int = 500, offset: Int = 0): JahanResult {
        require(table.matches(Regex("[a-z_]+")))
        val query = Parameters.build { filters.forEach { (k, v) -> append(k, "eq.$v") }; append("order", order); append("limit", "$limit"); append("offset", "$offset") }.formUrlEncode()
        return request(HttpMethod.Get, "/api/data/$table?$query")
    }
    suspend fun rpc(name: String, payload: JsonObject = buildJsonObject {}): JahanResult = request(HttpMethod.Post, "/api/rpc/$name", payload)
    suspend fun upsert(table: String, payload: JsonObject) = request(HttpMethod.Post, "/api/data/$table", payload)
    suspend fun update(table: String, field: String, value: String, payload: JsonObject) =
        request(HttpMethod.Patch, "/api/data/$table?${field.encodeURLParameter()}=${value.encodeURLParameter()}", payload)
    suspend fun signIn(login: String, password: String): String {
        val response=request(HttpMethod.Post, "/api/auth/password", buildJsonObject { put("login", login); put("password", password); put("auto_activate",true) }, false)
        val reply=json.parseToJsonElement(response.data).jsonObject
        when(reply["registration_status"]?.jsonPrimitive?.content){
            "pending" -> { rememberApproval(reply); throw IllegalArgumentException("درخواست ثبت‌نام در انتظار تأیید مدیر است.") }
            "rejected" -> throw IllegalArgumentException("درخواست رد شد. "+reply["reason"]?.jsonPrimitive?.content.orEmpty()+"؛ معلومات را اصلاح و دوباره ثبت‌نام کنید.")
        }
        save(response)
        return checkNotNull(session).user.id
    }
    suspend fun signOut() { try { request(HttpMethod.Post, "/api/auth/logout", buildJsonObject {}) } finally { clearSession() } }
    suspend fun completeManagerSecondary(operation:String,payload:JsonObject) {
        require(operation in setOf("verify","enroll","change"))
        save(request(HttpMethod.Post,"/api/auth/manager-secret/$operation",payload))
    }
    suspend fun completeManagerCode(payload:JsonObject,activate:Boolean=false) {
        save(request(HttpMethod.Post,"/api/auth/manager-code/"+if(activate)"activate" else "verify",payload))
    }
    suspend fun completePasskey(response: JsonObject) {
        save(request(HttpMethod.Post, "/api/auth/passkey/verify", response))
    }
    suspend fun factors(): List<JahanFactor> = request(HttpMethod.Get, "/api/auth/mfa/factors").decodeList()
    suspend fun enroll(label: String): JahanEnrollment = request(HttpMethod.Post, "/api/auth/mfa/enroll", buildJsonObject { put("label", label) }).decodeAs()
    suspend fun verifyFactor(id: String, code: String) { save(request(HttpMethod.Post, "/api/auth/mfa/verify", buildJsonObject { put("factor_id", id); put("code", code) })) }
    suspend fun unenroll(id: String) { request(HttpMethod.Delete, "/api/auth/mfa/factors/$id") }
    suspend fun upload(bucket: String, path: String, bytes: ByteArray, mime: String) {
        val response = http.post(JahanConfig.url.trimEnd('/') + "/api/files/$bucket/$path") {
            header(HttpHeaders.Authorization, "Bearer ${validToken()}"); contentType(ContentType.parse(mime)); setBody(bytes)
        }
        check(response.status.value in 200..299) { "File upload failed" }
    }
    suspend fun uploadRegistrationImage(intake: RegistrationIntake,kind: String,bytes: ByteArray,mime: String): RegistrationImage {
        require(kind in setOf("document","selfie") && bytes.size in 1..1_572_864 && JahanConfig.isConfigured)
        val response=http.post(JahanConfig.url.trimEnd('/')+"/api/auth/registration-intake/"+intake.id+"/"+kind) {
            header(HttpHeaders.Authorization,"Bearer "+intake.token)
            contentType(ContentType.parse(mime));setBody(bytes)
        }
        check(response.status.value in 200..299) { "بارگذاری تصویر تأیید نشد؛ اتصال و حجم فایل را بررسی کنید." }
        return JahanResult(response.bodyAsText()).decodeAs()
    }
    suspend fun downloadRegistrationImage(id: String,kind: String): ByteArray {
        require(id.matches(Regex("[0-9a-fA-F-]{36}")) && kind in setOf("document","selfie"))
        val response=http.get(JahanConfig.url.trimEnd('/')+"/api/manager/registrations/"+id+"/documents/"+kind) {
            header(HttpHeaders.Authorization,"Bearer "+validToken())
        }
        check(response.status.value in 200..299) { "تصویر خصوصی دریافت نشد." }
        return response.body()
    }
    fun pendingHawala(): JsonObject? = currentUserOrNull()?.id?.let { user ->
        drafts["hawala-" + user]?.let { json.parseToJsonElement(it).jsonObject }
    }
    suspend fun rememberHawala(value: JsonObject?) = withContext(Dispatchers.IO) {
        draftLock.withLock {
            val user = checkNotNull(currentUserOrNull()).id
            persistDraft("hawala-" + user, value?.toString())
        }
    }
    suspend fun uploadHawala(bytes: ByteArray, mime: String): JahanResult {
        require(bytes.size in 1..2_097_152)
        val response = http.post(JahanConfig.url.trimEnd('/') + "/api/hawala/receipts") {
            header(HttpHeaders.Authorization, "Bearer ${validToken()}")
            contentType(ContentType.parse(mime)); setBody(bytes)
        }
        val text = response.bodyAsText()
        if (response.status.value !in 200..299) throw JahanApiException(response.status.value, "receipt_upload_failed", "رسید بارگذاری نشد؛ نوع، حجم فایل و اتصال را بررسی کنید.")
        return JahanResult(text)
    }
    suspend fun downloadHawala(id: String): ByteArray {
        require(id.matches(Regex("[0-9a-fA-F-]{36}")))
        val response = http.get(JahanConfig.url.trimEnd('/') + "/api/hawala/receipts/" + id) {
            header(HttpHeaders.Authorization, "Bearer ${validToken()}")
        }
        check(response.status.value in 200..299) { "دسترسی به رسید ممکن نیست." }
        return response.body()
    }
    suspend fun download(bucket: String, path: String): ByteArray {
        val response = http.get(JahanConfig.url.trimEnd('/') + "/api/files/$bucket/$path") { header(HttpHeaders.Authorization, "Bearer ${validToken()}") }
        check(response.status.value in 200..299) { "File access denied" }; return response.body()
    }
}
