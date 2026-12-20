package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.model.*

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val fullName: String,
    val phone: String,
    val email: String,
    val passwordHash: String,
    val role: String,
    val currency: String,
    val isActive: Boolean,
    val avatarUrl: String?,
    val createdAtEpochMs: Long
) {
    fun toDomain() = UserProfile(
        id = id,
        fullName = fullName,
        phone = phone,
        email = email,
        role = UserRole.fromDb(role),
        currency = Currency.fromCode(currency),
        isActive = isActive,
        avatarUrl = avatarUrl,
        createdAtEpochMs = createdAtEpochMs
    )
}

@Entity(
    tableName = "wallets",
    indices = [Index(value = ["userId"], unique = true)]
)
data class WalletEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val currency: String,
    val balanceMinor: Long,
    val updatedAtEpochMs: Long
) {
    fun toDomain() = Wallet(
        id = id,
        userId = userId,
        currency = Currency.fromCode(currency),
        balanceMinor = balanceMinor,
        updatedAtEpochMs = updatedAtEpochMs
    )
}

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val slug: String,
    val title: String,
    val type: String,
    val sortOrder: Int,
    val isActive: Boolean
) {
    fun toDomain() = ServiceCategory(
        id = id,
        slug = slug,
        title = title,
        type = CategoryType.fromDb(type),
        sortOrder = sortOrder,
        isActive = isActive
    )
}

@Entity(tableName = "banners")
data class BannerEntity(
    @PrimaryKey val id: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val imageKey: String,
    val targetGameId: String,
    val sortOrder: Int,
    val isActive: Boolean
) {
    fun toDomain() = Banner(
        id = id,
        title = title,
        subtitle = subtitle,
        badge = badge,
        imageKey = imageKey,
        targetGameId = targetGameId,
        sortOrder = sortOrder,
        isActive = isActive
    )
}

@Entity(tableName = "games")
data class GameServiceEntity(
    @PrimaryKey val id: String,
    val categoryId: String,
    val name: String,
    val subtitle: String,
    val description: String,
    val imageKey: String,
    val badgeText: String,
    val serviceType: String,
    val requiresPlayerId: Boolean,
    val isPopular: Boolean,
    val isActive: Boolean,
    @androidx.room.ColumnInfo(defaultValue = "1000") val homeOrder: Int = 1000,
    @androidx.room.ColumnInfo(defaultValue = "''") val marketKind: String = "",
    @androidx.room.ColumnInfo(defaultValue = "''") val countryName: String = "",
    @androidx.room.ColumnInfo(defaultValue = "'+93'") val dialPrefix: String = "+93",
    @androidx.room.ColumnInfo(defaultValue = "9") val nationalLength: Int = 9,
    @androidx.room.ColumnInfo(defaultValue = "0") val deliveryVerified: Boolean = false,
    @ColumnInfo(defaultValue = "0") val isArchived: Boolean = false
) {
    fun toDomain() = GameService(
        id = id,
        categoryId = categoryId,
        name = name,
        subtitle = subtitle,
        description = description,
        imageKey = imageKey,
        badgeText = badgeText,
        serviceType = ServiceType.fromDb(serviceType),
        requiresPlayerId = requiresPlayerId,
        isPopular = isPopular,
        homeOrder = homeOrder, marketKind = marketKind, countryName = countryName, dialPrefix = dialPrefix, nationalLength = nationalLength, deliveryVerified = deliveryVerified, isActive = isActive, isArchived = isArchived
    )
}

@Entity(tableName = "providers")
data class TelecomProviderEntity(
    @PrimaryKey val id: String,
    val code: String,
    val name: String,
    val persianName: String,
    val brandColorHex: Long,
    val isActive: Boolean,
    @androidx.room.ColumnInfo(defaultValue = "''") val logoKey: String = ""
) {
    fun toDomain() = TelecomProvider(
        id = id,
        code = code,
        name = name,
        persianName = persianName,
        brandColorHex = brandColorHex,
        logoKey = logoKey, isActive = isActive
    )
}

@Entity(
    tableName = "products",
    indices = [Index(value = ["gameId"]), Index(value = ["providerId"])]
)
data class ProductPackageEntity(
    @PrimaryKey val id: String,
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
    @ColumnInfo(defaultValue = "0") val catalogVisible: Boolean = false,
    @ColumnInfo(defaultValue = "''") val imageKey: String = "",
    val requiresPlayerId: Boolean? = null,
    @ColumnInfo(defaultValue = "0") val isArchived: Boolean = false
) {
    fun toDomain() = ProductPackage(
        id = id,
        gameId = gameId,
        providerId = providerId,
        title = title,
        subtitle = subtitle,
        tabGroup = tabGroup,
        amountLabel = amountLabel,
        validityLabel = validityLabel,
        description = description,
        priceAfn = priceAfn,
        priceUsdMinor = priceUsdMinor,
        priceToman = priceToman,
        isActive = isActive,
        sortOrder = sortOrder,
        catalogVisible = catalogVisible,
        imageKey = imageKey, requiresPlayerId = requiresPlayerId, isArchived = isArchived
    )
}

