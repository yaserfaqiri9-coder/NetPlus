package com.example.data.remote

import io.ktor.http.ContentType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class PaymentMethodDto(
    val id: String,
    val name: String,
    @SerialName("account_number") val accountNumber: String,
    @SerialName("account_holder") val accountHolder: String,
    val instructions: String,
    @SerialName("image_path") val imagePath: String? = null,
    val currency: String,
    @SerialName("is_active") val isActive: Boolean,
    @SerialName("sort_order") val sortOrder: Int,
    val revision: Int,
    @SerialName("archived_at") val archivedAt: String? = null
) {
    val selectionKey get() = "$id:$revision"
}

@Serializable
data class DepositPaymentMethodSnapshot(
    val name: String,
    @SerialName("account_number") val accountNumber: String,
    @SerialName("account_holder") val accountHolder: String,
    val currency: String,
    val instructions: String = "",
    @SerialName("image_path") val imagePath: String? = null,
    val revision: Int
)

data class PaymentMethodDraft(
    val name: String,
    val accountNumber: String,
    val accountHolder: String,
    val instructions: String,
    val imagePath: String?,
    val currency: String,
    val active: Boolean,
    val sortOrder: Int
) {
    val isValid: Boolean get() = name.trim().length in 1..100 &&
        accountNumber.trim().length in 1..120 &&
        accountHolder.trim().length in 1..120 &&
        instructions.trim().length <= 1500 &&
        currency in setOf("AFN", "USD", "TOMAN") && sortOrder in 0..10000
}

internal class PaymentMethodsRemote(private val client: JahanApi? = JahanConfig.client) {
    private suspend fun checked(userId: String): JahanApi {
        val sb = checkNotNull(client)
        val auth = sb
        auth.awaitInitialization()
        val session = checkNotNull(auth.currentSessionOrNull())
        check((auth.currentUserOrNull() ?: session.user)?.id == userId)
        return sb
    }

    suspend fun list(userId: String, customerCurrency: String? = null): List<PaymentMethodDto> =
        checked(userId).select("payment_methods", if (customerCurrency == null) emptyMap() else
            mapOf("currency" to customerCurrency, "is_active" to "true"), "sort_order.asc,id.asc").decodeList()

    suspend fun save(userId: String, old: PaymentMethodDto?, draft: PaymentMethodDraft): PaymentMethodDto {
        require(draft.isValid)
        return checked(userId).rpc("admin_save_payment_method", buildJsonObject {
            put("p_id", old?.id?.let(::JsonPrimitive) ?: JsonNull)
            put("p_name", draft.name.trim())
            put("p_account_number", draft.accountNumber.trim())
            put("p_account_holder", draft.accountHolder.trim())
            put("p_instructions", draft.instructions.trim())
            put("p_image_path", draft.imagePath?.let(::JsonPrimitive) ?: JsonNull)
            put("p_currency", draft.currency)
            put("p_is_active", draft.active)
            put("p_sort_order", draft.sortOrder)
            put("p_expected_revision", old?.revision?.let(::JsonPrimitive) ?: JsonNull)
        }).let { if (it.data.trimStart().startsWith("{")) it.decodeAs() else it.decodeSingle() }
    }

    suspend fun archive(userId: String, old: PaymentMethodDto) {
        checked(userId).rpc("admin_archive_payment_method", buildJsonObject {
            put("p_id", old.id)
            put("p_expected_revision", old.revision)
        })
    }

    suspend fun uploadImage(userId: String, path: String, bytes: ByteArray, mime: String) {
        require(isPaymentImagePath(path) && bytes.isNotEmpty() && bytes.size <= PAYMENT_IMAGE_LIMIT)
        checked(userId).upload(PAYMENT_MEDIA_BUCKET, path, bytes, mime)
    }

    suspend fun downloadImage(userId: String, path: String): ByteArray {
        require(isPaymentImagePath(path))
        return checked(userId).download(PAYMENT_MEDIA_BUCKET, path).also {
            require(it.isNotEmpty() && it.size <= PAYMENT_IMAGE_LIMIT)
        }
    }

    suspend fun snapshot(userId: String, depositId: String): DepositPaymentMethodSnapshot? {
        val response = checked(userId).select("deposit_requests", mapOf("id" to depositId)).decodeSingleOrNull<SupabaseDepositDto>()
        return response?.paymentMethodSnapshot
    }
}

internal const val PAYMENT_IMAGE_LIMIT = 2 * 1024 * 1024
private const val PAYMENT_MEDIA_BUCKET = "netplus-payment-media"
internal fun isPaymentImagePath(path: String) =
    path.matches(Regex("""payment/[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\.(jpg|png|webp)"""))

internal fun depositRequestV2Payload(
    requestId: String, methodId: String, methodRevision: Int, amountMinor: Long,
    reference: String, notes: String, receiptPath: String?
): JsonObject = buildJsonObject {
    put("p_id", requestId)
    put("p_payment_method_id", methodId)
    put("p_expected_method_revision", methodRevision)
    put("p_amount_minor", amountMinor)
    put("p_payment_reference", reference)
    put("p_notes", notes)
    put("p_receipt_path", receiptPath?.let(::JsonPrimitive) ?: JsonNull)
}
