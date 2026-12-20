package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.LocalPreferences
import com.example.data.repository.ArianaRepository
import com.example.data.repository.BackendMode
import com.example.domain.model.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface AuthUiState {
    data object Loading : AuthUiState
    data object Unauthenticated : AuthUiState
    data class NeedsCurrencySelection(val user: UserProfile) : AuthUiState
    data class Authenticated(val user: UserProfile) : AuthUiState
}

data class ArianaAppUiState(
    val authState: AuthUiState = AuthUiState.Loading,
    val backendMode: BackendMode = BackendMode.LocalSandbox,
    val isOnline: Boolean = true,
    val localPrefs: LocalPreferences = LocalPreferences(),
    val wallet: Wallet? = null,
    val categories: List<ServiceCategory> = emptyList(),
    val banners: List<Banner> = emptyList(),
    val games: List<GameService> = emptyList(),
    val providers: List<TelecomProvider> = emptyList(),
    val products: List<ProductPackage> = emptyList(),
    val userOrders: List<Order> = emptyList(),
    val userLedger: List<LedgerTransaction> = emptyList(),
    val userDeposits: List<DepositRequest> = emptyList(),
    val notifications: List<AppNotification> = emptyList(),
    val settings: AppSettings = AppSettings(),
    // Admin collections (only populated when user.role == ADMIN)
    val allUsers: List<UserProfile> = emptyList(),
    val allWallets: List<Wallet> = emptyList(),
    val allOrders: List<Order> = emptyList(),
    val allLedger: List<LedgerTransaction> = emptyList(),
    val allDeposits: List<DepositRequest> = emptyList(),
    val auditLogs: List<AuditLog> = emptyList(),
    // Transient action state
    val actionInProgress: Boolean = false,
    val actionMessage: String? = null,
    val actionError: String? = null,
    val lastCreatedOrder: Order? = null,
    val favoriteGameIds: Set<String> = setOf("game_pubg"),
    val pendingOtpPhone: String? = null,
    val smsUnavailablePhone: String? = null
)

private data class AuthPromptState(
    val pendingOtpPhone: String? = null,
    val smsUnavailablePhone: String? = null
)

