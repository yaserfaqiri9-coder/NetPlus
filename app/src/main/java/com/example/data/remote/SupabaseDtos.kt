package com.example.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SupabaseProfileDto(
    val id: String,
    @SerialName("full_name") val fullName: String,
    val phone: String = "",
    val email: String = "",
    val role: String = "customer",
    val currency: String = "AFN",
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("currency_selection_pending") val currencySelectionPending: Boolean? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val wallet: SupabaseWalletDto? = null
)

@Serializable
data class SupabaseWalletDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    val currency: String = "AFN",
    @SerialName("balance_minor") val balanceMinor: Long = 0L
)

@Serializable
data class SupabaseCategoryDto(
    val id: String,
    val slug: String,
    val title: String,
    val type: String,
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("is_active") val isActive: Boolean = true
)

@Serializable
data class SupabaseBannerDto(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String = "",
    @SerialName("image_key") val imageKey: String = "pubg",
    @SerialName("target_game_id") val targetGameId: String = "game_pubg",
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("is_active") val isActive: Boolean = true
)

@Serializable
data class SupabaseGameDto(
    val id: String,
    @SerialName("category_id") val categoryId: String,
    val name: String,
    val subtitle: String,
    val description: String = "",
    @SerialName("image_key") val imageKey: String = "pubg",
    @SerialName("badge_text") val badgeText: String = "",
    @SerialName("service_type") val serviceType: String = "game_topup",
    @SerialName("requires_player_id") val requiresPlayerId: Boolean = true,
    @SerialName("is_popular") val isPopular: Boolean = false,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("home_order") val homeOrder: Int = 1000,
    @SerialName("market_kind") val marketKind: String = "",
    @SerialName("country_name") val countryName: String = "",
    @SerialName("dial_prefix") val dialPrefix: String = "+93",
    @SerialName("national_length") val nationalLength: Int = 9,
    @SerialName("delivery_verified") val deliveryVerified: Boolean = false,
    @SerialName("is_archived") val isArchived: Boolean = false
)

@Serializable
data class SupabaseProviderDto(
    val id: String,
    val code: String,
    val name: String,
    @SerialName("persian_name") val persianName: String,
    @SerialName("brand_color_hex") val brandColorHex: Long = 0xFF0075DF,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("logo_key") val logoKey: String = ""
)

@Serializable
data class SupabaseProductDto(
    val id: String,
    @SerialName("game_id") val gameId: String,
    @SerialName("provider_id") val providerId: String? = null,
    val title: String,
    val subtitle: String = "",
    @SerialName("tab_group") val tabGroup: String = "PACKAGES",
    @SerialName("amount_label") val amountLabel: String = "",
    @SerialName("validity_label") val validityLabel: String? = null,
    val description: String = "",
    @SerialName("price_afn") val priceAfn: Long = 0L,
    @SerialName("price_usd_minor") val priceUsdMinor: Long = 0L,
    @SerialName("price_toman") val priceToman: Long = 0L,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("catalog_visible") val catalogVisible: Boolean = false,
    @SerialName("image_key") val imageKey: String = "",
    @SerialName("requires_player_id") val requiresPlayerId: Boolean? = null,
    @SerialName("is_archived") val isArchived: Boolean = false
)

@Serializable
data class SupabaseSettingsDto(
    val id: String = "global",
    @SerialName("support_phone") val supportPhone: String,
    @SerialName("support_telegram") val supportTelegram: String,
    @SerialName("support_email") val supportEmail: String,
    @SerialName("payment_instructions") val paymentInstructions: String,
    @SerialName("receipt_upload_enabled") val receiptUploadEnabled: Boolean
)

@Serializable
data class SupabaseOrderDto(
    val id: String,
    @SerialName("order_number") val orderNumber: String,
    @SerialName("user_id") val userId: String,
    @SerialName("product_id") val productId: String,
    @SerialName("product_title") val productTitle: String,
    @SerialName("package_label") val packageLabel: String,
    @SerialName("service_type") val serviceType: String,
    @SerialName("recipient_id") val recipientId: String,
    val notes: String = "",
    val currency: String,
    @SerialName("price_minor") val priceMinor: Long,
    val status: String,
    @SerialName("rejection_reason") val rejectionReason: String? = null,
    @SerialName("idempotency_key") val idempotencyKey: String,
    @SerialName("image_key") val imageKey: String = "pubg",
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String,
    val receipt: kotlinx.serialization.json.JsonObject? = null
)