@Entity(
    tableName = "orders",
    indices = [
        Index(value = ["userId"]),
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["orderNumber"], unique = true)
    ]
)
data class OrderEntity(
    @PrimaryKey val id: String,
    val orderNumber: String,
    val userId: String,
    val productId: String,
    val productTitle: String,
    val packageLabel: String,
    val serviceType: String,
    val recipientId: String,
    val notes: String,
    val currency: String,
    val priceMinor: Long,
    val status: String,
    val rejectionReason: String?,
    val idempotencyKey: String,
    val imageKey: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val receiptInfo: String? = null
) {
    fun toDomain() = Order(
        id = id,
        orderNumber = orderNumber,
        userId = userId,
        productId = productId,
        productTitle = productTitle,
        packageLabel = packageLabel,
        serviceType = ServiceType.fromDb(serviceType),
        recipientId = recipientId,
        notes = notes,
        currency = Currency.fromCode(currency),
        priceMinor = priceMinor,
        status = OrderStatus.fromDb(status),
        rejectionReason = rejectionReason,
        idempotencyKey = idempotencyKey,
        imageKey = imageKey,
        createdAtEpochMs = createdAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs,
        receiptInfo = receiptInfo
    )
}

@Entity(
    tableName = "order_status_history",
    indices = [Index(value = ["orderId"])]
)
data class OrderStatusHistoryEntity(
    @PrimaryKey val id: String,
    val orderId: String,
    val fromStatus: String?,
    val toStatus: String,
    val changedBy: String,
    val note: String,
    val createdAtEpochMs: Long
) {
    fun toDomain() = OrderStatusHistoryItem(
        id = id,
        orderId = orderId,
        fromStatus = fromStatus?.let { OrderStatus.fromDb(it) },
        toStatus = OrderStatus.fromDb(toStatus),
        changedBy = changedBy,
        note = note,
        createdAtEpochMs = createdAtEpochMs
    )
}

@Entity(
    tableName = "ledger_transactions",
    indices = [
        Index(value = ["userId"]),
        Index(value = ["idempotencyKey"], unique = true)
    ]
)
data class LedgerTransactionEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val walletId: String,
    val type: String,
    val amountMinor: Long,
    val isCredit: Boolean,
    val currency: String,
    val balanceBeforeMinor: Long,
    val balanceAfterMinor: Long,
    val referenceId: String,
    val notes: String,
    val adminId: String?,
    val idempotencyKey: String,
    val createdAtEpochMs: Long
) {
    fun toDomain() = LedgerTransaction(
        id = id,
        userId = userId,
        walletId = walletId,
        type = LedgerType.fromDb(type),
        amountMinor = amountMinor,
        isCredit = isCredit,
        currency = Currency.fromCode(currency),
        balanceBeforeMinor = balanceBeforeMinor,
        balanceAfterMinor = balanceAfterMinor,
        referenceId = referenceId,
        notes = notes,
        adminId = adminId,
        idempotencyKey = idempotencyKey,
        createdAtEpochMs = createdAtEpochMs
    )
}

@Entity(
    tableName = "deposit_requests",
    indices = [Index(value = ["userId"])]
)
data class DepositRequestEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val userName: String,
    val currency: String,
    val amountMinor: Long,
    val paymentReference: String,
    val notes: String,
    val receiptUri: String?,
    val status: String,
    val adminNote: String?,
    val createdAtEpochMs: Long,
    val reviewedAtEpochMs: Long?
) {
    fun toDomain() = DepositRequest(
        id = id,
        userId = userId,
        userName = userName,
        currency = Currency.fromCode(currency),
        amountMinor = amountMinor,
        paymentReference = paymentReference,
        notes = notes,
        receiptUri = receiptUri,
        status = DepositStatus.fromDb(status),
        adminNote = adminNote,
        createdAtEpochMs = createdAtEpochMs,
        reviewedAtEpochMs = reviewedAtEpochMs
    )
}

@Entity(
    tableName = "notifications",
    indices = [Index(value = ["userId"])]
)
data class NotificationEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val body: String,
    val type: String,
    val isRead: Boolean,
    val createdAtEpochMs: Long
) {
    fun toDomain() = AppNotification(
        id = id,
        userId = userId,
        title = title,
        body = body,
        type = type,
        isRead = isRead,
        createdAtEpochMs = createdAtEpochMs
    )
}

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey val id: String,
    val actorId: String,
    val actorName: String,
    val action: String,
    val targetType: String,
    val targetId: String,
    val details: String,
    val createdAtEpochMs: Long
) {
    fun toDomain() = AuditLog(
        id = id,
        actorId = actorId,
        actorName = actorName,
        action = action,
        targetType = targetType,
        targetId = targetId,
        details = details,
        createdAtEpochMs = createdAtEpochMs
    )
}

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val supportPhone: String,
    val supportTelegram: String,
    val supportEmail: String,
    val paymentInstructions: String,
    val termsText: String,
    val privacyText: String,
    val receiptUploadEnabled: Boolean,
    val appVersion: String
) {
    fun toDomain() = AppSettings(
        supportPhone = supportPhone,
        supportTelegram = supportTelegram,
        supportEmail = supportEmail,
        paymentInstructions = paymentInstructions,
        termsText = termsText,
        privacyText = privacyText,
        receiptUploadEnabled = receiptUploadEnabled,
        appVersion = appVersion
    )
}