class ArianaViewModel(
    private val repository: ArianaRepository
) : ViewModel() {

    private val _transientMessage = MutableStateFlow<String?>(null)
    private val _transientError = MutableStateFlow<String?>(null)
    private val _actionLoading = MutableStateFlow(false)
    private val _lastOrder = MutableStateFlow<Order?>(null)
    private val _favorites = MutableStateFlow(setOf("game_pubg"))
    private val _initialized = MutableStateFlow(false)
    private val _authPrompts = MutableStateFlow(AuthPromptState())

    init {
        viewModelScope.launch {
            repository.initialize()
            _initialized.value = true
        }
    }

    private val authUserFlow: Flow<Pair<LocalPreferences, UserProfile?>> =
        repository.localPrefs.flatMapLatest { prefs ->
            val uid = prefs.currentUserId
            if (uid.isNullOrBlank()) {
                flowOf(prefs to null)
            } else {
                repository.observeUser(uid).map { prefs to it }
            }
        }

    private val catalogFlow = combine(
        repository.observeCategories(),
        repository.observeBanners(),
        repository.observeGames(),
        repository.observeProviders(),
        repository.observeProducts()
    ) { cats, bans, games, provs, prods ->
        CatalogBundle(cats, bans, games, provs, prods)
    }

    private val userScopedFlow: Flow<UserScopedBundle> = authUserFlow.flatMapLatest { (prefs, user) ->
        if (user == null) {
            flowOf(UserScopedBundle())
        } else {
            val baseUserFlow = combine(
                repository.observeWallet(user.id),
                repository.observeUserOrders(user.id),
                repository.observeUserLedger(user.id),
                repository.observeUserDeposits(user.id),
                repository.observeNotifications(user.id)
            ) { wallet, orders, ledger, deposits, notifs ->
                UserScopedBundle(
                    ownerId=user.id,
                    wallet = wallet,
                    userOrders = orders,
                    userLedger = ledger,
                    userDeposits = deposits,
                    notifications = notifs
                )
            }
            if (user.role == UserRole.ADMIN) {
                combine(
                    baseUserFlow,
                    repository.observeAllUsers(),
                    repository.observeAllWallets(),
                    repository.observeAllOrders(),
                    repository.observeAllLedger(),
                    repository.observeAllDeposits(),
                    repository.observeAuditLogs()
                ) { arr ->
                    val base = arr[0] as UserScopedBundle
                    @Suppress("UNCHECKED_CAST")
                    base.copy(
                        allUsers = arr[1] as List<UserProfile>,
                        allWallets = arr[2] as List<Wallet>,
                        allOrders = arr[3] as List<Order>,
                        allLedger = arr[4] as List<LedgerTransaction>,
                        allDeposits = arr[5] as List<DepositRequest>,
                        auditLogs = arr[6] as List<AuditLog>
                    )
                }
            } else {
                baseUserFlow
            }
        }
    }

    val uiState: StateFlow<ArianaAppUiState> = combine(
        _initialized,
        authUserFlow,
        repository.isOnline,
        catalogFlow,
        userScopedFlow,
        repository.observeSettings(),
        _actionLoading,
        _transientMessage,
        _transientError,
        _lastOrder,
        _favorites,
        _authPrompts
    ) { arr ->
        val initialized = arr[0] as Boolean
        @Suppress("UNCHECKED_CAST")
        val (prefs, user) = arr[1] as Pair<LocalPreferences, UserProfile?>
        val online = arr[2] as Boolean
        val catalog = arr[3] as CatalogBundle
        val scoped = (arr[4] as UserScopedBundle).takeIf { it.ownerId==user?.id } ?: UserScopedBundle()
        val settings = arr[5] as AppSettings
        val loading = arr[6] as Boolean
        val msg = arr[7] as String?
        val err = arr[8] as String?
        val lastOrd = (arr[9] as Order?)?.takeIf { it.userId==user?.id }
        @Suppress("UNCHECKED_CAST")
        val favs = arr[10] as Set<String>
        val prompts = arr[11] as AuthPromptState

        val authState = when {
            !initialized -> AuthUiState.Loading
            user == null -> AuthUiState.Unauthenticated
            !prefs.hasCompletedCurrencySetup -> AuthUiState.NeedsCurrencySelection(user)
            else -> AuthUiState.Authenticated(user)
        }

        ArianaAppUiState(
            authState = authState,
            backendMode = repository.backendMode,
            isOnline = online,
            localPrefs = prefs,
            wallet = scoped.wallet,
            categories = catalog.categories,
            banners = catalog.banners,
            games = catalog.games,
            providers = catalog.providers,
            products = catalog.products,
            userOrders = scoped.userOrders,
            userLedger = scoped.userLedger,
            userDeposits = scoped.userDeposits,
            notifications = scoped.notifications,
            settings = settings,
            allUsers = scoped.allUsers,
            allWallets = scoped.allWallets,
            allOrders = scoped.allOrders,
            allLedger = scoped.allLedger,
            allDeposits = scoped.allDeposits,
            auditLogs = scoped.auditLogs,
            actionInProgress = loading,
            actionMessage = msg,
            actionError = err,
            lastCreatedOrder = lastOrd,
            favoriteGameIds = favs,
            pendingOtpPhone = prompts.pendingOtpPhone,
            smsUnavailablePhone = prompts.smsUnavailablePhone
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = ArianaAppUiState()
    )

    val businessPages get()=repository.businessPages

    suspend fun refreshForegroundData(includeCatalog: Boolean) = repository.refreshForegroundData(includeCatalog)

    fun observeOrderDetail(orderId: String): Flow<Pair<Order?, List<OrderStatusHistoryItem>>> =
        combine(repository.observeOrder(orderId), repository.observeOrderHistory(orderId)) { ord, hist ->
            ord to hist
        }.onStart {
            viewModelScope.launch { repository.refreshOrderHistory(orderId) }
        }

    fun clearFeedback() {
        _transientMessage.value = null
        _transientError.value = null
    }

    fun dismissAuthPrompts() {
        _authPrompts.value = AuthPromptState()
    }

    fun toggleFavorite(gameId: String) {
        val current = _favorites.value
        _favorites.value = if (gameId in current) current - gameId else current + gameId
    }

    // --- Auth Actions ---

    private var checkingApproval=false
    fun checkRegistrationApproval() {
        if(checkingApproval || _actionLoading.value)return
        checkingApproval=true
        viewModelScope.launch {
            val api=com.example.data.remote.JahanApi
            try {
                val status=api.checkApproval(false)
                when(status){
                    "activated" -> {
                        val user=checkNotNull(api.currentUserOrNull())
                        repository.completeHostedSignIn(user.id, requireExplicitCurrencyState=false).getOrThrow()
                        _transientError.value=null
                        approvalNotice.value="حساب شما فعال شد. خوش آمدید!"
                    }
                    "rejected" -> approvalNotice.value="درخواست تأیید نشد. برای دیدن دلیل، با شماره و رمز خود وارد شوید."
                    "expired" -> approvalNotice.value="برای بررسی وضعیت، دوباره با شماره و رمز خود وارد شوید."
                }
            } catch(e:kotlinx.coroutines.CancellationException){ throw e }
            catch(_:Exception){
                if(!api.awaitingApproval.value)approvalNotice.value="اتصال کامل نشد. دوباره وارد شوید."
            } finally { checkingApproval=false }
        }
    }
    val approvalNotice=MutableStateFlow<String?>(null)

    fun login(identifier: String, password: String) = launchAction {
        repository.login(identifier, password).getOrThrow()
    }


    fun quickDemoLogin(role: UserRole) = launchAction {
        repository.quickDemoLogin(role).getOrThrow()
    }

    fun register(fullName: String, phone: String, password: String, currency: Currency) {
        viewModelScope.launch {
            _actionLoading.value = true
            _transientError.value = null
            _transientMessage.value = null
            val res = repository.register(fullName, phone, password, currency)
            _actionLoading.value = false
            res.onSuccess { outcome ->
                when (outcome) {
                    is com.example.data.repository.RegisterOutcome.Authenticated -> {
                        _authPrompts.value = AuthPromptState()
                        _transientMessage.value = "حساب کاربری با موفقیت ایجاد شد."
                    }
                    is com.example.data.repository.RegisterOutcome.OtpRequired -> {
                        _authPrompts.value = AuthPromptState(pendingOtpPhone = outcome.phoneE164)
                    }
                }
            }.onFailure { err ->
                if (err is SmsVerificationUnavailableException) {
                    _authPrompts.value = AuthPromptState(smsUnavailablePhone = err.normalizedPhoneE164)
                }
                if (err is kotlinx.coroutines.CancellationException) throw err
                _transientError.value = localizedUiError(err, "ایجاد حساب انجام نشد. دوباره تلاش کنید.")
            }
        }
    }

    fun verifyRegistrationOtp(phoneE164: String, otpCode: String) = launchAction {
        repository.verifyRegistrationOtp(phoneE164, otpCode).getOrThrow()
        _authPrompts.value = AuthPromptState()
        _transientMessage.value = "شماره موبایل شما تایید شد و وارد حساب شدید."
    }

    fun resendRegistrationOtp(phoneE164: String) = launchAction {
        repository.resendRegistrationOtp(phoneE164).getOrThrow()
        _transientMessage.value = "کد تایید جدید ارسال شد."
    }

    fun submitAdminAssistedProvisioning(
        phone: String,
        fullName: String,
        currency: Currency,
        notes: String
    ) = launchAction {
        val msg = repository.requestAccountAssistance(
            phoneInput = phone,
            fullName = fullName,
            currency = currency,
            requestType = "account_provisioning",
            notes = notes
        ).getOrThrow()
        _authPrompts.value = AuthPromptState()
        _transientMessage.value = msg
    }

    fun selectInitialCurrency(userId: String, currency: Currency) = launchAction {
        repository.selectInitialCurrency(userId, currency).getOrThrow()
    }

    fun redeemAdminCode(code: String, password: String) = launchAction {
        repository.redeemAdminCode(code, password).getOrThrow()
        _transientMessage.value = "رمز ثبت شد. اکنون با شماره موبایل وارد شوید."
    }

    fun recoverAccount(identifier: String) = launchAction {
        val msg = repository.recoverAccount(identifier).getOrThrow()
        _transientMessage.value = msg
    }

    fun refreshVerifiedAdminData(userId: String) {
        viewModelScope.launch { repository.refreshVerifiedAdminData(userId) }
    }

    fun logout() {
        viewModelScope.launch {
            _authPrompts.value = AuthPromptState()
            _lastOrder.value=null;_transientError.value=null;_transientMessage.value=null;_favorites.value=emptySet()
            repository.logout()
        }
    }

    // --- Customer Actions ---

    fun placeOrder(
        userId: String,
        productId: String,
        recipientId: String,
        notes: String,
        idempotencyKey: String,
        expectedCurrency: Currency,
        expectedPriceMinor: Long,
        customAmountMinor: Long? = null,
        purchasePin: String = "", finalCustomer: String? = null,
        onSuccess: (Order) -> Unit
    ) {
        viewModelScope.launch {
            _actionLoading.value = true
            _transientError.value = null
            val res = repository.placeOrder(userId, productId, recipientId, notes, idempotencyKey, expectedCurrency, expectedPriceMinor, customAmountMinor,purchasePin,finalCustomer)
            _actionLoading.value = false
            res.onSuccess { order ->
                _lastOrder.value = order
                onSuccess(order)
            }.onFailure { err ->
                _transientError.value = err.message ?: "خطا در ثبت سفارش"
            }
        }
    }

    fun submitDepositRequest(
        userId: String,
        amountMinor: Long,
        paymentReference: String,
        notes: String,
        receiptUri: String?,
        requestId: String,
        paymentMethodId: String,
        methodRevision: Int,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _actionLoading.value = true
            _transientError.value = null
            val res = repository.submitDepositRequest(
                userId, amountMinor, paymentReference, notes, receiptUri, requestId, paymentMethodId, methodRevision
            )
            _actionLoading.value = false
            res.onSuccess {
                _transientMessage.value = "درخواست شارژ ثبت شد و پس از بررسی مدیر اعمال می‌شود."
                onSuccess()
            }.onFailure {
                _transientError.value = it.message ?: "خطا در ثبت درخواست"
            }
        }
    }

    fun markNotificationRead(id: String) {
        viewModelScope.launch { repository.markNotificationRead(id) }
    }

    fun markAllNotificationsRead(userId: String) {
        viewModelScope.launch { repository.markAllNotificationsRead(userId) }
    }

    fun updateProfile(userId: String, fullName: String, phone: String) = launchAction {
        repository.updateProfile(userId, fullName, phone).getOrThrow()
        _transientMessage.value = "معلومات پروفایل به‌روزرسانی شد."
    }

    fun changePassword(userId: String, currentPass: String, newPass: String) = launchAction {
        repository.changePassword(userId, currentPass, newPass).getOrThrow()
        _transientMessage.value = "رمز عبور با موفقیت تغییر یافت."
    }

    fun setLanguage(lang: String) {
        viewModelScope.launch { repository.setLanguage(lang) }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setNotificationsEnabled(enabled) }
    }

    fun setSimulatedOffline(offline: Boolean) {
        viewModelScope.launch { repository.setSimulatedOffline(offline) }
    }

    // --- Admin Actions ---

    fun adminManualBalanceAdjustment(
        adminId: String,
        targetUserId: String,
        amountMinor: Long,
        isCredit: Boolean,
        paymentReference: String,
        notes: String,
        expectedCurrency: Currency,
        idempotencyKey: String,
        onSuccess: () -> Unit = {}
    ) = launchAction {
        repository.adminManualBalanceAdjustment(
            adminId = adminId,
            targetUserId = targetUserId,
            amountMinor = amountMinor,
            isCredit = isCredit,
            paymentReference = paymentReference,
            notes = notes,
            expectedCurrency = expectedCurrency,
            idempotencyKey = idempotencyKey
        ).getOrThrow()
        _transientMessage.value = if (isCredit) "موجودی حساب مشتری با موفقیت شارژ شد." else "تعدیل موجودی ثبت شد."
        onSuccess()
    }

    suspend fun adminDownloadReceipt(managerId: String, request: DepositRequest): Result<ByteArray> =
        repository.adminDownloadReceipt(managerId, request)

    fun adminReviewDeposit(adminId: String, depositId: String, approve: Boolean, note: String) = launchAction {
        repository.adminReviewDeposit(adminId, depositId, approve, note).getOrThrow()
        _transientMessage.value = if (approve) "درخواست شارژ تایید و به حساب اضافه شد." else "درخواست شارژ رد شد."
    }

    fun adminUpdateOrderStatus(adminId: String, orderId: String, newStatus: OrderStatus, note: String) = launchAction {
        repository.adminUpdateOrderStatus(adminId, orderId, newStatus, note).getOrThrow()
        _transientMessage.value = "وضعیت سفارش به «${newStatus.persianLabel}» تغییر یافت."
    }

    private val pendingCustomerStatus = mutableMapOf<Triple<String, String, Boolean>, String>()

    fun adminToggleUserActive(adminId: String, userId: String, active: Boolean) = launchAction {
        val key = Triple(adminId, userId, active)
        // Keep the submitted request token on ambiguous transport failure, never auto-retry.
        val requestId = pendingCustomerStatus.getOrPut(key) { UUID.randomUUID().toString() }
        repository.adminToggleUserActive(adminId, userId, active, requestId).getOrThrow()
        pendingCustomerStatus.remove(key)
        _transientMessage.value = if (active) "حساب مشتری فعال شد." else "حساب مشتری غیرفعال شد."
    }

    fun adminArchiveCatalog(adminId: String, table: String, id: String, archived: Boolean) = launchAction {
        repository.adminArchiveCatalog(adminId, table, id, archived).getOrThrow()
        _transientMessage.value = if (archived) "به حذف‌شده‌ها منتقل شد." else "بازیابی شد. برای نمایش یا فروش، ویرایش کنید."
    }

    fun adminSaveProduct(adminId: String, product: ProductPackage, onSuccess: () -> Unit = {}) = launchAction {
        repository.adminSaveProduct(adminId, product).getOrThrow()
        _transientMessage.value = "بسته محصول ذخیره شد."
        onSuccess()
    }

    fun adminSaveGame(adminId: String, game: GameService) = launchAction {
        repository.adminSaveGame(adminId, game).getOrThrow()
        _transientMessage.value = "اطلاعات بازی ذخیره شد."
    }

    fun adminSaveProvider(adminId: String, provider: TelecomProvider) = launchAction {
        repository.adminSaveProvider(adminId, provider).getOrThrow()
        _transientMessage.value = "اطلاعات اپراتور ذخیره شد."
    }

    fun adminSaveCategory(adminId: String, category: ServiceCategory) = launchAction {
        repository.adminSaveCategory(adminId, category).getOrThrow()
        _transientMessage.value = "دسته‌بندی ذخیره شد."
    }

    fun adminSaveBanner(adminId: String, banner: Banner) = launchAction {
        repository.adminSaveBanner(adminId, banner).getOrThrow()
        _transientMessage.value = "بنر صفحه اصلی ذخیره شد."
    }

    fun adminDeleteBanner(adminId: String, bannerId: String) = launchAction {
        repository.adminDeleteBanner(adminId, bannerId).getOrThrow()
        _transientMessage.value = "بنر حذف شد."
    }

    fun adminSendBroadcast(adminId: String, targetUserId: String?, title: String, body: String) = launchAction {
        repository.adminSendBroadcastNotification(adminId, targetUserId, title, body).getOrThrow()
        _transientMessage.value = "اعلان با موفقیت ارسال شد."
    }

    fun adminUpdateSettings(adminId: String, settings: AppSettings) = launchAction {
        repository.adminUpdateSettings(adminId, settings).getOrThrow()
        _transientMessage.value = "تنظیمات عمومی سیستم ذخیره شد."
    }

    private fun launchAction(block: suspend () -> Unit) {
        viewModelScope.launch {
            _actionLoading.value = true
            _transientError.value = null
            try {
                block()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _transientError.value = localizedUiError(e)
            } finally {
                _actionLoading.value = false
            }
        }
    }

    private data class CatalogBundle(
        val categories: List<ServiceCategory> = emptyList(),
        val banners: List<Banner> = emptyList(),
        val games: List<GameService> = emptyList(),
        val providers: List<TelecomProvider> = emptyList(),
        val products: List<ProductPackage> = emptyList()
    )

    private data class UserScopedBundle(
        val ownerId:String? = null,
        val wallet: Wallet? = null,
        val userOrders: List<Order> = emptyList(),
        val userLedger: List<LedgerTransaction> = emptyList(),
        val userDeposits: List<DepositRequest> = emptyList(),
        val notifications: List<AppNotification> = emptyList(),
        val allUsers: List<UserProfile> = emptyList(),
        val allWallets: List<Wallet> = emptyList(),
        val allOrders: List<Order> = emptyList(),
        val allLedger: List<LedgerTransaction> = emptyList(),
        val allDeposits: List<DepositRequest> = emptyList(),
        val auditLogs: List<AuditLog> = emptyList()
    )
}
