package com.example.domain.model

enum class UserRole(val dbValue: String) {
    CUSTOMER("customer"),
    ADMIN("admin");

    companion object {
        fun fromDb(raw: String?): UserRole =
            entries.firstOrNull { it.dbValue.equals(raw, ignoreCase = true) } ?: CUSTOMER
    }
}

enum class CategoryType(val dbValue: String) {
    GAMES("games"),
    INTERNET("internet"),
    RECHARGE("recharge"),
    OTHER("other");

    companion object {
        fun fromDb(raw: String?): CategoryType =
            entries.firstOrNull { it.dbValue.equals(raw, ignoreCase = true) } ?: OTHER
    }
}

enum class ServiceType(val dbValue: String, val persianLabel: String) {
    GAME_TOPUP("game_topup", "شارژ بازی"),
    MOBILE_RECHARGE("mobile_recharge", "کردیت موبایل"),
    INTERNET_PACKAGE("internet_package", "بسته اینترنت"),
    DIGITAL_SERVICE("other_service", "خدمت دیجیتال");

    companion object {
        fun fromDb(raw: String?): ServiceType =
            if (raw.equals("digital_service", ignoreCase = true)) DIGITAL_SERVICE
            else entries.firstOrNull { it.dbValue.equals(raw, ignoreCase = true) } ?: GAME_TOPUP
    }
}

enum class OrderStatus(val dbValue: String, val persianLabel: String) {
    PENDING("pending", "در انتظار"),
    PROCESSING("processing", "در حال پردازش"),
    COMPLETED("completed", "تکمیل شده"),
    CANCELLED("cancelled", "لغو شده");

    companion object {
        fun fromDb(raw: String?): OrderStatus =
            entries.firstOrNull { it.dbValue.equals(raw, ignoreCase = true) } ?: PROCESSING
    }
}

enum class LedgerType(val dbValue: String, val persianLabel: String) {
    MANUAL_DEPOSIT("manual_deposit", "شارژ حساب"),
    ORDER_DEBIT("order_debit", "ثبت سفارش"),
    ORDER_REFUND("order_refund", "برگشت وجه سفارش"),
    ADJUSTMENT("adjustment", "تعدیل مالی");

    companion object {
        fun fromDb(raw: String?): LedgerType =
            entries.firstOrNull { it.dbValue.equals(raw, ignoreCase = true) } ?: MANUAL_DEPOSIT
    }
}

enum class DepositStatus(val dbValue: String, val persianLabel: String) {
    PENDING("pending", "در حال بررسی"),
    APPROVED("approved", "تأیید شده"),
    REJECTED("rejected", "رد شده");

    companion object {
        fun fromDb(raw: String?): DepositStatus =
            entries.firstOrNull { it.dbValue.equals(raw, ignoreCase = true) } ?: PENDING
    }
}

data class UserProfile(
    val id: String,
    val fullName: String,
    val phone: String,
    val email: String,
    val role: UserRole,
    val currency: Currency,
    val isActive: Boolean,
    val avatarUrl: String? = null,
    val createdAtEpochMs: Long
)

data class Wallet(
    val id: String,
    val userId: String,
    val currency: Currency,
    val balanceMinor: Long,
    val updatedAtEpochMs: Long
)

data class ServiceCategory(
    val id: String,
    val slug: String,
    val title: String,
    val type: CategoryType,
    val sortOrder: Int,
    val isActive: Boolean
)

data class Banner(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val imageKey: String,
    val targetGameId: String,
    val sortOrder: Int,
    val isActive: Boolean
)

data class GameService(
    val id: String,
    val categoryId: String,
    val name: String,
    val subtitle: String,
    val description: String,
    val imageKey: String,
    val badgeText: String,
    val serviceType: ServiceType,
    val requiresPlayerId: Boolean,
    val isPopular: Boolean,
    val isActive: Boolean,
    val homeOrder: Int = 1000,
    val marketKind: String = "",
    val countryName: String = "",
    val dialPrefix: String = "+93",
    val nationalLength: Int = 9,
    val deliveryVerified: Boolean = false,
    val isArchived: Boolean = false
)

