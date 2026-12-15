package com.example.data.remote

import com.example.BuildConfig
import com.example.domain.model.AfghanPhoneUtils
import com.example.domain.model.Currency
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
internal enum class AssistanceKind {
    @SerialName("account_provisioning") PROVISIONING,
    @SerialName("password_recovery") RECOVERY
}

@Serializable
internal data class AssistanceRequest(
    val id: String,
    @SerialName("request_type") val kind: AssistanceKind,
    @SerialName("phone_e164") val phone: String,
    @SerialName("full_name") val fullName: String,
    @SerialName("requested_currency") val currency: String,
)

internal data class AssistanceFactor(val id: String, val label: String)
internal data class AssistanceMfaStatus(val verified: Boolean, val factors: List<AssistanceFactor>)
internal data class AssistanceMfaEnrollment(val factor: AssistanceFactor, val secret: String)
internal data class AssistanceActivation(val code: String, val expiresInSeconds: Int)
internal data class AssistanceQueue(
    val requests: List<AssistanceRequest>,
    val recoveryEnabled: Boolean,
    val managerInvitationEnabled: Boolean = false,
    val managerRecoveryEnabled: Boolean = false,
)

internal fun useManagerInitiationIfUnconfigured(rawIngress: String): Boolean =
    rawIngress.trim().let { it.isEmpty() || it == "YOUR_ASSISTANCE_SUBMIT_URL" }

internal interface AssistanceOperator {
    val prefersManagerInitiation: Boolean
    suspend fun mfaStatus(): AssistanceMfaStatus
    suspend fun enroll(): AssistanceMfaEnrollment
    suspend fun verify(factorId: String, code: String)
    suspend fun list(): AssistanceQueue
    suspend fun review(id: String, approve: Boolean, identityVerified: Boolean): AssistanceActivation?
    suspend fun inviteVerified(phone: String, name: String, currency: Currency, identityVerified: Boolean): AssistanceActivation
    suspend fun initiateVerifiedRecovery(phone: String, identityVerified: Boolean): AssistanceActivation
}

/** No privileged key, authorization decision, or persistent credential storage in the app. */
internal class AccountAssistanceOperator(private val expectedUserId: String) : AssistanceOperator {
    @Serializable
    private data class Reply(
        val ok: Boolean,
        val requests: List<AssistanceRequest>? = null,
        val code: String? = null,
        val expiresInSeconds: Int? = null,
        // Missing metadata must not allow accounts to be reset against an older deployment.
        val recoveryEnabled: Boolean = false,
        val managerInvitationEnabled: Boolean = false,
        val managerRecoveryEnabled: Boolean = false,
    )

    override val prefersManagerInitiation: Boolean
        get() = useManagerInitiationIfUnconfigured(BuildConfig.ASSISTANCE_SUBMIT_URL)

    private val json = Json { ignoreUnknownKeys = true }

    private companion object {
        const val FACTOR_LABEL = "NetPlus Manager"
        const val LEGACY_FACTOR_LABEL = "ArianaGame Manager"
    }

    private fun auth() = checkNotNull(JahanConfig.client).also { check(it.currentUserOrNull()?.id == expectedUserId) }
    fun observeVerifiedSession(): Flow<Boolean> = JahanApi.sessionStatus.map { hasVerifiedSession() }
    fun hasVerifiedSession(): Boolean = runCatching { auth().managerVerified }.getOrDefault(false)
    override suspend fun mfaStatus(): AssistanceMfaStatus {
        if (auth().managerVerified) return AssistanceMfaStatus(true, emptyList())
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

    override suspend fun list(): AssistanceQueue {
        val reply = call(buildJsonObject { put("action", "list") })
        return AssistanceQueue(
            checkNotNull(reply.requests),
            reply.recoveryEnabled,
            reply.managerInvitationEnabled,
            reply.managerRecoveryEnabled && reply.recoveryEnabled,
        )
    }

    override suspend fun review(id: String, approve: Boolean, identityVerified: Boolean): AssistanceActivation? {
        check(!approve || identityVerified)
        val reply = call(buildJsonObject {
            put("action", "review")
            put("id", id)
            put("approve", approve)
            if (approve) put("identityVerified", true)
        })
        return if (approve) reply.requireActivation() else null
    }

    override suspend fun inviteVerified(
        phone: String,
        name: String,
        currency: Currency,
        identityVerified: Boolean,
    ): AssistanceActivation {
        check(prefersManagerInitiation && identityVerified)
        val e164 = AfghanPhoneUtils.normalizeToE164(phone)
        val trimmedName = name.trim()
        require(trimmedName.length in 2..100)
        return call(buildJsonObject {
            put("action", "invite_verified")
            put("phone", e164)
            put("name", trimmedName)
            put("currency", currency.code)
            put("identityVerified", true)
        }).requireActivation()
    }

    override suspend fun initiateVerifiedRecovery(phone: String, identityVerified: Boolean): AssistanceActivation {
        check(prefersManagerInitiation && identityVerified)
        val e164 = AfghanPhoneUtils.normalizeToE164(phone)
        return call(buildJsonObject {
            put("action", "initiate_verified_recovery")
            put("phone", e164)
            put("identityVerified", true)
        }).requireActivation()
    }

    private fun Reply.requireActivation(): AssistanceActivation {
        val result = checkNotNull(code)
        val ttl = checkNotNull(expiresInSeconds)
        check(result.matches(Regex("[a-f0-9]{64}")) && ttl in 1..900)
        return AssistanceActivation(result, ttl)
    }

    private suspend fun call(payload: JsonObject): Reply {
        check(auth().managerVerified)
        return auth().request(io.ktor.http.HttpMethod.Post, "/api/assistance", payload).decodeAs<Reply>().also { check(it.ok) }
    }
}
