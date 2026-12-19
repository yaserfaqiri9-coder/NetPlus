package com.example.data.local

import androidx.room.*
import com.example.domain.model.*
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Dao
interface ArianaDao {
    @RawQuery suspend fun userPage(query: androidx.sqlite.db.SupportSQLiteQuery): List<UserEntity>
    @RawQuery suspend fun orderPage(query: androidx.sqlite.db.SupportSQLiteQuery): List<OrderEntity>
    @RawQuery suspend fun ledgerPage(query: androidx.sqlite.db.SupportSQLiteQuery): List<LedgerTransactionEntity>
    @RawQuery suspend fun depositPage(query: androidx.sqlite.db.SupportSQLiteQuery): List<DepositRequestEntity>
    @RawQuery suspend fun notificationPage(query: androidx.sqlite.db.SupportSQLiteQuery): List<NotificationEntity>
    @RawQuery suspend fun historyPage(query: androidx.sqlite.db.SupportSQLiteQuery): List<OrderStatusHistoryEntity>
    @Query("SELECT * FROM wallets WHERE userId IN (:ids)")
    suspend fun walletsForUsers(ids: List<String>): List<WalletEntity>

    @RawQuery suspend fun catalogProductPage(query: androidx.sqlite.db.SupportSQLiteQuery): List<ProductPackageEntity>
    @RawQuery suspend fun catalogGamePage(query: androidx.sqlite.db.SupportSQLiteQuery): List<GameServiceEntity>
    @RawQuery suspend fun catalogProviderPage(query: androidx.sqlite.db.SupportSQLiteQuery): List<TelecomProviderEntity>
    @RawQuery suspend fun catalogCategoryPage(query: androidx.sqlite.db.SupportSQLiteQuery): List<CategoryEntity>
    @RawQuery suspend fun catalogBannerPage(query: androidx.sqlite.db.SupportSQLiteQuery): List<BannerEntity>
    @Query("SELECT * FROM games WHERE id IN (:ids)") suspend fun catalogGamesByIds(ids:List<String>):List<GameServiceEntity>
    @Query("SELECT * FROM providers WHERE id IN (:ids)") suspend fun catalogProvidersByIds(ids:List<String>):List<TelecomProviderEntity>
    @Query("SELECT * FROM categories WHERE id IN (:ids)") suspend fun catalogCategoriesByIds(ids:List<String>):List<CategoryEntity>
    @Transaction suspend fun cacheCatalogWindow(categories:List<CategoryEntity>,banners:List<BannerEntity>,games:List<GameServiceEntity>,providers:List<TelecomProviderEntity>,products:List<ProductPackageEntity>) {
        insertCategories(categories);insertProviders(providers);insertGames(games);insertBanners(banners);insertProducts(products)
    }

    // --- Users & Wallets ---
    @Query("SELECT * FROM users WHERE id = :userId LIMIT 1")
    fun observeUser(userId: String): Flow<UserEntity?>

    @Query("SELECT * FROM users ORDER BY createdAtEpochMs DESC, id ASC LIMIT :limit")
    fun observeAllUsers(limit: Int = Int.MAX_VALUE): Flow<List<UserEntity>>

    @Query("SELECT * FROM users WHERE id = :userId LIMIT 1")
    suspend fun getUserById(userId: String): UserEntity?

