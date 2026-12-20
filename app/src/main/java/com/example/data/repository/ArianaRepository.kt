package com.example.data.repository

import android.content.Context
import com.example.data.local.*
import com.example.data.remote.*
import com.example.domain.model.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.*
import java.util.UUID

sealed class BackendMode {
    data object LocalSandbox : BackendMode()
    data object LiveSupabase : BackendMode()
}

sealed class RegisterOutcome {
    data class Authenticated(val user: UserProfile) : RegisterOutcome()
    data class OtpRequired(val phoneE164: String) : RegisterOutcome()
}

/**
 * Unified repository implementing:
 * - Room read-only offline cache + local atomic sandbox engine when Supabase env is not yet configured.
 * - Live Supabase Phone+Password Auth, Postgrest, PostgreSQL Atomic RPCs, Storage, and Realtime when configured.
 * - Strict offline guard blocking all financial and admin mutations when offline.
 */
class ArianaRepository(
    private val context: Context,
    private val dao: ArianaDao,
    private val prefs: UserPreferencesStore,
    private val networkMonitor: NetworkMonitor,
    private val remote: JahanRemoteDataSource = JahanRemoteDataSource()
) {
    val backendMode: BackendMode
        get() = if (remote.isReady) BackendMode.LiveSupabase else BackendMode.LocalSandbox

    private val foregroundOrderArrivals = ManagerOrderArrivalTracker()

    val localPrefs: Flow<LocalPreferences> = prefs.preferences

    val isOnline: Flow<Boolean> = combine(
        networkMonitor.isDeviceOnline,
        prefs.preferences
    ) { deviceOnline, local ->
        deviceOnline && (!com.example.BuildConfig.DEBUG || !local.simulatedOffline)
    }

    suspend fun initialize() {
        if (!remote.isReady) {
            LocalAccounts.seedIfEmpty(dao)
            prefs.setLastSync(System.currentTimeMillis())
            return
        }

        val restoredUid = runCatching { remote.awaitRestoredSessionUserId() }.getOrNull()
        if (restoredUid == null) {
            prefs.setCurrentUser(null, currencySetupDone = false)
            return
        }

        val googleIdentity = remote.hostedSessionIncludesGoogle(restoredUid)
        val remembered = prefs.preferences.first()
        if (isOnline.first()) {
            completeHostedSignIn(restoredUid, requireExplicitCurrencyState = googleIdentity)
        } else if (remembered.currentUserId != restoredUid ||
            (googleIdentity && !remembered.hostedCurrencyStateVerified)
        ) {
            // A cached flag for a different account or an older Google build grants no access.
            prefs.setCurrentUser(null, currencySetupDone = false)
        }
    }

    /**
     * Called for both password sessions and a successfully exchanged Google OAuth session.
     * A pending Google profile is authenticated but must not open the storefront.
     */
    suspend fun completeHostedSignIn(
        userId: String,
        requireExplicitCurrencyState: Boolean = true,
    ): Result<UserProfile> = runCatching {
        require(remote.isReady && remote.currentHostedSessionUserId() == userId) {
            "ورود حساب تأیید نشد. دوباره وارد شوید."
        }
        val explicit = requireExplicitCurrencyState || remote.hostedSessionIncludesGoogle(userId)
        val beforeSignIn = prefs.preferences.first()
        if (beforeSignIn.currentUserId != userId || (explicit && !beforeSignIn.hostedCurrencyStateVerified)) {
            prefs.setCurrentUser(null, currencySetupDone = false)
        }
        val dto = try {
            remote.fetchProfile(userId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            throw IllegalStateException("تنظیمات حساب از سرور دریافت نشد. دوباره تلاش کنید.")
        }
        if (dto == null || dto.id != userId || !dto.isActive) {
            logout()
            throw IllegalStateException("دسترسی حساب تأیید نشد.")
        }
        val gate = dto.hostedCurrencyGate(explicit)
        if (gate == HostedCurrencyGate.UNCONFIRMED) {
            prefs.setCurrentUser(null, currencySetupDone = false)
            throw IllegalStateException("وضعیت واحد پولی از سرور تأیید نشد. اکنون فروشگاه باز نمی‌شود.")
        }
        if (explicit && gate == HostedCurrencyGate.READY) {
            commerceWrite("واحد پولی کیف‌پول از سرور تأیید نشد.") {
                val wallet = checkNotNull(remote.fetchUserWallet(userId))
                check(wallet.userId == userId && wallet.currency == dto.currency)
            }
        }
        val profile = syncAuthenticatedUserFromSupabase(userId, alreadyFetched = dto)
            ?: throw IllegalStateException("دسترسی حساب تأیید نشد.")
        check(remote.currentHostedSessionUserId() == userId) { "نشست حساب تغییر کرده است." }
        prefs.setCurrentUser(
            userId,
            currencySetupDone = gate == HostedCurrencyGate.READY,
            hostedCurrencyStateVerified = dto.currencySelectionPending != null,
        )
        if (gate == HostedCurrencyGate.READY) syncCatalogFromSupabase()
        profile
    }

    private suspend fun requireOnlineForFinancialAction() {
        val online = isOnline.first()
        if (!online) {
            throw IllegalStateException("اتصال اینترنت برقرار نیست. انجام عملیات مالی و مدیریتی در حالت آفلاین مجاز نیست.")
        }
    }

    // --- Catalog & User Streams (from Room cache, synced with Supabase when live) ---

    private val snapshotLimit get()=if(remote.isReady)50 else Int.MAX_VALUE
    val businessPages=BusinessPages(dao) { remote.isReady && isOnline.first() }

    fun observeUser(userId: String): Flow<UserProfile?> =
        dao.observeUser(userId).map { it?.toDomain() }

    fun observeAllUsers(): Flow<List<UserProfile>> =
        dao.observeAllUsers(snapshotLimit).map { list -> list.map { it.toDomain() } }

    fun observeWallet(userId: String): Flow<Wallet?> =
        dao.observeWallet(userId).map { it?.toDomain() }

    fun observeAllWallets(): Flow<List<Wallet>> =
        dao.observeAllWallets(snapshotLimit).map { list -> list.map { it.toDomain() } }

    fun observeCategories(): Flow<List<ServiceCategory>> =
        dao.observeCategories(snapshotLimit).map { list -> list.map { it.toDomain() } }

    fun observeBanners(): Flow<List<Banner>> =
        dao.observeBanners(snapshotLimit).map { list -> list.map { it.toDomain() } }

    fun observeGames(): Flow<List<GameService>> =
        dao.observeGames(snapshotLimit).map { list -> list.map { it.toDomain() } }

    fun observeProviders(): Flow<List<TelecomProvider>> =
        dao.observeProviders(snapshotLimit).map { list -> list.map { it.toDomain() } }

    fun observeProducts(): Flow<List<ProductPackage>> =
        dao.observeProducts(snapshotLimit).map { list -> list.map { it.toDomain() } }

    fun observeUserOrders(userId: String): Flow<List<Order>> =
        dao.observeUserOrders(userId, snapshotLimit).map { list -> list.map { it.toDomain() } }

    fun observeAllOrders(): Flow<List<Order>> =
        dao.observeAllOrders(snapshotLimit).map { list -> list.map { it.toDomain() } }

    fun observeOrder(orderId: String): Flow<Order?> =
        dao.observeOrderById(orderId).map { it?.toDomain() }

    fun observeOrderHistory(orderId: String): Flow<List<OrderStatusHistoryItem>> =
        dao.observeOrderHistory(orderId, snapshotLimit).map { list -> list.map { it.toDomain() } }

    fun observeUserLedger(userId: String): Flow<List<LedgerTransaction>> =
        dao.observeUserLedger(userId, snapshotLimit).map { list -> list.map { it.toDomain() } }

    fun observeAllLedger(): Flow<List<LedgerTransaction>> =
        dao.observeAllLedger(snapshotLimit).map { list -> list.map { it.toDomain() } }

    fun observeUserDeposits(userId: String): Flow<List<DepositRequest>> =
        dao.observeUserDeposits(userId, snapshotLimit).map { list -> list.map { it.toDomain() } }

    fun observeAllDeposits(): Flow<List<DepositRequest>> =
        dao.observeAllDeposits(snapshotLimit).map { list -> list.map { it.toDomain() } }

    fun observeNotifications(userId: String): Flow<List<AppNotification>> =
        dao.observeNotifications(userId, snapshotLimit).map { list -> list.map { it.toDomain() } }

    fun observeAuditLogs(): Flow<List<AuditLog>> =
        dao.observeAuditLogs(snapshotLimit).map { list -> list.map { it.toDomain() } }

    fun observeSettings(): Flow<AppSettings> =
        dao.observeSettings().map { it?.toDomain() ?: if (remote.isReady) unavailableLiveSettings() else AppSettings() }

    private fun unavailableLiveSettings() = AppSettings(
        supportPhone = "", supportTelegram = "", supportEmail = "", paymentInstructions = "",
        receiptUploadEnabled = false
    )

    // --- Authentication (Supabase Phone + Password & E.164 +93 Normalization) ---

    suspend fun login(identifier: String, password: String): Result<UserProfile> = runCatching {
        requireOnlineForFinancialAction()
        val cleanId = identifier.trim()
        require(cleanId.isNotBlank() && password.isNotBlank()) { "شماره موبایل یا ایمیل و رمز عبور را وارد کنید." }

        if (remote.isReady) {
            val uid = try {
                if (cleanId.contains("@")) {
                    require(AfghanPhoneUtils.isValidEmail(cleanId)) { "نشانی ایمیل معتبر نیست." }
                    remote.signInWithEmail(cleanId, password)
                } else if (cleanId.matches(Regex("[A-Za-z][A-Za-z0-9_]{2,31}"))) {
                    remote.signInWithEmail(cleanId.lowercase(java.util.Locale.ROOT), password)
                } else {
                    val e164Phone = requireNotNull(com.example.domain.model.accountMobile(cleanId)) { "شماره را با پیش‌شماره کشور وارد کنید." }
                    remote.signInWithPhone(e164Phone, password)
                }
            } catch (e: Throwable) {
                throw IllegalStateException(AuthErrorTranslator.toDariMessage(e, "ورود ناموفق بود. مشخصات را بررسی کنید."))
            }

            return@runCatching completeHostedSignIn(uid, requireExplicitCurrencyState = false).getOrThrow()
        }

        // Sandbox local auth
        val normalizedCandidate = AfghanPhoneUtils.tryNormalizeToE164(cleanId)
        val user = dao.getUserByIdentifier(cleanId)
            ?: normalizedCandidate?.let { dao.getUserByIdentifier(it) }
            ?: throw IllegalArgumentException("حسابی با این شماره یا ایمیل یافت نشد.")
        if (!user.isActive) {
            throw IllegalStateException("حساب کاربری شما غیرفعال شده است. با پشتیبانی تماس بگیرید.")
        }
        val expectedHash = LocalAccounts.hashPassword(password)
        if (user.passwordHash != expectedHash) {
            throw IllegalArgumentException("رمز عبور اشتباه است.")
        }
        prefs.setCurrentUser(user.id, currencySetupDone = true)
        user.toDomain()
    }

    suspend fun quickDemoLogin(role: UserRole): Result<UserProfile> = runCatching {
        if (remote.isReady) {
            throw IllegalStateException("ورود آزمایشی در محیط عملیاتی غیرفعال است.")
        }
        val targetId = LocalAccounts.accountId(role)
        val user = dao.getUserById(targetId)
            ?: throw IllegalStateException("حساب آزمایشی یافت نشد.")
        prefs.setCurrentUser(user.id, currencySetupDone = true)
        user.toDomain()
    }

    suspend fun register(
        fullName: String,
        phone: String,
        password: String,
        currency: Currency
    ): Result<RegisterOutcome> = runCatching {
        requireOnlineForFinancialAction()
        val cleanName = fullName.trim()
        val e164Phone = AfghanPhoneUtils.normalizeToE164(phone)
        require(cleanName.length >= 2) { "نام کامل را وارد کنید." }
        require(password.length >= 6) { "رمز عبور باید حداقل ۶ کاراکتر باشد." }

        val now = System.currentTimeMillis()
        if (remote.isReady) {
            throw SmsVerificationUnavailableException(
                normalizedPhoneE164 = e164Phone,
                message = "ایجاد حساب پس از تأیید هویت توسط مدیر انجام می‌شود."
            )
        }

        // Sandbox local registration (no synthetic email domain, enforces unique phone + single currency)
        val localDigits = "0" + e164Phone.removePrefix("+93")
        if (dao.getUserByIdentifier(e164Phone) != null || dao.getUserByIdentifier(localDigits) != null) {
            throw IllegalStateException("این شماره موبایل قبلاً ثبت شده است.")
        }
        val uid = "user_${UUID.randomUUID().toString().take(8)}"
        val userEntity = UserEntity(
            id = uid,
            fullName = cleanName,
            phone = e164Phone,
            email = "",
            passwordHash = LocalAccounts.hashPassword(password),
            role = UserRole.CUSTOMER.dbValue,
            currency = currency.code,
            isActive = true,
            avatarUrl = null,
            createdAtEpochMs = now
        )
        dao.insertUser(userEntity)
        dao.insertWallet(WalletEntity("wal_$uid", uid, currency.code, 0L, now))
        dao.insertNotification(
            NotificationEntity(
                id = UUID.randomUUID().toString(),
                userId = uid,
                title = "حساب شما ایجاد شد",
                body = "به جهان نت خوش آمدید! برای شروع، موجودی حساب خود را شارژ کنید.",
                type = "welcome",
                isRead = false,
                createdAtEpochMs = now
            )
        )
        prefs.setCurrentUser(uid, currencySetupDone = true)
        RegisterOutcome.Authenticated(userEntity.toDomain())
    }

    suspend fun verifyRegistrationOtp(phoneE164: String, otpCode: String): Result<UserProfile> = runCatching {
        requireOnlineForFinancialAction()
        val normalized = AfghanPhoneUtils.normalizeToE164(phoneE164)
        val cleanCode = AfghanPhoneUtils.toAsciiDigits(otpCode).trim()
        require(cleanCode.length in 4..8 && cleanCode.all { it.isDigit() }) { "کد تایید معتبر وارد کنید." }

        if (!remote.isReady) {
            throw IllegalStateException("تایید پیامکی فقط در حالت اتصال به سرور فعال است.")
        }

        val uid = try {
            remote.verifyPhoneOtp(normalized, cleanCode)
        } catch (e: Throwable) {
            throw IllegalStateException(AuthErrorTranslator.toDariMessage(e, "کد تایید نادرست یا منقضی شده است."))
        }

        syncCatalogFromSupabase()
        val profile = syncAuthenticatedUserFromSupabase(uid, allowCachedOnError = false)
            ?: throw IllegalStateException("دسترسی حساب تأیید نشد. دوباره وارد شوید یا با پشتیبانی تماس بگیرید.")
        prefs.setCurrentUser(uid, currencySetupDone = true)
        profile
    }

    suspend fun resendRegistrationOtp(phoneE164: String): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        val normalized = AfghanPhoneUtils.normalizeToE164(phoneE164)
        if (!remote.isReady) return@runCatching
        try {
            remote.resendPhoneOtp(normalized)
        } catch (e: Throwable) {
            throw IllegalStateException(AuthErrorTranslator.toDariMessage(e, "ارسال مجدد کد تایید ناموفق بود."))
        }
    }

    suspend fun requestAccountAssistance(
        phoneInput: String,
        fullName: String,
        currency: Currency,
        requestType: String,
        notes: String
    ): Result<String> = runCatching {
        requireOnlineForFinancialAction()
        val e164Phone = AfghanPhoneUtils.normalizeToE164(phoneInput)
        val cleanName = fullName.trim()
        if (requestType == "account_provisioning") {
            require(cleanName.length >= 2) { "نام کامل خود را وارد کنید." }
        }

        if (remote.isReady) {
            try {
                remote.submitAccountAssistanceRequestRpc(
                    SubmitAccountAssistanceRpcParams(
                        phoneE164 = e164Phone,
                        fullName = cleanName,
                        requestedCurrency = currency.code,
                        requestType = requestType,
                        notes = notes.trim()
                    )
                )
                return@runCatching if (requestType == "account_provisioning") {
                    "درخواست ایجاد و تایید حساب برای شماره $e164Phone ثبت شد. پس از احراز هویت توسط مدیر سیستم، اطلاعات ورود برای شما فعال می‌شود."
                } else {
                    "درخواست بازیابی حساب برای شماره $e164Phone ثبت شد. تیم پشتیبانی پس از تایید هویت با شما تماس می‌گیرد."
                }
            } catch (e: Throwable) {
                throw IllegalStateException(
                    AuthErrorTranslator.toDariMessage(
                        e,
                        "درخواست شما ثبت نشد. لطفاً با پشتیبانی تماس بگیرید."
                    )
                )
            }
        }

        throw IllegalStateException("در محیط آزمایشی درخواست واقعی ثبت نمی‌شود.")
    }

    suspend fun redeemAdminCode(code: String, password: String): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        val normalized = code.filterNot(Char::isWhitespace).lowercase()
        require(normalized.matches(Regex("[0-9a-f]{64}"))) { "کد مدیر معتبر نیست." }
        require(password.length >= 12 && password.toByteArray(Charsets.UTF_8).size <= 72) {
            "رمزی با دست‌کم ۱۲ کاراکتر و حداکثر ۷۲ بایت وارد کنید."
        }
        try { remote.redeemAdminCode(normalized, password) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { throw IllegalStateException("کد پذیرفته نشد یا منقضی شده است. با مدیر تماس بگیرید.") }
    }

    suspend fun selectInitialCurrency(userId: String, currency: Currency): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        val now = System.currentTimeMillis()
        if (remote.isReady) {
            require(remote.currentHostedSessionUserId() == userId &&
                prefs.preferences.first().currentUserId == userId
            ) { "نشست حساب تأیید نشد. دوباره وارد شوید." }
            val confirmedProfile = commerceWrite("واحد پولی تأیید نشد. دوباره تلاش کنید.") {
                val before = checkNotNull(remote.fetchProfile(userId))
                check(before.id == userId && before.isActive &&
                    before.hostedCurrencyGate(requireExplicitState = true) != HostedCurrencyGate.UNCONFIRMED
                )
                if (before.currencySelectionPending == true) {
                    check(remote.selectGoogleCurrencyRpc(currency.code) == currency.code)
                } else {
                    // A retry after a confirmed commit must not replace the chosen currency.
                    check(before.currency == currency.code)
                }
                checkNotNull(remote.fetchProfile(userId)).also {
                    check(it.id == userId && it.hostedCurrencyGate(requireExplicitState = true) == HostedCurrencyGate.READY &&
                        it.currency == currency.code)
                    val wallet = checkNotNull(remote.fetchUserWallet(userId))
                    check(wallet.userId == userId && wallet.currency == currency.code)
                    dao.insertWallet(WalletEntity(wallet.id, wallet.userId, wallet.currency, wallet.balanceMinor, now))
                }
            }
            check(remote.currentHostedSessionUserId() == userId) { "نشست حساب تغییر کرده است." }
            dao.updateUserCurrency(userId, confirmedProfile.currency)
            check(prefs.updateVerifiedHostedCurrencyState(userId, completion = true)) { "نشست حساب تغییر کرده است." }
            syncCatalogFromSupabase()
            return@runCatching
        }
        dao.updateUserCurrency(userId, currency.code)
        dao.updateWalletCurrency(userId, currency.code, now)
        prefs.setCurrencySetupDone(true)
    }

    suspend fun recoverAccount(identifier: String): Result<String> = runCatching {
        requireOnlineForFinancialAction()
        val clean = identifier.trim()
        require(clean.isNotBlank()) { "شماره موبایل یا ایمیل را وارد کنید." }
        if (clean.contains("@")) {
            require(AfghanPhoneUtils.isValidEmail(clean)) { "نشانی ایمیل معتبر نیست." }
            return@runCatching "برای بازیابی حساب ایمیلی با پشتیبانی تماس بگیرید. درخواستی ثبت نشد."
        }
        return requestAccountAssistance(
            phoneInput = clean,
            fullName = "",
            currency = Currency.AFN,
            requestType = "password_recovery",
            notes = "درخواست بازیابی رمز عبور از صفحه ورود"
        )
    }

    suspend fun logout() {
        try {
            if (remote.isReady) remote.signOut()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Local Supabase cleanup already ran. Offline logout does not imply
            // that the remote server confirmed session revocation.
        } finally {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                prefs.setCurrentUser(null, currencySetupDone = true)
            }
        }
    }

    // --- Customer Financial Operations ---

    suspend fun placeOrder(
        userId: String,
        productId: String,
        recipientId: String,
        notes: String,
        idempotencyKey: String,
        expectedCurrency: Currency,
        expectedPriceMinor: Long,
        customAmountMinor: Long? = null, purchasePin:String="", finalCustomer:String?=null
    ): Result<Order> = runCatching {
        requireOnlineForFinancialAction()
        require(expectedPriceMinor > 0) { "قیمت معتبر نیست. سفارش به سرور ارسال نشد." }
        val cleanRecipient = recipientId.trim()
        require(cleanRecipient.length >= 4) { "شناسه بازیکن یا شماره موبایل معتبر وارد کنید." }

        if (remote.isReady) {
            val retrying=com.example.data.remote.JahanApi.pendingPurchase(userId)?.submitted==true
            com.example.data.remote.JahanApi.rememberPurchase(userId,com.example.data.remote.PendingPurchase(productId,customAmountMinor,cleanRecipient,notes.trim(),idempotencyKey,expectedCurrency.code,expectedPriceMinor,finalCustomer=finalCustomer))
            val dto = try {
                remote.placeOrderRpc(
                    PlaceOrderRpcParams(
                        productId = productId,
                        recipientId = cleanRecipient,
                        notes = notes.trim(),
                        idempotencyKey = idempotencyKey,
                        expectedCurrency = expectedCurrency.code,
                        expectedPriceMinor = expectedPriceMinor,
                        customAmountMinor = customAmountMinor
                    ),purchasePin,finalCustomer
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!retrying && e is com.example.data.remote.JahanApiException && e.code in setOf("pin_incorrect","pin_required","pin_setup_required","pin_blocked","purchase_upgrade_required"))
                    com.example.data.remote.JahanApi.finishPurchase(userId,idempotencyKey)
                if (e is com.example.data.remote.JahanApiException) when(e.code) {
                    "pin_incorrect","pin_required","pin_setup_required" -> error("پین خرید معتبر نیست. دوباره وارد کنید یا پین را بازیابی کنید.")
                    "pin_blocked" -> error("تلاش‌های ناموفق زیاد است. پس از 15 دقیقه دوباره تلاش کنید.")
                    "purchase_upgrade_required" -> error("برای خرید نسخهٔ تازه را نصب کنید.")
                }
                val conflict = (e as? com.example.data.remote.JahanApiException)
                    ?.takeIf { it.code == "PT409" }?.message.orEmpty()
                if(e is com.example.data.remote.JahanApiException && e.statusCode in listOf(400,409) && !conflict.contains("ORDER_RETRY_MISMATCH"))
                    com.example.data.remote.JahanApi.finishPurchase(userId,idempotencyKey)
                if (conflict.contains("ORDER_PRICE_CHANGED")) {
                    syncCatalogFromSupabase()
                    syncUserOrdersAndWallet(userId)
                    throw IllegalStateException("قیمت یا واحد پول تغییر کرده است. سفارش ثبت نشد؛ از صفحه خارج شوید و قیمت تازه را تأیید کنید.")
                }
                if (conflict.contains("ORDER_RETRY_MISMATCH")) {
                    throw IllegalStateException("این درخواست با معلومات دیگری ثبت شده است. پیش از تلاش دوباره تاریخچهٔ سفارش‌ها را بررسی کنید.")
                }
                throw IllegalStateException(AuthErrorTranslator.toDariMessage(e, "ثبت سفارش تأیید نشد. برای بررسی، همین درخواست را بدون تغییر دوباره بفرستید."))
            }
            require(dto.userId == userId && dto.productId == productId && dto.recipientId == cleanRecipient &&
                dto.notes == notes.trim() && dto.priceMinor == expectedPriceMinor && dto.currency == expectedCurrency.code) {
                "این درخواست قبلاً با معلومات دیگری ثبت شده است. تاریخچهٔ سفارش‌ها را بررسی کنید."
            }
            val confirmed = OrderEntity(
                dto.id, dto.orderNumber, dto.userId, dto.productId, dto.productTitle, dto.packageLabel,
                dto.serviceType, dto.recipientId, dto.notes, dto.currency, dto.priceMinor, dto.status,
                dto.rejectionReason, dto.idempotencyKey, dto.imageKey,
                dto.createdAt.serverEpochMs(), dto.updatedAt.serverEpochMs(), dto.receipt?.toString()
            )
            // A successful RPC is authoritative even when the subsequent refresh fails.
            dao.upsertOrders(listOf(confirmed))
            com.example.data.remote.JahanApi.finishPurchase(userId,idempotencyKey)
            syncUserOrdersAndWallet(userId)
            syncUserLedger(userId)
            return@runCatching dao.getOrderById(dto.id)?.toDomain() ?: confirmed.toDomain()
        }

        val orderEntity = dao.placeOrderAtomically(
            userId = userId,
            productId = productId,
            recipientId = cleanRecipient,
            notes = notes,
            idempotencyKey = idempotencyKey,
            customAmountMinor = customAmountMinor,
            expectedCurrency = expectedCurrency,
            expectedPriceMinor = expectedPriceMinor
        )
        prefs.setLastSync(System.currentTimeMillis())
        orderEntity.toDomain()
    }

    suspend fun submitDepositRequest(
        userId: String,
        amountMinor: Long,
        paymentReference: String,
        notes: String,
        receiptUri: String?,
        requestId: String,
        paymentMethodId: String,
        methodRevision: Int
    ): Result<DepositRequest> = runCatching {
        requireOnlineForFinancialAction()
        require(amountMinor > 0L) { "مبلغ معتبر وارد کنید." }
        val user = dao.getUserById(userId) ?: throw IllegalStateException("کاربر یافت نشد.")
        val now = System.currentTimeMillis()
        val ref = paymentReference.trim()
        require(ref.length in 3..120) { "شماره پیگیری یا مرجع پرداخت را وارد کنید." }

        if (remote.isReady) {
            val receipt = try {
                receiptUri?.let { readCustomerReceipt(it, requestId) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                throw IllegalStateException(AuthErrorTranslator.toDariMessage(e, "عکس رسید خوانده نشد؛ دوباره از گالری انتخاب کنید."))
            }
            val expectedReceiptPath = receipt?.let { "$userId/${it.fileName}" }
            val saved = try {
                remote.fetchDepositRequest(userId, requestId) ?: remote.submitDepositRequest(
                    requestId = requestId,
                    paymentMethodId = paymentMethodId,
                    methodRevision = methodRevision,
                    amountMinor = amountMinor,
                    paymentReference = ref,
                    notes = notes.trim(),
                    receiptPath = receipt?.let { uploadCustomerReceipt(userId, it) }
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                throw IllegalStateException(AuthErrorTranslator.toDariMessage(e, "ثبت درخواست شارژ ناموفق بود."))
            }
            require(saved.userId == userId && saved.amountMinor == amountMinor &&
                saved.paymentMethodId == paymentMethodId && saved.paymentMethodSnapshot?.revision == methodRevision &&
                saved.paymentReference == ref && saved.notes == notes.trim() &&
                saved.receiptUrl == expectedReceiptPath) {
                "درخواست قبلی با همین شناسه ثبت شده است. تاریخچهٔ شارژ را بررسی کنید."
            }
            val record = saved.toCacheEntity()
            dao.upsertDepositRequests(listOf(record))
            return@runCatching record.toDomain()
        }

        val entity = DepositRequestEntity(
            id = requestId,
            userId = userId,
            userName = user.fullName,
            currency = user.currency,
            amountMinor = amountMinor,
            paymentReference = ref,
            notes = notes.trim(),
            receiptUri = receiptUri,
            status = DepositStatus.PENDING.dbValue,
            adminNote = null,
            createdAtEpochMs = now,
            reviewedAtEpochMs = null
        )
        if (!remote.isReady) {
            dao.insertDepositRequest(entity)
            dao.insertNotification(
                NotificationEntity(
                    id = UUID.randomUUID().toString(),
                    userId = userId,
                    title = "درخواست شارژ ثبت شد",
                    body = "درخواست شارژ شما با موفقیت ثبت شد و پس از تایید مدیر به موجودی اضافه می‌شود.",
                    type = "deposit_submitted",
                    isRead = false,
                    createdAtEpochMs = now
                )
            )
        }
        entity.toDomain()
    }

    private data class ReceiptUpload(val fileName: String, val bytes: ByteArray, val mimeType: String)
 
    private suspend fun readCustomerReceipt(rawUri: String, requestId: String): ReceiptUpload =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val bytes = com.example.data.remote.prepareUploadImage(context.contentResolver,
                android.net.Uri.parse(rawUri), com.example.data.remote.UploadImagePurpose.RECEIPT)
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            val fileId = UUID.nameUUIDFromBytes(requestId.encodeToByteArray() + digest)
            ReceiptUpload("$fileId.jpg", bytes, "image/jpeg")
        }

    private suspend fun uploadCustomerReceipt(userId: String, receipt: ReceiptUpload): String {
        return try {
            remote.uploadReceipt(userId, receipt.fileName, receipt.bytes, receipt.mimeType)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // The upload can succeed even if the response is lost. Never overwrite a receipt.
            val path = "$userId/${receipt.fileName}"
            val matches = try {
                remote.downloadPrivateReceipt(path).contentEquals(receipt.bytes)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (!matches) throw IllegalStateException("بارگذاری رسید انجام نشد. دوباره تلاش کنید.")
            path
        }
    }

    private fun SupabaseDepositDto.toCacheEntity() = DepositRequestEntity(
        id, userId, userName, currency, amountMinor, paymentReference, notes, receiptUrl, status, adminNote,
        createdAt.serverEpochMs(),
        reviewedAt?.let { it.serverEpochMs() }
    )

    suspend fun markNotificationRead(id: String) {
        if (remote.isReady) {
            if (!isOnline.first()) return
            val persisted = runCatching { remote.markNotificationRead(id) }.isSuccess
            if (!persisted) return
        }
        dao.markNotificationRead(id)
        businessPages.invalidate()
    }

    suspend fun markAllNotificationsRead(userId: String) {
        if (remote.isReady) {
            if (!isOnline.first()) return
            val persisted = runCatching { remote.markAllNotificationsRead(userId) }.isSuccess
            if (!persisted) return
        }
        dao.markAllNotificationsRead(userId)
        businessPages.invalidate()
    }

    suspend fun updateProfile(userId: String, fullName: String, phone: String): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        require(fullName.trim().length >= 2) { "نام معتبر نیست." }
        val e164Phone = if (remote.isReady && phone.isBlank()) "" else AfghanPhoneUtils.normalizeToE164(phone)
        if (remote.isReady) {
            try {
                remote.updateProfile(userId, fullName.trim(), e164Phone)
            } catch (e: Throwable) {
                throw IllegalStateException(AuthErrorTranslator.toDariMessage(e, "به‌روزرسانی پروفایل انجام نشد."))
            }
        }
        dao.updateUserProfile(userId, fullName.trim(), e164Phone)
    }

    suspend fun changePassword(userId: String, currentPass: String, newPass: String): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        require(newPass.length >= 6) { "رمز جدید باید حداقل ۶ کاراکتر باشد." }
        if (remote.isReady) {
            try {
                remote.updatePassword(newPass)
                return@runCatching
            } catch (e: Throwable) {
                throw IllegalStateException(AuthErrorTranslator.toDariMessage(e, "تغییر رمز عبور ناموفق بود."))
            }
        }
        val user = dao.getUserById(userId) ?: error("کاربر یافت نشد.")
        if (user.passwordHash != LocalAccounts.hashPassword(currentPass)) {
            throw IllegalArgumentException("رمز فعلی صحیح نیست.")
        }
        dao.updateUserPassword(userId, LocalAccounts.hashPassword(newPass))
    }

    // --- Local Preferences ---

    suspend fun setLanguage(lang: String) = prefs.setLanguage(lang)
    suspend fun setNotificationsEnabled(enabled: Boolean) = prefs.setNotificationsEnabled(enabled)
    suspend fun setSimulatedOffline(offline: Boolean) = prefs.setSimulatedOffline(offline)

    // --- Admin Operations (Blocked when Offline, Role-checked in DB/Backend) ---

    suspend fun adminManualBalanceAdjustment(
        adminId: String,
        targetUserId: String,
        amountMinor: Long,
        isCredit: Boolean,
        paymentReference: String,
        notes: String,
        expectedCurrency: Currency,
        idempotencyKey: String
    ): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        if (remote.isReady) {
            try {
                remote.adminAdjustBalanceRpc(
                    AdminAdjustBalanceRpcParams(
                        targetUserId, amountMinor, isCredit, paymentReference, notes, idempotencyKey,
                        expectedCurrency.code
                    )
                )
                syncAdminDatasets()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val conflict = e.message.orEmpty()
                if (conflict.contains("CURRENCY_SELECTION_REQUIRED")) {
                    throw IllegalStateException("مشتری هنوز واحد پولی حسابش را انتخاب نکرده است.")
                }
                if (conflict.contains("WALLET_CURRENCY_CHANGED") || conflict.contains("WALLET_CURRENCY_QUOTE_REQUIRED")) {
                    syncAdminDatasets()
                    throw IllegalStateException("واحد پولی کیف‌پول تغییر کرده است. قبل از ثبت، واحد و مبلغ را دوباره بررسی کنید.")
                }
                throw IllegalStateException(AuthErrorTranslator.toDariMessage(
                    e, "ثبت تعدیل تأیید نشد. دفتر معاملات را پیش از هر تلاش دیگری بررسی کنید."
                ))
            }
            return@runCatching
        }
        check(dao.getWalletByUserId(targetUserId)?.currency == expectedCurrency.code) {
            "واحد پولی کیف‌پول با مبلغ وارد‌شده مطابقت ندارد."
        }
        dao.adminManualBalanceAdjustment(adminId, targetUserId, amountMinor, isCredit, paymentReference, notes, idempotencyKey)
    }

    suspend fun adminDownloadReceipt(managerId: String, request: DepositRequest): Result<ByteArray> = runCatching {
        requireOnlineForFinancialAction()
        val manager = dao.getUserById(managerId)
        require(remote.isReady && manager?.role == UserRole.ADMIN.dbValue && manager.isActive &&
            AccountAssistanceOperator(managerId).hasVerifiedSession()) {
            "برای دیدن رسید، ورود دومرحله‌ای مدیر را تأیید کنید."
        }
        val path = request.receiptUri.orEmpty()
        val prefix = "${request.userId}/"
        val file = path.removePrefix(prefix)
        require(path.startsWith(prefix) && file.matches(Regex("[a-zA-Z0-9_-][a-zA-Z0-9._-]{0,150}\\.(jpg|jpeg|png|webp)", RegexOption.IGNORE_CASE))) {
            "مسیر رسید معتبر نیست."
        }
        commerceWrite("دریافت رسید از سرور ممکن نشد.") { remote.downloadPrivateReceipt(path) }
    }

    suspend fun adminReviewDeposit(
        adminId: String,
        depositId: String,
        approve: Boolean,
        adminNote: String
    ): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        if (remote.isReady) {
            try {
                remote.adminReviewDepositRpc(AdminReviewDepositRpcParams(depositId, approve, adminNote))
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) {
                val reason = when ((e as? com.example.data.remote.JahanApiException)?.message) {
                    "DEPOSIT_DUPLICATE_CREDIT" -> "این مرجع برای همین مقصد قبلاً منظور شده است. سند بانکی را تطبیق دهید. پرداخت جداگانه به مرجع واقعی و یکتای خودش نیاز دارد."
                    "documented opening required" -> "برای این ارز ابتدا ماندهٔ افتتاحیهٔ مستند خزانه را بررسی کنید."
                    "insufficient treasury balance" -> "موجودی خزانه برای این شارژ کافی نیست. اعتبار جدیدی ثبت نشد."
                    "DEPOSIT_ALREADY_REVIEWED" -> "این درخواست قبلاً بررسی شده است. فهرست را تازه کنید."
                    "DEPOSIT_CURRENCY_CHANGED" -> "ارز درخواست با ارز کیف پول یکسان نیست."
                    else -> AuthErrorTranslator.toDariMessage(e, "بررسی درخواست شارژ انجام نشد.")
                }
                throw IllegalStateException(reason,e)
            }
            try { syncAdminDatasets() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { throw IllegalStateException("نتیجه ثبت شد. فهرست را دوباره بارگیری کنید.",e) }
            return@runCatching
        }
        dao.adminReviewDepositRequest(adminId, depositId, approve, adminNote)
    }

    suspend fun adminUpdateOrderStatus(
        adminId: String,
        orderId: String,
        newStatus: OrderStatus,
        note: String
    ): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        if (remote.isReady) {
            try {
                remote.adminUpdateOrderStatusRpc(AdminUpdateOrderRpcParams(orderId, newStatus.dbValue, note))
                syncAdminDatasets()
            } catch (e: Throwable) {
                throw IllegalStateException(AuthErrorTranslator.toDariMessage(e, "به‌روزرسانی وضعیت سفارش انجام نشد."))
            }
            return@runCatching
        }
        dao.adminUpdateOrderStatusAtomically(adminId, orderId, newStatus, note)
    }

    suspend fun adminToggleUserActive(adminId: String, userId: String, active: Boolean, requestId: String): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        val admin = dao.getUserById(adminId)
        require(admin?.role == UserRole.ADMIN.dbValue) { "دسترسی غیرمجاز" }
        require(adminId != userId) { "مدیر نمی‌تواند حساب خود را غیرفعال کند." }
        if (remote.isReady) {
            require(admin.isActive && AccountAssistanceOperator(adminId).hasVerifiedSession()) {
                "برای تغییر وضعیت مشتری، ورود دومرحله‌ای مدیر را تأیید کنید."
            }
            val saved = commerceWrite("تغییر وضعیت حساب در سرور انجام نشد.") {
                remote.adminSetCustomerActive(userId, active, requestId)
            }
            syncAdminDatasets()
            val actual = commerceWrite("برای تأیید وضعیت، معلومات حساب را دوباره از سرور بگیرید.") {
                remote.fetchProfile(userId)?.isActive ?: error("No current profile response")
            }
            dao.setUserActive(userId, actual)
            check(saved == active && actual == active) { "وضعیت فعلی حساب با درخواست متفاوت است. معلومات تازهٔ حساب را بررسی کنید." }
            return@runCatching
        }
        dao.setUserActive(userId, active)
        dao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                actorId = adminId,
                actorName = admin.fullName,
                action = if (active) "USER_ENABLED" else "USER_DISABLED",
                targetType = "user",
                targetId = userId,
                details = if (active) "فعال‌سازی حساب کاربر $userId" else "غیرفعال‌سازی حساب کاربر $userId",
                createdAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun adminArchiveCatalog(adminId: String, table: String, id: String, archived: Boolean): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        require(dao.getUserById(adminId)?.role == UserRole.ADMIN.dbValue && remote.isReady)
        commerceWrite("تغییر وضعیت در سرور انجام نشد.") { remote.archiveCatalog(table, id, archived) }
        syncCatalogFromSupabase()
        Unit
    }

    suspend fun adminSaveProduct(adminId: String, product: ProductPackage): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        val admin = dao.getUserById(adminId)
        require(admin?.role == UserRole.ADMIN.dbValue) { "دسترسی غیرمجاز" }
        val id = product.id.ifBlank { "pkg_${UUID.randomUUID()}" }
        if (remote.isReady) {
            commerceWrite("ذخیره در سرور انجام نشد.") { remote.saveCatalogProduct(SupabaseProductDto(
                    id, product.gameId, product.providerId, product.title, product.subtitle,
                    product.tabGroup, product.amountLabel, product.validityLabel, product.description,
                    product.priceAfn, product.priceUsdMinor, product.priceToman, product.isActive, product.sortOrder,
                    product.catalogVisible, product.imageKey, product.requiresPlayerId
            )) }
            syncCatalogFromSupabase()
            return@runCatching
        }
        dao.insertProduct(
            ProductPackageEntity(
                id = id,
                gameId = product.gameId,
                providerId = product.providerId,
                title = product.title,
                subtitle = product.subtitle,
                tabGroup = product.tabGroup,
                amountLabel = product.amountLabel,
                validityLabel = product.validityLabel,
                description = product.description,
                priceAfn = product.priceAfn,
                priceUsdMinor = product.priceUsdMinor,
                priceToman = product.priceToman,
                isActive = product.isActive,
                sortOrder = product.sortOrder,
                catalogVisible = product.catalogVisible,
                imageKey = product.imageKey, requiresPlayerId = product.requiresPlayerId
            )
        )
        dao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                actorId = adminId,
                actorName = admin.fullName,
                action = "UPSERT_PRODUCT",
                targetType = "product",
                targetId = product.id,
                details = "ذخیره محصول ${product.title} | AFN:${product.priceAfn} USD:${product.priceUsdMinor} TOMAN:${product.priceToman}",
                createdAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun adminSaveGame(adminId: String, game: GameService): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        val admin = dao.getUserById(adminId)
        require(admin?.role == UserRole.ADMIN.dbValue) { "دسترسی غیرمجاز" }
        val id = game.id.ifBlank { "game_${UUID.randomUUID()}" }
        if (remote.isReady) {
            commerceWrite("ذخیره در سرور انجام نشد.") { remote.saveCatalogGame(SupabaseGameDto(
                    id, game.categoryId, game.name, game.subtitle, game.description, game.imageKey,
                    game.badgeText, game.serviceType.dbValue, game.requiresPlayerId, game.isPopular, game.isActive, game.homeOrder, game.marketKind, game.countryName, game.dialPrefix, game.nationalLength, game.deliveryVerified
            )) }
            syncCatalogFromSupabase()
            return@runCatching
        }
        dao.insertGame(
            GameServiceEntity(
                id = id,
                categoryId = game.categoryId,
                name = game.name,
                subtitle = game.subtitle,
                description = game.description,
                imageKey = game.imageKey,
                badgeText = game.badgeText,
                serviceType = game.serviceType.dbValue,
                requiresPlayerId = game.requiresPlayerId,
                isPopular = game.isPopular,
                homeOrder = game.homeOrder,
                marketKind = game.marketKind,
                countryName = game.countryName,
                dialPrefix = game.dialPrefix,
                nationalLength = game.nationalLength,
                deliveryVerified = game.deliveryVerified,
                isActive = game.isActive
            )
        )
    }

    suspend fun adminSaveProvider(adminId: String, provider: TelecomProvider): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        val admin = dao.getUserById(adminId)
        require(admin?.role == UserRole.ADMIN.dbValue) { "دسترسی غیرمجاز" }
        val id = provider.id.ifBlank { "prov_${UUID.randomUUID()}" }
        if (remote.isReady) {
            commerceWrite("ذخیره در سرور انجام نشد.") { remote.saveCatalogProvider(SupabaseProviderDto(
                    id, provider.code, provider.name, provider.persianName, provider.brandColorHex, provider.isActive, provider.logoKey
            )) }
            syncCatalogFromSupabase()
            return@runCatching
        }
        dao.insertProvider(
            TelecomProviderEntity(
                id = id,
                code = provider.code,
                name = provider.name,
                persianName = provider.persianName,
                brandColorHex = provider.brandColorHex,
                logoKey = provider.logoKey,
                isActive = provider.isActive
            )
        )
    }

    suspend fun adminSaveCategory(adminId: String, category: ServiceCategory): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        val admin = dao.getUserById(adminId)
        require(admin?.role == UserRole.ADMIN.dbValue) { "دسترسی غیرمجاز" }
        val id = category.id.ifBlank { "cat_${UUID.randomUUID()}" }
        if (remote.isReady) {
            commerceWrite("ذخیره در سرور انجام نشد.") { remote.saveCatalogCategory(SupabaseCategoryDto(
                    id, category.slug, category.title, category.type.dbValue, category.sortOrder, category.isActive
            )) }
            syncCatalogFromSupabase()
            return@runCatching
        }
        dao.insertCategory(
            CategoryEntity(
                id = id,
                slug = category.slug,
                title = category.title,
                type = category.type.dbValue,
                sortOrder = category.sortOrder,
                isActive = category.isActive
            )
        )
    }

    suspend fun adminSaveBanner(adminId: String, banner: Banner): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        val admin = dao.getUserById(adminId)
        require(admin?.role == UserRole.ADMIN.dbValue) { "دسترسی غیرمجاز" }
        val id = banner.id.ifBlank { "ban_${UUID.randomUUID()}" }
        if (remote.isReady) {
            commerceWrite("ذخیره در سرور انجام نشد.") { remote.saveCatalogBanner(SupabaseBannerDto(
                    id, banner.title, banner.subtitle, banner.badge, banner.imageKey,
                    banner.targetGameId, banner.sortOrder, banner.isActive
            )) }
            syncCatalogFromSupabase()
            return@runCatching
        }
        dao.insertBanner(
            BannerEntity(
                id = id,
                title = banner.title,
                subtitle = banner.subtitle,
                badge = banner.badge,
                imageKey = banner.imageKey,
                targetGameId = banner.targetGameId,
                sortOrder = banner.sortOrder,
                isActive = banner.isActive
            )
        )
    }

    suspend fun adminDeleteBanner(adminId: String, bannerId: String): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        val admin = dao.getUserById(adminId)
        require(admin?.role == UserRole.ADMIN.dbValue) { "دسترسی غیرمجاز" }
        if (remote.isReady) {
            val banner = remote.fetchBanners().firstOrNull { it.id == bannerId }
                ?: error("بنر پیدا نشد.")
            commerceWrite("بایگانی بنر در سرور انجام نشد.") { remote.saveCatalogBanner(banner.copy(isActive = false)) }
            syncCatalogFromSupabase()
            return@runCatching
        }
        error("بایگانی بنر به اتصال سرور نیاز دارد.")
    }

    suspend fun adminSendBroadcastNotification(
        adminId: String,
        targetUserId: String?,
        title: String,
        body: String
    ): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        val admin = dao.getUserById(adminId)
        require(admin?.role == UserRole.ADMIN.dbValue) { "دسترسی غیرمجاز" }
        require(title.isNotBlank() && body.isNotBlank()) { "عنوان و متن اعلان الزامی است." }
        require(title.trim().length <= 120 && body.trim().length <= 2_000) { "عنوان یا متن اعلان بسیار طولانی است." }
        if (remote.isReady) {
            commerceWrite("ارسال اعلان در سرور انجام نشد.") {
                remote.sendAdminNotification(targetUserId, title.trim(), body.trim())
            }
            return@runCatching
        }
        val now = System.currentTimeMillis()
        val recipients = if (targetUserId != null) {
            listOfNotNull(dao.getUserById(targetUserId))
        } else {
            dao.observeAllUsers(snapshotLimit).first().filter { it.role == UserRole.CUSTOMER.dbValue }
        }
        val notifications = recipients.map { user ->
            NotificationEntity(
                id = UUID.randomUUID().toString(),
                userId = user.id,
                title = title.trim(),
                body = body.trim(),
                type = "admin_broadcast",
                isRead = false,
                createdAtEpochMs = now
            )
        }
        dao.upsertNotifications(notifications)
        dao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                actorId = adminId,
                actorName = admin.fullName,
                action = "SEND_NOTIFICATION",
                targetType = "notification",
                targetId = targetUserId ?: "all_customers",
                details = "ارسال اعلان: $title",
                createdAtEpochMs = now
            )
        )
    }

    suspend fun adminUpdateSettings(adminId: String, settings: AppSettings): Result<Unit> = runCatching {
        requireOnlineForFinancialAction()
        val admin = dao.getUserById(adminId)
        require(admin?.role == UserRole.ADMIN.dbValue) { "دسترسی غیرمجاز" }
        if (remote.isReady) {
            val current = dao.observeSettings().first()?.toDomain() ?: unavailableLiveSettings()
            require(settings.termsText == current.termsText && settings.privacyText == current.privacyText) {
                "تغییر متن شرایط و حریم خصوصی در سرور فعلی پشتیبانی نمی‌شود."
            }
            val saved = commerceWrite("ذخیرهٔ تنظیمات در سرور انجام نشد.") { remote.saveAppSettings(SupabaseSettingsDto(
                supportPhone = settings.supportPhone, supportTelegram = settings.supportTelegram,
                supportEmail = settings.supportEmail, paymentInstructions = settings.paymentInstructions,
                receiptUploadEnabled = settings.receiptUploadEnabled
            )) }
            dao.upsertSettings(saved.toCacheEntity())
            return@runCatching
        }
        dao.upsertSettings(
            AppSettingsEntity(
                id = 1,
                supportPhone = settings.supportPhone,
                supportTelegram = settings.supportTelegram,
                supportEmail = settings.supportEmail,
                paymentInstructions = settings.paymentInstructions,
                termsText = settings.termsText,
                privacyText = settings.privacyText,
                receiptUploadEnabled = settings.receiptUploadEnabled,
                appVersion = settings.appVersion
            )
        )
    }

    private suspend fun <T> commerceWrite(fallback: String, action: suspend () -> T): T = try {
        action()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        throw IllegalStateException(AuthErrorTranslator.toDariMessage(e, fallback))
    }

    private fun SupabaseSettingsDto.toCacheEntity(): AppSettingsEntity {
        val copy = AppSettings()
        return AppSettingsEntity(
            id = 1, supportPhone = supportPhone, supportTelegram = supportTelegram,
            supportEmail = supportEmail, paymentInstructions = paymentInstructions,
            termsText = copy.termsText, privacyText = copy.privacyText,
            receiptUploadEnabled = receiptUploadEnabled, appVersion = copy.appVersion
        )
    }

    // --- Supabase Sync Helpers ---

    private suspend fun loadNewlyProvisionedProfile(
        uid: String,
        fallbackName: String,
        e164Phone: String,
        currency: Currency
    ): UserProfile {
        var dto = runCatching { remote.fetchProfile(uid) }.getOrNull()
        if (dto == null) {
            delay(200L)
            dto = runCatching { remote.fetchProfile(uid) }.getOrNull()
        }
        val now = System.currentTimeMillis()
        val userEntity = if (dto != null) {
            UserEntity(
                id = dto.id,
                fullName = dto.fullName,
                phone = dto.phone.ifBlank { e164Phone },
                email = dto.email,
                passwordHash = "",
                role = dto.role,
                currency = dto.currency,
                isActive = dto.isActive,
                avatarUrl = dto.avatarUrl,
                createdAtEpochMs = now
            )
        } else {
            UserEntity(
                id = uid,
                fullName = fallbackName,
                phone = e164Phone,
                email = "",
                passwordHash = "",
                role = UserRole.CUSTOMER.dbValue,
                currency = currency.code,
                isActive = true,
                avatarUrl = null,
                createdAtEpochMs = now
            )
        }
        dao.insertUser(userEntity)
        syncUserOrdersAndWallet(uid)
        syncUserLedger(uid)
        syncUserDeposits(uid)
        syncNotifications(uid)
        return userEntity.toDomain()
    }

    private suspend fun syncAuthenticatedUserFromSupabase(
        uid: String,
        includeAdmin: Boolean = true,
        allowCachedOnError: Boolean = true,
        alreadyFetched: SupabaseProfileDto? = null,
    ): UserProfile? {
        val dto = alreadyFetched ?: try {
            remote.fetchProfile(uid)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val statusCode = (e as? com.example.data.remote.JahanApiException)?.statusCode
            if (statusCode != 401 && statusCode != 403) {
                if (!allowCachedOnError) throw e
                return dao.getUserById(uid)?.toDomain()
            }
            null
        }
        // A missing or inactive server profile is authoritative; never replace it
        // with cached admin/customer authority after a server denies access.
        if (dto == null || !dto.isActive) {
            logout()
            return null
        }
        val now = System.currentTimeMillis()
        val userEntity = UserEntity(
            id = dto.id,
            fullName = dto.fullName,
            phone = dto.phone,
            email = dto.email,
            passwordHash = "",
            role = dto.role,
            currency = dto.currency,
            isActive = dto.isActive,
            avatarUrl = dto.avatarUrl,
            createdAtEpochMs = dto.createdAt?.serverEpochMs() ?: dao.getUserById(uid)?.createdAtEpochMs ?: now
        )
        dao.insertUser(userEntity)
        if (dto.role == "admin" && com.example.data.remote.JahanApi.currentUserOrNull()?.appMetadata?.get("owner_bootstrap")?.toString()=="true") return userEntity.toDomain()
        when (dto.hostedCurrencyGate(remote.hostedSessionIncludesGoogle(uid))) {
            HostedCurrencyGate.SELECT -> {
                prefs.updateVerifiedHostedCurrencyState(uid, completion = false)
                return userEntity.toDomain()
            }
            HostedCurrencyGate.UNCONFIRMED -> {
                if (prefs.preferences.first().currentUserId == uid) {
                    prefs.setCurrentUser(null, currencySetupDone = false)
                }
                return null
            }
            HostedCurrencyGate.READY -> Unit
        }
        // Only account-matched, explicit backend state may replace the cached onboarding flag.
        syncUserOrdersAndWallet(uid)
        // Another device may finish setup. Reveal the store only after this device
        // has also received the matching authoritative wallet.
        if (dto.currencySelectionPending == false && dao.getWalletByUserId(uid)?.currency == dto.currency &&
            remote.currentHostedSessionUserId() == uid
        ) {
            prefs.updateVerifiedHostedCurrencyState(uid, completion = true)
        }
        coroutineScope {
            val ledger = async { syncUserLedger(uid) }
            val deposits = async { syncUserDeposits(uid) }
            syncNotifications(uid)
            ledger.await()
            deposits.await()
        }
        if (includeAdmin && UserRole.fromDb(dto.role) == UserRole.ADMIN && dto.isActive && AccountAssistanceOperator(uid).hasVerifiedSession()) {
            syncAdminDatasets()
        }
        return userEntity.toDomain()
    }

    private suspend fun syncCatalogFromSupabase() {
        runCatching {
            coroutineScope {
            val bannersFetch = async { remote.fetchBanners() }
            val gamesFetch = async { remote.fetchGames() }
            val providersFetch = async { remote.fetchProviders() }
            val productsFetch = async { remote.fetchProducts() }
            val settingsFetch = async { remote.fetchAppSettings() }
            val cats = remote.fetchCategories().map {
                CategoryEntity(it.id, it.slug, it.title, it.type, it.sortOrder, it.isActive)
            }

            val bans = bannersFetch.await().map {
                BannerEntity(it.id, it.title, it.subtitle, it.badge, it.imageKey, it.targetGameId, it.sortOrder, it.isActive)
            }

            val games = gamesFetch.await().map {
                GameServiceEntity(it.id, it.categoryId, it.name, it.subtitle, it.description, it.imageKey, it.badgeText, it.serviceType, it.requiresPlayerId, it.isPopular, it.isActive, it.homeOrder, it.marketKind, it.countryName, it.dialPrefix, it.nationalLength, it.deliveryVerified, it.isArchived)
            }

            val provs = providersFetch.await().map {
                TelecomProviderEntity(it.id, it.code, it.name, it.persianName, it.brandColorHex, it.isActive, it.logoKey)
            }

            val prods = productsFetch.await().map {
                ProductPackageEntity(it.id, it.gameId, it.providerId, it.title, it.subtitle, it.tabGroup, it.amountLabel, it.validityLabel, it.description, it.priceAfn, it.priceUsdMinor, it.priceToman, it.isActive, it.sortOrder, it.catalogVisible, it.imageKey, it.requiresPlayerId, it.isArchived)
            }

            val settings = settingsFetch.await()
            dao.cacheCatalogWindow(cats, bans, games, provs, prods)
            if (settings != null) dao.upsertSettings(settings.toCacheEntity())
            prefs.setLastSync(System.currentTimeMillis())
            }
        }
    }

    suspend fun refreshForegroundData(includeCatalog: Boolean): Int {
        if (!remote.isReady || !isOnline.first()) return 0
        val uid = prefs.preferences.first().currentUserId ?: return 0
        if (includeCatalog) syncCatalogFromSupabase()
        val user = syncAuthenticatedUserFromSupabase(uid, includeAdmin = false)
        if (user?.role != UserRole.ADMIN || !user.isActive ||
            !AccountAssistanceOperator(uid).hasVerifiedSession()
        ) {
            businessPages.invalidate()
            return 0
        }
        val verified = syncAdminDatasets(includeArrivals=true) ?: return 0
        if (prefs.preferences.first().currentUserId != uid) return 0
        return verified
    }

    suspend fun refreshOrderHistory(orderId: String) {
        if (!remote.isReady || !isOnline.first()) return
        try {
            businessPages.orders(mapOf("id" to orderId),null)
            dao.insertOrderHistories(remote.fetchOrderHistory(orderId).map {
                OrderStatusHistoryEntity(it.id, it.orderId, it.fromStatus, it.toStatus, it.changedBy, it.note, it.createdAt.serverEpochMs())
            })
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep the last confirmed history when the device cannot refresh it.
        }
    }

    private fun SupabaseLedgerDto.toCacheEntity() = LedgerTransactionEntity(
        id = id, userId = userId, walletId = walletId, type = type, amountMinor = amountMinor,
        isCredit = direction == "credit", currency = currency, balanceBeforeMinor = balanceBeforeMinor,
        balanceAfterMinor = balanceAfterMinor, referenceId = referenceId, notes = description,
        adminId = createdBy, idempotencyKey = idempotencyKey, createdAtEpochMs = createdAt.serverEpochMs()
    )

    private suspend fun syncUserOrdersAndWallet(userId: String) {
        runCatching {
            remote.fetchUserWallet(userId)?.let { w ->
                dao.insertWallet(WalletEntity(w.id, w.userId, w.currency, w.balanceMinor, System.currentTimeMillis()))
            }
            val orders = remote.fetchUserOrders(userId).map { o ->
                OrderEntity(
                    id = o.id,
                    orderNumber = o.orderNumber,
                    userId = o.userId,
                    productId = o.productId,
                    productTitle = o.productTitle,
                    packageLabel = o.packageLabel,
                    serviceType = o.serviceType,
                    recipientId = o.recipientId,
                    notes = o.notes,
                    currency = o.currency,
                    priceMinor = o.priceMinor,
                    status = o.status,
                    rejectionReason = o.rejectionReason,
                    idempotencyKey = o.idempotencyKey,
                    imageKey = o.imageKey,
                    createdAtEpochMs = o.createdAt.serverEpochMs(),
                    updatedAtEpochMs = o.updatedAt.serverEpochMs(),
                    receiptInfo = o.receipt?.toString()
                )
            }
            if (orders.isNotEmpty()) dao.upsertOrders(orders)
            prefs.setLastSync(System.currentTimeMillis())
        }
    }

    private suspend fun syncUserLedger(userId: String) {
        runCatching {
            val entries = remote.fetchUserLedger(userId).map { it.toCacheEntity() }
            if (entries.isNotEmpty()) dao.upsertLedgerEntries(entries)
        }
    }

    private suspend fun syncUserDeposits(userId: String) {
        runCatching {
            val list = remote.fetchUserDeposits(userId).map { it.toCacheEntity() }
            if (list.isNotEmpty()) dao.upsertDepositRequests(list)
        }
    }

    private suspend fun syncNotifications(userId: String) {
        runCatching {
            val list = remote.fetchNotifications(userId).map { n ->
                NotificationEntity(
                    id = n.id,
                    userId = n.userId,
                    title = n.title,
                    body = n.body,
                    type = n.type,
                    isRead = n.isRead,
                    createdAtEpochMs = n.createdAt.serverEpochMs()
                )
            }
            if (list.isNotEmpty()) dao.upsertNotifications(list)
        }
    }

    suspend fun refreshVerifiedAdminData(userId: String) {
        if (remote.isReady && isOnline.first() && AccountAssistanceOperator(userId).hasVerifiedSession()) {
            syncCatalogFromSupabase()
            syncAdminDatasets()
        }
    }

    private suspend fun syncAdminDatasets(includeArrivals: Boolean=false): Int? {
        return try {
            val uid=prefs.preferences.first().currentUserId ?: return null
            // Screens request their own bounded page; background refresh must not refetch all lists.
            businessPages.invalidate()
            if(includeArrivals) {
                val snapshot=foregroundOrderArrivals.begin(uid)
                businessPages.arrivalPages(foregroundOrderArrivals.boundaryFor(uid),snapshot::add)
                check(prefs.preferences.first().currentUserId==uid)
                snapshot.finish()
            } else 0
        } catch(e:kotlinx.coroutines.CancellationException) { throw e }
        catch(_:Exception) { null }
    }

}