@Serializable
data class SupabaseLedgerDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("wallet_id") val walletId: String,
    val type: String,
    val direction: String,
    val currency: String,
    @SerialName("amount_minor") val amountMinor: Long,
    @SerialName("balance_before_minor") val balanceBeforeMinor: Long,
    @SerialName("balance_after_minor") val balanceAfterMinor: Long,
    @SerialName("reference_id") val referenceId: String = "",
    val description: String = "",
    @SerialName("created_by") val createdBy: String = "",
    @SerialName("idempotency_key") val idempotencyKey: String,
    @SerialName("created_at") val createdAt: String
)

@Serializable
data class SupabaseDepositDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("user_name") val userName: String,
    val currency: String,
    @SerialName("amount_minor") val amountMinor: Long,
    @SerialName("payment_reference") val paymentReference: String,
    val notes: String = "",
    @SerialName("receipt_url") val receiptUrl: String? = null,
    val status: String,
    @SerialName("admin_note") val adminNote: String? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("reviewed_at") val reviewedAt: String? = null,
    @SerialName("payment_method_id") val paymentMethodId: String? = null,
    @SerialName("payment_method_snapshot") val paymentMethodSnapshot: DepositPaymentMethodSnapshot? = null
)

@Serializable
data class SupabaseNotificationDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    val title: String,
    val body: String,
    val type: String = "general",
    @SerialName("related_order_id") val relatedOrderId: String? = null,
    @SerialName("is_read") val isRead: Boolean = false,
    @SerialName("created_at") val createdAt: String
)

@Serializable
data class SupabaseOrderHistoryDto(
    val id: String,
    @SerialName("order_id") val orderId: String,
    @SerialName("from_status") val fromStatus: String? = null,
    @SerialName("to_status") val toStatus: String,
    @SerialName("changed_by") val changedBy: String,
    val note: String,
    @SerialName("created_at") val createdAt: String
)

@Serializable
data class PlaceOrderRpcParams(
    @SerialName("p_product_id") val productId: String,
    @SerialName("p_recipient_id") val recipientId: String,
    @SerialName("p_notes") val notes: String,
    @SerialName("p_idempotency_key") val idempotencyKey: String,
    @SerialName("p_expected_currency") val expectedCurrency: String,
    @SerialName("p_expected_price_minor") val expectedPriceMinor: Long,
    @SerialName("p_custom_amount_minor") val customAmountMinor: Long? = null
)

@Serializable
data class AdminAdjustBalanceRpcParams(
    @SerialName("p_target_user_id") val targetUserId: String,
    @SerialName("p_amount_minor") val amountMinor: Long,
    @SerialName("p_is_credit") val isCredit: Boolean,
    @SerialName("p_payment_reference") val paymentReference: String,
    @SerialName("p_notes") val notes: String,
    @SerialName("p_idempotency_key") val idempotencyKey: String,
    @SerialName("p_expected_currency") val expectedCurrency: String
)

@Serializable
data class AdminUpdateOrderRpcParams(
    @SerialName("p_order_id") val orderId: String,
    @SerialName("p_new_status") val newStatus: String,
    @SerialName("p_note") val note: String
)

@Serializable
data class AdminReviewDepositRpcParams(
    @SerialName("p_deposit_id") val depositId: String,
    @SerialName("p_approve") val approve: Boolean,
    @SerialName("p_admin_note") val adminNote: String
)

@Serializable
data class SelectInitialCurrencyRpcParams(
    @SerialName("p_currency") val currency: String
)

@Serializable
data class SubmitAccountAssistanceRpcParams(
    @SerialName("p_phone_e164") val phoneE164: String,
    @SerialName("p_full_name") val fullName: String,
    @SerialName("p_requested_currency") val requestedCurrency: String,
    @SerialName("p_request_type") val requestType: String,
    @SerialName("p_notes") val notes: String
)