    @Query("SELECT * FROM users WHERE phone = :identifier OR email = :identifier LIMIT 1")
    suspend fun getUserByIdentifier(identifier: String): UserEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUser(user: UserEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUsers(users: List<UserEntity>)

    @Query("UPDATE users SET fullName = :fullName, phone = :phone WHERE id = :userId")
    suspend fun updateUserProfile(userId: String, fullName: String, phone: String)

    @Query("UPDATE users SET passwordHash = :passwordHash WHERE id = :userId")
    suspend fun updateUserPassword(userId: String, passwordHash: String)

    @Query("UPDATE users SET isActive = :isActive WHERE id = :userId")
    suspend fun setUserActive(userId: String, isActive: Boolean)

    @Query("UPDATE users SET currency = :currency WHERE id = :userId")
    suspend fun updateUserCurrency(userId: String, currency: String)

    @Query("SELECT * FROM wallets WHERE userId = :userId LIMIT 1")
    fun observeWallet(userId: String): Flow<WalletEntity?>

    @Query("SELECT * FROM wallets ORDER BY id ASC LIMIT :limit")
    fun observeAllWallets(limit: Int = Int.MAX_VALUE): Flow<List<WalletEntity>>

    @Query("SELECT * FROM wallets WHERE userId = :userId LIMIT 1")
    suspend fun getWalletByUserId(userId: String): WalletEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWallet(wallet: WalletEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWallets(wallets: List<WalletEntity>)

    @Query("UPDATE wallets SET balanceMinor = :newBalanceMinor, updatedAtEpochMs = :updatedAt WHERE id = :walletId")
    suspend fun updateWalletBalance(walletId: String, newBalanceMinor: Long, updatedAt: Long)

    @Query("UPDATE wallets SET currency = :currency, updatedAtEpochMs = :updatedAt WHERE userId = :userId")
    suspend fun updateWalletCurrency(userId: String, currency: String, updatedAt: Long)

    // --- Catalog ---
    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, id ASC LIMIT :limit")
    fun observeCategories(limit:Int=Int.MAX_VALUE): Flow<List<CategoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(items: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(item: CategoryEntity)

    @Query("SELECT * FROM banners ORDER BY sortOrder ASC, id ASC LIMIT :limit")
    fun observeBanners(limit:Int=Int.MAX_VALUE): Flow<List<BannerEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBanners(items: List<BannerEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBanner(item: BannerEntity)

    @Query("DELETE FROM banners WHERE id = :id")
    suspend fun deleteBanner(id: String)

    @Query("SELECT * FROM games ORDER BY isPopular DESC, name ASC, id ASC LIMIT :limit")
    fun observeGames(limit:Int=Int.MAX_VALUE): Flow<List<GameServiceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGames(items: List<GameServiceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGame(item: GameServiceEntity)

    @Query("SELECT * FROM providers ORDER BY name ASC, id ASC LIMIT :limit")
    fun observeProviders(limit:Int=Int.MAX_VALUE): Flow<List<TelecomProviderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProviders(items: List<TelecomProviderEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProvider(item: TelecomProviderEntity)

    @Query("SELECT * FROM products ORDER BY sortOrder ASC, id ASC LIMIT :limit")
    fun observeProducts(limit:Int=Int.MAX_VALUE): Flow<List<ProductPackageEntity>>

    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun getProductById(id: String): ProductPackageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProducts(items: List<ProductPackageEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProduct(item: ProductPackageEntity)

    @Query("DELETE FROM products")
    suspend fun clearCatalogProducts()
    @Query("DELETE FROM banners")
    suspend fun clearCatalogBanners()
    @Query("DELETE FROM games")
    suspend fun clearCatalogGames()
    @Query("DELETE FROM providers")
    suspend fun clearCatalogProviders()
    @Query("DELETE FROM categories")
    suspend fun clearCatalogCategories()

    @Transaction
    suspend fun replaceCatalog(
        categories: List<CategoryEntity>,
        banners: List<BannerEntity>,
        games: List<GameServiceEntity>,
        providers: List<TelecomProviderEntity>,
        products: List<ProductPackageEntity>
    ) {
        clearCatalogProducts()
        clearCatalogBanners()
        clearCatalogGames()
        clearCatalogProviders()
        clearCatalogCategories()
        insertCategories(categories)
        insertProviders(providers)
        insertGames(games)
        insertBanners(banners)
        insertProducts(products)
    }

    // --- Orders & Status History ---
    @Query("SELECT * FROM orders WHERE userId = :userId ORDER BY createdAtEpochMs DESC, id ASC LIMIT :limit")
    fun observeUserOrders(userId: String, limit: Int = Int.MAX_VALUE): Flow<List<OrderEntity>>

    @Query("SELECT * FROM orders ORDER BY createdAtEpochMs DESC, id ASC LIMIT :limit")
    fun observeAllOrders(limit: Int = Int.MAX_VALUE): Flow<List<OrderEntity>>

    @Query("SELECT * FROM orders WHERE id = :orderId LIMIT 1")
    fun observeOrderById(orderId: String): Flow<OrderEntity?>

    @Query("SELECT * FROM orders WHERE id = :orderId LIMIT 1")
    suspend fun getOrderById(orderId: String): OrderEntity?

    @Query("SELECT * FROM orders WHERE idempotencyKey = :key LIMIT 1")
    suspend fun getOrderByIdempotencyKey(key: String): OrderEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOrder(order: OrderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOrders(orders: List<OrderEntity>)

    @Query("UPDATE orders SET status = :status, rejectionReason = :rejectionReason, updatedAtEpochMs = :updatedAt WHERE id = :orderId")
    suspend fun updateOrderStatus(orderId: String, status: String, rejectionReason: String?, updatedAt: Long)

    @Query("SELECT * FROM order_status_history WHERE orderId = :orderId ORDER BY createdAtEpochMs ASC, id ASC LIMIT :limit")
    fun observeOrderHistory(orderId: String, limit: Int = Int.MAX_VALUE): Flow<List<OrderStatusHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrderHistory(item: OrderStatusHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrderHistories(items: List<OrderStatusHistoryEntity>)

    // --- Ledger & Deposit Requests ---
    @Query("SELECT * FROM ledger_transactions WHERE userId = :userId ORDER BY createdAtEpochMs DESC, id ASC LIMIT :limit")
    fun observeUserLedger(userId: String, limit: Int = Int.MAX_VALUE): Flow<List<LedgerTransactionEntity>>

    @Query("SELECT * FROM ledger_transactions ORDER BY createdAtEpochMs DESC, id ASC LIMIT :limit")
    fun observeAllLedger(limit: Int = Int.MAX_VALUE): Flow<List<LedgerTransactionEntity>>

    @Query("SELECT * FROM ledger_transactions WHERE idempotencyKey = :key LIMIT 1")
    suspend fun getLedgerByIdempotencyKey(key: String): LedgerTransactionEntity?

    @Query("SELECT COUNT(*) FROM ledger_transactions WHERE referenceId = :orderId AND type = 'order_refund'")
    suspend fun countRefundsForOrder(orderId: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLedger(entry: LedgerTransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLedgerEntries(entries: List<LedgerTransactionEntity>)

    @Query("SELECT * FROM deposit_requests WHERE userId = :userId ORDER BY createdAtEpochMs DESC, id ASC LIMIT :limit")
    fun observeUserDeposits(userId: String, limit: Int = Int.MAX_VALUE): Flow<List<DepositRequestEntity>>

    @Query("SELECT * FROM deposit_requests ORDER BY createdAtEpochMs DESC, id ASC LIMIT :limit")
    fun observeAllDeposits(limit: Int = Int.MAX_VALUE): Flow<List<DepositRequestEntity>>

    @Query("SELECT * FROM deposit_requests WHERE id = :id LIMIT 1")
    suspend fun getDepositById(id: String): DepositRequestEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDepositRequest(req: DepositRequestEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDepositRequests(reqs: List<DepositRequestEntity>)

    @Query("UPDATE deposit_requests SET status = :status, adminNote = :adminNote, reviewedAtEpochMs = :reviewedAt WHERE id = :id")
    suspend fun updateDepositStatus(id: String, status: String, adminNote: String?, reviewedAt: Long)

    // --- Notifications, Audit Logs, Settings ---
    @Query("SELECT * FROM notifications WHERE userId = :userId ORDER BY createdAtEpochMs DESC, id ASC LIMIT :limit")
    fun observeNotifications(userId: String, limit: Int = Int.MAX_VALUE): Flow<List<NotificationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotification(item: NotificationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotifications(items: List<NotificationEntity>)

    @Query("UPDATE notifications SET isRead = 1 WHERE id = :id")
    suspend fun markNotificationRead(id: String)

    @Query("UPDATE notifications SET isRead = 1 WHERE userId = :userId")
    suspend fun markAllNotificationsRead(userId: String)

    @Query("SELECT * FROM audit_logs ORDER BY createdAtEpochMs DESC, id ASC LIMIT :limit")
    fun observeAuditLogs(limit: Int = Int.MAX_VALUE): Flow<List<AuditLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAuditLog(log: AuditLogEntity)

    @Query("SELECT * FROM app_settings WHERE id = 1 LIMIT 1")
    fun observeSettings(): Flow<AppSettingsEntity?>

    @Query("SELECT * FROM app_settings WHERE id = 1 LIMIT 1")
    suspend fun getSettings(): AppSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(settings: AppSettingsEntity)

    @Query("SELECT COUNT(*) FROM users")
    suspend fun countUsers(): Int

    // --- Atomic Financial Transactions (Sandbox / Server-Mirror Parity) ---

    @Transaction
    suspend fun placeOrderAtomically(
        userId: String,
        productId: String,
        recipientId: String,
        notes: String,
        idempotencyKey: String,
        customAmountMinor: Long? = null,
        expectedPriceMinor: Long? = null,
        expectedCurrency: Currency? = null
    ): OrderEntity {
        // Idempotency guard: prevent duplicate orders / double debits
        getOrderByIdempotencyKey(idempotencyKey)?.let { return it }

        val user = getUserById(userId)
            ?: throw IllegalStateException("حساب کاربری یافت نشد.")
        if (!user.isActive) {
            throw IllegalStateException("حساب کاربری شما غیرفعال شده است.")
        }
        val wallet = getWalletByUserId(userId)
            ?: throw IllegalStateException("کیف پول کاربر یافت نشد.")
        val product = getProductById(productId)
            ?: throw IllegalStateException("محصول انتخاب‌شده یافت نشد.")
        if (!product.isActive) {
            throw IllegalStateException("این بسته در حال حاضر غیرفعال است.")
        }
        val game = getGameById(product.gameId)
        val currency = Currency.fromCode(wallet.currency)

        // Authoritative price lookup (never trust client price)
        val listed = when (currency) {
            Currency.AFN -> product.priceAfn
            Currency.USD -> product.priceUsdMinor
            Currency.TOMAN -> product.priceToman
        }
        val afghanRecharge = customAmountMinor != null && idempotencyKey.startsWith("afn3:")
        val priceMinor = if (afghanRecharge) {
            require(game?.serviceType == ServiceType.MOBILE_RECHARGE.dbValue && product.catalogVisible)
            com.example.domain.model.convertSaleAmount(requireNotNull(customAmountMinor), product.priceAfn, listed) ?: 0L
        } else customAmountMinor?.takeIf { it > 0L } ?: listed
        require((expectedPriceMinor == null || priceMinor == expectedPriceMinor) &&
            (expectedCurrency == null || expectedCurrency == currency)) { "قیمت تغییر کرد. دوباره بررسی کنید." }
        require(priceMinor > 0L) { "قیمت محصول نامعتبر است." }
        if (wallet.balanceMinor < priceMinor) {
            throw IllegalStateException("موجودی حساب برای ثبت این سفارش کافی نیست.")
        }

        val now = System.currentTimeMillis()
        val newBalance = wallet.balanceMinor - priceMinor
        val orderId = UUID.randomUUID().toString()
        val orderNum = "#AG${(100000 + (now % 899999)).toInt()}"

        val order = OrderEntity(
            id = orderId,
            orderNumber = orderNum,
            userId = userId,
            productId = product.id,
            productTitle = game?.name ?: product.title,
            packageLabel = if (afghanRecharge) {
                "شارژ " + formatCurrencyAmount(requireNotNull(customAmountMinor), Currency.AFN)
            } else if (customAmountMinor != null) {
                "${formatCurrencyAmount(customAmountMinor, currency)} - ${product.title}"
            } else {
                product.title
            },
            serviceType = game?.serviceType ?: ServiceType.GAME_TOPUP.dbValue,
            recipientId = recipientId.trim(),
            notes = notes.trim(),
            currency = currency.code,
            priceMinor = priceMinor,
            status = OrderStatus.PROCESSING.dbValue,
            rejectionReason = null,
            idempotencyKey = idempotencyKey,
            imageKey = game?.imageKey ?: "pubg",
            createdAtEpochMs = now,
            updatedAtEpochMs = now
        )
        insertOrder(order)
        updateWalletBalance(wallet.id, newBalance, now)

        insertLedger(
            LedgerTransactionEntity(
                id = UUID.randomUUID().toString(),
                userId = userId,
                walletId = wallet.id,
                type = LedgerType.ORDER_DEBIT.dbValue,
                amountMinor = priceMinor,
                isCredit = false,
                currency = currency.code,
                balanceBeforeMinor = wallet.balanceMinor,
                balanceAfterMinor = newBalance,
                referenceId = order.id,
                notes = "کسر بابت سفارش ${order.orderNumber} (${order.packageLabel})",
                adminId = null,
                idempotencyKey = "debit_$idempotencyKey",
                createdAtEpochMs = now
            )
        )

        insertOrderHistory(
            OrderStatusHistoryEntity(
                id = UUID.randomUUID().toString(),
                orderId = order.id,
                fromStatus = null,
                toStatus = OrderStatus.PROCESSING.dbValue,
                changedBy = user.fullName,
                note = "سفارش ثبت شد و مبلغ از کیف پول کسر گردید.",
                createdAtEpochMs = now
            )
        )

        insertNotification(
            NotificationEntity(
                id = UUID.randomUUID().toString(),
                userId = userId,
                title = "ثبت سفارش ${order.orderNumber}",
                body = "سفارش ${order.packageLabel} با موفقیت ثبت شد و در حال پردازش است.",
                type = "order_created",
                isRead = false,
                createdAtEpochMs = now
            )
        )
        return order
    }

    @Query("SELECT * FROM games WHERE id = :gameId LIMIT 1")
    suspend fun getGameById(gameId: String): GameServiceEntity?

    @Transaction
    suspend fun adminManualBalanceAdjustment(
        adminId: String,
        targetUserId: String,
        amountMinor: Long,
        isCredit: Boolean,
        paymentReference: String,
        notes: String,
        idempotencyKey: String
    ) {
        if (getLedgerByIdempotencyKey(idempotencyKey) != null) return
        val admin = getUserById(adminId)
        require(admin?.role == UserRole.ADMIN.dbValue) { "شما دسترسی مدیریتی ندارید." }
        require(amountMinor > 0L) { "مبلغ باید بزرگ‌تر از صفر باشد." }

        val wallet = getWalletByUserId(targetUserId)
            ?: throw IllegalStateException("کیف پول مشتری یافت نشد.")
        val newBalance = if (isCredit) {
            wallet.balanceMinor + amountMinor
        } else {
            require(wallet.balanceMinor >= amountMinor) { "موجودی منفی مجاز نیست." }
            wallet.balanceMinor - amountMinor
        }

        val now = System.currentTimeMillis()
        updateWalletBalance(wallet.id, newBalance, now)

        val currency = Currency.fromCode(wallet.currency)
        val ledgerType = if (isCredit) LedgerType.MANUAL_DEPOSIT.dbValue else LedgerType.ADJUSTMENT.dbValue

        insertLedger(
            LedgerTransactionEntity(
                id = UUID.randomUUID().toString(),
                userId = targetUserId,
                walletId = wallet.id,
                type = ledgerType,
                amountMinor = amountMinor,
                isCredit = isCredit,
                currency = wallet.currency,
                balanceBeforeMinor = wallet.balanceMinor,
                balanceAfterMinor = newBalance,
                referenceId = paymentReference.ifBlank { "MANUAL-$now" },
                notes = notes.ifBlank { if (isCredit) "شارژ دستی حساب توسط مدیر" else "تعدیل حساب توسط مدیر" },
                adminId = adminId,
                idempotencyKey = idempotencyKey,
                createdAtEpochMs = now
            )
        )

        insertNotification(
            NotificationEntity(
                id = UUID.randomUUID().toString(),
                userId = targetUserId,
                title = if (isCredit) "افزایش موجودی حساب" else "تعدیل موجودی حساب",
                body = "مبلغ ${formatCurrencyAmount(amountMinor, currency)} در حساب شما ثبت شد.",
                type = "balance_update",
                isRead = false,
                createdAtEpochMs = now
            )
        )

        insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                actorId = adminId,
                actorName = admin.fullName,
                action = if (isCredit) "MANUAL_DEPOSIT" else "BALANCE_ADJUSTMENT",
                targetType = "wallet",
                targetId = wallet.id,
                details = "کاربر $targetUserId به مبلغ ${formatCurrencyAmount(amountMinor, currency)} | مرجع: $paymentReference",
                createdAtEpochMs = now
            )
        )
    }

    @Transaction
    suspend fun adminReviewDepositRequest(
        adminId: String,
        depositId: String,
        approve: Boolean,
        adminNote: String
    ) {
        val admin = getUserById(adminId)
        require(admin?.role == UserRole.ADMIN.dbValue) { "دسترسی غیرمجاز" }
        val deposit = getDepositById(depositId)
            ?: throw IllegalStateException("درخواست شارژ یافت نشد.")
        if (deposit.status != DepositStatus.PENDING.dbValue) {
            throw IllegalStateException("این درخواست قبلاً بررسی شده است.")
        }

        val now = System.currentTimeMillis()
        if (approve) {
            adminManualBalanceAdjustment(
                adminId = adminId,
                targetUserId = deposit.userId,
                amountMinor = deposit.amountMinor,
                isCredit = true,
                paymentReference = deposit.paymentReference,
                notes = adminNote.ifBlank { "تأیید درخواست شارژ #${deposit.id.take(6)}" },
                idempotencyKey = "deposit_approve_${deposit.id}"
            )
            updateDepositStatus(deposit.id, DepositStatus.APPROVED.dbValue, adminNote, now)
        } else {
            updateDepositStatus(deposit.id, DepositStatus.REJECTED.dbValue, adminNote, now)
            insertNotification(
                NotificationEntity(
                    id = UUID.randomUUID().toString(),
                    userId = deposit.userId,
                    title = "رد درخواست شارژ",
                    body = adminNote.ifBlank { "درخواست شارژ حساب شما توسط مدیر رد شد." },
                    type = "deposit_rejected",
                    isRead = false,
                    createdAtEpochMs = now
                )
            )
            insertAuditLog(
                AuditLogEntity(
                    id = UUID.randomUUID().toString(),
                    actorId = adminId,
                    actorName = admin.fullName,
                    action = "REJECT_DEPOSIT",
                    targetType = "deposit_request",
                    targetId = deposit.id,
                    details = "رد درخواست شارژ کاربر ${deposit.userName}: $adminNote",
                    createdAtEpochMs = now
                )
            )
        }
    }

    @Transaction
    suspend fun adminUpdateOrderStatusAtomically(
        adminId: String,
        orderId: String,
        newStatus: OrderStatus,
        reasonOrNote: String
    ) {
        val admin = getUserById(adminId)
        require(admin?.role == UserRole.ADMIN.dbValue) { "دسترسی غیرمجاز" }
        val order = getOrderById(orderId)
            ?: throw IllegalStateException("سفارش یافت نشد.")
        val currentStatus = OrderStatus.fromDb(order.status)

        if (currentStatus == OrderStatus.COMPLETED || currentStatus == OrderStatus.CANCELLED) {
            throw IllegalStateException("سفارش نهایی‌شده قابل تغییر نیست.")
        }

        val now = System.currentTimeMillis()
        val rejection = if (newStatus == OrderStatus.CANCELLED) {
            reasonOrNote.ifBlank { "لغو توسط مدیر" }
        } else null

        updateOrderStatus(order.id, newStatus.dbValue, rejection, now)

        insertOrderHistory(
            OrderStatusHistoryEntity(
                id = UUID.randomUUID().toString(),
                orderId = order.id,
                fromStatus = currentStatus.dbValue,
                toStatus = newStatus.dbValue,
                changedBy = admin.fullName,
                note = reasonOrNote.ifBlank { "تغییر وضعیت به ${newStatus.persianLabel}" },
                createdAtEpochMs = now
            )
        )

        // Single-refund guarantee when cancelling an uncompleted order
        if (newStatus == OrderStatus.CANCELLED && countRefundsForOrder(order.id) == 0) {
            val wallet = getWalletByUserId(order.userId)
                ?: throw IllegalStateException("کیف پول مشتری یافت نشد.")
            val refundIdem = "refund_${order.id}"
            if (getLedgerByIdempotencyKey(refundIdem) == null) {
                val newBalance = wallet.balanceMinor + order.priceMinor
                updateWalletBalance(wallet.id, newBalance, now)
                insertLedger(
                    LedgerTransactionEntity(
                        id = UUID.randomUUID().toString(),
                        userId = order.userId,
                        walletId = wallet.id,
                        type = LedgerType.ORDER_REFUND.dbValue,
                        amountMinor = order.priceMinor,
                        isCredit = true,
                        currency = order.currency,
                        balanceBeforeMinor = wallet.balanceMinor,
                        balanceAfterMinor = newBalance,
                        referenceId = order.id,
                        notes = "برگشت وجه سفارش لغوشده ${order.orderNumber}",
                        adminId = adminId,
                        idempotencyKey = refundIdem,
                        createdAtEpochMs = now
                    )
                )
            }
        }

        val notifTitle = when (newStatus) {
            OrderStatus.COMPLETED -> "تکمیل سفارش ${order.orderNumber}"
            OrderStatus.CANCELLED -> "لغو سفارش ${order.orderNumber}"
            else -> "به‌روزرسانی سفارش ${order.orderNumber}"
        }
        val notifBody = when (newStatus) {
            OrderStatus.COMPLETED -> "سفارش ${order.packageLabel} با موفقیت انجام شد."
            OrderStatus.CANCELLED -> "سفارش ${order.packageLabel} لغو شد و مبلغ به کیف پول شما بازگشت."
            else -> "وضعیت سفارش شما به «${newStatus.persianLabel}» تغییر یافت."
        }
        insertNotification(
            NotificationEntity(
                id = UUID.randomUUID().toString(),
                userId = order.userId,
                title = notifTitle,
                body = notifBody,
                type = "order_status",
                isRead = false,
                createdAtEpochMs = now
            )
        )

        insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                actorId = adminId,
                actorName = admin.fullName,
                action = "ORDER_STATUS_${newStatus.name}",
                targetType = "order",
                targetId = order.id,
                details = "سفارش ${order.orderNumber} از ${currentStatus.persianLabel} به ${newStatus.persianLabel} | $reasonOrNote",
                createdAtEpochMs = now
            )
        )
    }
}
