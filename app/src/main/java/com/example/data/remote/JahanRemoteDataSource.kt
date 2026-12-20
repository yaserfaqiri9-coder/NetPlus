package com.example.data.remote

import io.ktor.http.HttpMethod
import kotlinx.serialization.json.*

sealed class PhoneSignUpOutcome {
    data class Authenticated(val userId: String) : PhoneSignUpOutcome()
    data class OtpRequired(val phoneE164: String) : PhoneSignUpOutcome()
}

/** Dedicated Jahan Net HTTP API. Financial mutations retain the original audited SQL contracts. */
class JahanRemoteDataSource(private val client: JahanApi? = JahanConfig.client) {
    private val json get() = JahanApi.json
    val isReady get() = client != null
    suspend fun awaitRestoredSessionUserId(): String? {
        client?.awaitInitialization()
        return client?.currentUserOrNull()?.id
    }
    fun currentHostedSessionUserId(): String? = client?.currentUserOrNull()?.id
    fun hostedSessionIncludesGoogle(userId: String): Boolean = client?.currentUserOrNull()?.takeIf { it.id == userId }?.appMetadata?.let {
        it["provider"]?.jsonPrimitive?.content == "google" || (it["providers"] as? JsonArray)?.any { p -> p.jsonPrimitive.content == "google" } == true
    } == true
    private fun api() = checkNotNull(client) { "API is not configured" }
    suspend fun signInWithPhone(phoneE164: String, password: String) = api().signIn(phoneE164, password)
    suspend fun signInWithEmail(email: String, password: String) = api().signIn(email, password)
    suspend fun signUpWithPhone(phoneE164: String, password: String, fullName: String, currencyCode: String): PhoneSignUpOutcome =
        error("ثبت حساب از طریق گوگل یا دعوت تأییدشدهٔ مدیر انجام می‌شود.")
    suspend fun verifyPhoneOtp(phoneE164: String, otpCode: String): String = error("SMS service is not enabled")
    suspend fun resendPhoneOtp(phoneE164: String): Unit = error("SMS service is not enabled")
    suspend fun updatePassword(newPassword: String) { api().request(HttpMethod.Post, "/api/auth/password/change", buildJsonObject { put("password", newPassword) }) }
    suspend fun signOut() { client?.signOut() }
    suspend fun fetchProfile(userId: String): SupabaseProfileDto? = client?.select("profiles", mapOf("id" to userId))?.decodeSingleOrNull()
    suspend fun fetchAllProfiles(): List<SupabaseProfileDto> = rows("profiles", order = "id.asc")
    suspend fun updateProfile(userId: String, fullName: String, phoneE164: String) {
        api().update("profiles", "id", userId, buildJsonObject { put("full_name", fullName); put("phone", phoneE164) })
    }
    private suspend inline fun <reified T> catalog(table: String): List<T> {
        val sb = client ?: return emptyList()
        val session=sb.currentSessionOrNull()?.sessionId
        val result=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            sb.select(table,limit=50).decodeList<T>()
        }
        check(sb.currentSessionOrNull()?.sessionId==session) { "Account changed during catalog synchronization" }
        return result
    }
    suspend fun fetchCategories(): List<SupabaseCategoryDto> = catalog("categories")
    suspend fun fetchBanners(): List<SupabaseBannerDto> = catalog("banners")
    suspend fun fetchGames(): List<SupabaseGameDto> = catalog("games")
    suspend fun fetchProviders(): List<SupabaseProviderDto> = catalog("telecom_providers")
    suspend fun fetchProducts(): List<SupabaseProductDto> = catalog("catalog_products")
    private suspend inline fun <reified T : Any> save(table: String, value: T): T = api().upsert(table, json.encodeToJsonElement(value).jsonObject).decodeSingle()
    suspend fun saveCatalogCategory(value: SupabaseCategoryDto) = save("categories", value)
    suspend fun saveCatalogBanner(value: SupabaseBannerDto) = save("banners", value)
    suspend fun archiveCatalog(table: String, id: String, archived: Boolean) {
        require(table in setOf("products", "games") && id.isNotBlank())
        api().upsert(table, buildJsonObject { put("id", id); put("is_archived", archived) })
    }
    suspend fun saveCatalogGame(value: SupabaseGameDto): SupabaseGameDto =
        api().upsert("games", JsonObject(json.encodeToJsonElement(value).jsonObject - "is_archived")).decodeSingle()
    suspend fun saveCatalogProvider(value: SupabaseProviderDto) = save("telecom_providers", value)
    suspend fun saveCatalogProduct(value: SupabaseProductDto): SupabaseProductDto =
        api().upsert("products", buildJsonObject {
            (json.encodeToJsonElement(value).jsonObject - "is_archived").forEach { (key, field) -> put(key, field) }
            put("requires_player_id", value.requiresPlayerId?.let { JsonPrimitive(it) } ?: JsonNull)
        }).decodeSingle()
    suspend fun deleteCatalogBanner(id: String) { api().request(HttpMethod.Delete, "/api/data/banners/$id") }
    suspend fun fetchAppSettings(): SupabaseSettingsDto? = api().select("app_settings", mapOf("id" to "global")).decodeSingleOrNull()
    suspend fun saveAppSettings(value: SupabaseSettingsDto) = save("app_settings", value)
    // A bounded preview; full lists are opened through BusinessPages rather than synchronized wholesale.
    private suspend inline fun <reified T> rows(table: String, filter: Map<String, String> = emptyMap(), order: String = "created_at.desc"): List<T> {
        val api=client ?: return emptyList()
        val owner=api.currentUserOrNull()?.id
        val result=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            api.select(table,filter,if(order.startsWith("id."))order else "$order,id.asc",50,0).decodeList<T>()
        }
        check(api.currentUserOrNull()?.id==owner) { "Account changed during synchronization" }
        return result
    }
    suspend fun fetchUserOrders(userId: String): List<SupabaseOrderDto> = rows("orders", mapOf("user_id" to userId))
    suspend fun fetchAllOrders(): List<SupabaseOrderDto> = rows("orders")
    suspend fun fetchOrderHistory(orderId: String): List<SupabaseOrderHistoryDto> = rows("order_status_history", mapOf("order_id" to orderId), "created_at.asc")
    suspend fun fetchUserWallet(userId: String): SupabaseWalletDto? = client?.select("wallets", mapOf("user_id" to userId))?.decodeSingleOrNull()
    suspend fun fetchAllWallets(): List<SupabaseWalletDto> = rows("wallets", order = "id.asc")
    suspend fun fetchUserLedger(userId: String): List<SupabaseLedgerDto> = rows("ledger_transactions", mapOf("user_id" to userId))
    suspend fun fetchUserDeposits(userId: String): List<SupabaseDepositDto> = rows("deposit_requests", mapOf("user_id" to userId))
    suspend fun fetchAllDeposits(): List<SupabaseDepositDto> = rows("deposit_requests")
    suspend fun fetchNotifications(userId: String): List<SupabaseNotificationDto> = rows("notifications", mapOf("user_id" to userId))
    suspend fun sendAdminNotification(targetUserId: String?, title: String, body: String) {
        api().request(HttpMethod.Post, "/api/notifications/broadcast", buildJsonObject { put("user_id", targetUserId); put("title", title); put("body", body) })
    }
    suspend fun markNotificationRead(notificationId: String) { client?.update("notifications", "id", notificationId, buildJsonObject { put("is_read", true) }) }
    suspend fun markAllNotificationsRead(userId: String) { client?.update("notifications", "user_id", userId, buildJsonObject { put("is_read", true) }) }
    suspend fun submitDepositRequest(requestId: String, paymentMethodId: String, methodRevision: Int, amountMinor: Long, paymentReference: String, notes: String, receiptPath: String?): SupabaseDepositDto =
        api().rpc("submit_deposit_request_v2", depositRequestV2Payload(requestId, paymentMethodId, methodRevision, amountMinor, paymentReference, notes, receiptPath)).decodeSingle()
    suspend fun fetchDepositRequest(userId: String, requestId: String): SupabaseDepositDto? = api().select("deposit_requests", mapOf("id" to requestId, "user_id" to userId)).decodeSingleOrNull()
    suspend fun selectGoogleCurrencyRpc(currencyCode: String): String = api().rpc("select_google_currency", buildJsonObject { put("p_currency", currencyCode) }).decodeAs()
    private suspend fun assistance(payload: JsonObject) { api().request(HttpMethod.Post, "/api/assistance", payload, authenticated = false) }
    suspend fun submitAccountAssistanceRequestRpc(params: SubmitAccountAssistanceRpcParams) = assistance(buildJsonObject {
        put("action", "submit"); put("phone", params.phoneE164); put("name", params.fullName); put("currency", params.requestedCurrency); put("kind", params.requestType)
    })
    suspend fun redeemAdminCode(code: String, password: String) = assistance(buildJsonObject { put("action", "redeem"); put("code", code); put("password", password) })
    suspend fun placeOrderRpc(params: PlaceOrderRpcParams,pin:String,finalCustomer:String?=null): SupabaseOrderDto = api().rpc(
        if (params.customAmountMinor != null && params.expectedCurrency != "AFN" && params.idempotencyKey.startsWith("afn3:")) "place_afghan_recharge_v3"
        else "place_order_quoted_v2", JsonObject(json.encodeToJsonElement(params).jsonObject + buildJsonObject {
            put("purchase_pin",pin)
            finalCustomer?.let { put("final_customer",it) }
        })).decodeSingle()
    suspend fun adminSetCustomerActive(customerId: String, isActive: Boolean, requestId: String): Boolean = api().rpc("admin_set_customer_active", buildJsonObject {
        put("p_customer_id", customerId); put("p_is_active", isActive); put("p_request_id", requestId)
    }).decodeAs()
    suspend fun adminAdjustBalanceRpc(params: AdminAdjustBalanceRpcParams) { api().rpc("admin_adjust_wallet_balance_v2", json.encodeToJsonElement(params).jsonObject) }
    suspend fun adminUpdateOrderStatusRpc(params: AdminUpdateOrderRpcParams) { api().rpc("admin_update_order_status", json.encodeToJsonElement(params).jsonObject) }
    suspend fun adminReviewDepositRpc(params: AdminReviewDepositRpcParams) { api().rpc("admin_review_deposit_request", json.encodeToJsonElement(params).jsonObject) }
    suspend fun uploadReceipt(userId: String, fileName: String, bytes: ByteArray, mimeType: String): String {
        val path = "$userId/$fileName"; api().upload("receipts", path, bytes, mimeType); return path
    }
    suspend fun downloadPrivateReceipt(path: String): ByteArray = api().download("receipts", path)
}
