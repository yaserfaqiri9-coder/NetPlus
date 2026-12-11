"""Replace the transport adapters while keeping the existing screens/domain contracts."""
from pathlib import Path
import re
root=Path(__file__).resolve().parents[2]
remote=root/'app/src/main/java/com/example/data/remote'
for folder in ['main','test','androidTest']:
 for p in (root/('app/src/'+folder)).rglob('*.kt'):
  s=p.read_text(encoding='utf-8-sig')
  s=s.replace('SupabaseConfig','JahanConfig').replace('SupabaseRemoteDataSource','JahanRemoteDataSource')
  s=s.replace('io.github.jan.supabase.postgrest.exception.PostgrestRestException','com.example.data.remote.JahanApiException')
  s=s.replace('io.github.jan.supabase.exceptions.RestException','com.example.data.remote.JahanApiException')
  p.write_text(s,encoding='utf-8')
for name in ['SupabaseRemoteDataSource.kt','SupabaseConfig.kt']:
 (remote/name).unlink(missing_ok=True)
p=remote/'AdminReportingRemote.kt';s=p.read_text(encoding='utf-8')
s=re.sub(r'^import io.github.jan.supabase.*\n','',s,flags=re.M)
s=s.replace('.auth.awaitInitialization()', '.awaitInitialization()').replace('.auth.currentUserOrNull()', '.currentUserOrNull()').replace('.postgrest','')
p.write_text(s,encoding='utf-8')
p=remote/'CatalogMediaRemote.kt';s=p.read_text(encoding='utf-8')
s=re.sub(r'^import io.github.jan.supabase.*\n','',s,flags=re.M)
s=s.replace('client.storage.from("catalog-media").upload("$key.jpg", jpeg) { upsert = false }','client.upload("catalog-media", "$key.jpg", jpeg, "image/jpeg")')
p.write_text(s,encoding='utf-8')
p=remote/'AdminTotpRotation.kt';s=p.read_text(encoding='utf-8')
s=re.sub(r'^import io.github.jan.supabase.*\n','',s,flags=re.M)
start=s.index('internal class SupabaseAdminTotpGateway');end=s.index('internal class AdminTotpRotation',start)
s=s[:start]+'''internal class SupabaseAdminTotpGateway(private val expectedUserId: String) : AdminTotpGateway {
    private fun verifiedAuth() = checkNotNull(JahanConfig.client).also {
        check(it.currentUserOrNull()?.id == expectedUserId && it.mfaActive)
    }
    override suspend fun factors(): List<RotationFactor> = verifiedAuth().factors().filter { it.factorType == "totp" }
        .map { RotationFactor(it.id, it.friendlyName ?: "رمزساز جهان نت", it.isVerified) }
    override suspend fun enroll(): PendingRotationFactor {
        val factor = verifiedAuth().enroll("رمزساز جهان نت ${UUID.randomUUID().toString().take(8)}")
        return PendingRotationFactor(factor.id, factor.secret)
    }
    override suspend fun verify(id: String, code: String) { verifiedAuth().verifyFactor(id, code); verifiedAuth() }
    override suspend fun unenroll(id: String) { verifiedAuth().unenroll(id) }
}

'''+s[end:];p.write_text(s,encoding='utf-8')
p=remote/'PaymentMethodsRemote.kt';s=p.read_text(encoding='utf-8')
s=re.sub(r'^import io.github.jan.supabase.*\n','',s,flags=re.M)
s=s.replace('SupabaseClient','JahanApi').replace('val auth = sb.auth','val auth = sb').replace('.postgrest','')
start=s.index('    suspend fun list(');end=s.index('    suspend fun save(',start)
s=s[:start]+'''    suspend fun list(userId: String, customerCurrency: String? = null): List<PaymentMethodDto> =
        checked(userId).select("payment_methods", if (customerCurrency == null) emptyMap() else
            mapOf("currency" to customerCurrency, "is_active" to "true"), "sort_order.asc,id.asc").decodeList()

'''+s[end:]
s=re.sub(r'checked\(userId\)\.storage\.from\(PAYMENT_MEDIA_BUCKET\)\.upload\(path, bytes\) \{.*?\n        \}',
         'checked(userId).upload(PAYMENT_MEDIA_BUCKET, path, bytes, mime)',s,flags=re.S)