data class TelecomProvider(
    val id: String,
    val code: String,
    val name: String,
    val persianName: String,
    val brandColorHex: Long,
    val isActive: Boolean,
    val logoKey: String = ""
)

data class ProductPackage(
    val id: String,
    val gameId: String,
    val providerId: String?,
    val title: String,
    val subtitle: String,
    val tabGroup: String,
    val amountLabel: String,
    val validityLabel: String?,
    val description: String,
    val priceAfn: Long,
    val priceUsdMinor: Long,
    val priceToman: Long,
    val isActive: Boolean,
    val sortOrder: Int,
    val catalogVisible: Boolean = false,
    val imageKey: String = "",
    val requiresPlayerId: Boolean? = null,
    val isArchived: Boolean = false
) {
    fun priceFor(currency: Currency): Long = when (currency) {
        Currency.AFN -> priceAfn
        Currency.USD -> priceUsdMinor
        Currency.TOMAN -> priceToman
    }
}

data class Order(
    val id: String,
    val orderNumber: String,
    val userId: String,
    val productId: String,
    val productTitle: String,
    val packageLabel: String,
    val serviceType: ServiceType,
    val recipientId: String,
    val notes: String,
    val currency: Currency,
    val priceMinor: Long,
    val status: OrderStatus,
    val rejectionReason: String?,
    val idempotencyKey: String,
    val imageKey: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val receiptInfo: String? = null
)

data class OrderStatusHistoryItem(
    val id: String,
    val orderId: String,
    val fromStatus: OrderStatus?,
    val toStatus: OrderStatus,
    val changedBy: String,
    val note: String,
    val createdAtEpochMs: Long
)

data class LedgerTransaction(
    val id: String,
    val userId: String,
    val walletId: String,
    val type: LedgerType,
    val amountMinor: Long,
    val isCredit: Boolean,
    val currency: Currency,
    val balanceBeforeMinor: Long,
    val balanceAfterMinor: Long,
    val referenceId: String,
    val notes: String,
    val adminId: String?,
    val idempotencyKey: String,
    val createdAtEpochMs: Long
) {
    val signedAmountMinor: Long get() = if (isCredit) amountMinor else -amountMinor
}

data class DepositRequest(
    val id: String,
    val userId: String,
    val userName: String,
    val currency: Currency,
    val amountMinor: Long,
    val paymentReference: String,
    val notes: String,
    val receiptUri: String?,
    val status: DepositStatus,
    val adminNote: String?,
    val createdAtEpochMs: Long,
    val reviewedAtEpochMs: Long?
)

data class AppNotification(
    val id: String,
    val userId: String,
    val title: String,
    val body: String,
    val type: String,
    val isRead: Boolean,
    val createdAtEpochMs: Long
)

data class AuditLog(
    val id: String,
    val actorId: String,
    val actorName: String,
    val action: String,
    val targetType: String,
    val targetId: String,
    val details: String,
    val createdAtEpochMs: Long
)

data class AppSettings(
    val supportPhone: String = "+93 700 123 456",
    val supportTelegram: String = "",
    val supportEmail: String = "",
    val paymentInstructions: String = "لطفاً مبلغ مورد نظر را از طریق نمایندگی یا حساب بانکی تاییدشده ارسال کرده و رسید یا شماره پیگیری را ثبت نمایید. افزایش موجودی پس از تایید مدیر انجام می‌شود.",
    val termsText: String = "تمامی سفارشات دیجیتال به‌صورت دستی توسط تیم جهان نت بررسی و انجام می‌شوند. از وارد کردن شناسه (Player ID) یا شماره موبایل صحیح اطمینان حاصل کنید.",
    val privacyText: String = "اطلاعات حساب، سوابق مالی و شناسه‌های بازی شما صرفاً برای پردازش سفارشات و پشتیبانی نگهداری می‌شوند.",
    val receiptUploadEnabled: Boolean = true,
    val appVersion: String = "1.0.0"
)