s=s.replace('checked(userId).storage.from(PAYMENT_MEDIA_BUCKET).downloadAuthenticated(path)','checked(userId).download(PAYMENT_MEDIA_BUCKET, path)')
s=re.sub(r'checked\(userId\)\.from\("deposit_requests"\)\.select \{.*?\n        \}',
         'checked(userId).select("deposit_requests", mapOf("id" to depositId))',s,flags=re.S)
p.write_text(s,encoding='utf-8')
p=remote/'GoogleCustomerAuth.kt';p.write_text('''package com.example.data.remote

internal object GoogleCustomerAuth {
    suspend fun begin() = JahanApi.beginGoogle()
    suspend fun finish(code: String): String? {
        val uid = JahanApi.finishGoogle(code) ?: return null
        try {
            val profile = checkNotNull(JahanRemoteDataSource().fetchProfile(uid))
            check(profile.role == "customer" && profile.isActive)
            return uid
        } catch (e: Exception) {
            runCatching { JahanApi.signOut() }; JahanApi.clearSession(); throw e
        }
    }
}
''',encoding='utf-8')
p=remote/'AccountAssistanceOperator.kt';s=p.read_text(encoding='utf-8')
s=re.sub(r'^import io.github.jan.supabase.*\n','',s,flags=re.M)
start=s.index('    private fun auth()');end=s.index('    override suspend fun list()',start)
s=s[:start]+'''    private fun auth() = checkNotNull(JahanConfig.client).also { check(it.currentUserOrNull()?.id == expectedUserId) }
    fun observeVerifiedSession(): Flow<Boolean> = JahanApi.sessionStatus.map { hasVerifiedSession() }
    fun hasVerifiedSession(): Boolean = runCatching { auth().mfaActive }.getOrDefault(false)
    override suspend fun mfaStatus(): AssistanceMfaStatus {
        if (auth().mfaActive) return AssistanceMfaStatus(true, emptyList())
        return AssistanceMfaStatus(false, auth().factors().filter { it.factorType == "totp" && it.isVerified }
            .map { AssistanceFactor(it.id, it.friendlyName ?: "رمزساز جهان نت") })
    }
    override suspend fun enroll(): AssistanceMfaEnrollment {
        val factors = auth().factors()
        check(factors.none { it.factorType == "totp" && it.isVerified })
        factors.filter { !it.isVerified && it.friendlyName in setOf(FACTOR_LABEL, LEGACY_FACTOR_LABEL) }
            .forEach { auth().unenroll(it.id) }
        val f = auth().enroll(FACTOR_LABEL)
        return AssistanceMfaEnrollment(AssistanceFactor(f.id, "رمزساز جهان نت"), f.secret)
    }
    override suspend fun verify(factorId: String, code: String) { require(code.matches(Regex("[0-9]{6}"))); auth().verifyFactor(factorId, code); check(auth().mfaActive) }

'''+s[end:]
start=s.index('    private suspend fun call(payload: JsonObject)')
s=s[:start]+'''    private suspend fun call(payload: JsonObject): Reply {
        check(auth().mfaActive)
        return auth().request(io.ktor.http.HttpMethod.Post, "/api/assistance", payload).decodeAs<Reply>().also { check(it.ok) }
    }
}
''';p.write_text(s,encoding='utf-8')
p=root/'app/src/main/java/com/example/MainActivity.kt';s=p.read_text(encoding='utf-8')
s=s.replace('val appContext = applicationContext','val appContext = applicationContext\n        com.example.data.remote.JahanApi.initialize(appContext)')
p.write_text(s,encoding='utf-8')
p=root/'app/build.gradle.kts';s=p.read_text(encoding='utf-8')
s=re.sub(r'^  implementation\((?:platform\(libs.supabase.bom\)|libs.supabase\.[a-z]+)\)\r?\n','',s,flags=re.M)
p.write_text(s,encoding='utf-8')
p=root/'.env.example';s=p.read_text(encoding='utf-8-sig')
if 'API_URL=' not in s:s+='\nAPI_URL=YOUR_API_URL\n'
p.write_text(s,encoding='utf-8')
print('Android adapters moved to dedicated API; existing domain models, UI and finance contracts preserved')
