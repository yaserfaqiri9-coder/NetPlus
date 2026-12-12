package com.example

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ArianaDao
import com.example.data.local.ArianaDatabase
import com.example.data.local.UserPreferencesStore
import com.example.data.remote.JahanRemoteDataSource
import com.example.data.repository.ArianaRepository
import com.example.data.repository.NetworkMonitor
import com.example.data.repository.RegisterOutcome
import com.example.domain.model.AfghanPhoneUtils
import com.example.domain.model.AuthErrorTranslator
import com.example.domain.model.Currency
import com.example.domain.model.SmsVerificationUnavailableException
import com.example.domain.model.UserRole
import com.example.domain.model.validPersonalPassword
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ArianaAuthTest {

    private lateinit var context: Context
    private lateinit var db: ArianaDatabase
    private lateinit var dao: ArianaDao
    private lateinit var prefs: UserPreferencesStore
    private lateinit var repo: ArianaRepository

    @Test
    fun historySearchMatchesLocalAndInternationalPhoneFormatsWithoutMixingAccounts() {
        val phone = "+93700123456"
        assertTrue(AfghanPhoneUtils.matchesHistoryNumber(phone, "۰۷۰۰ ۱۲۳-۴۵۶"))
        assertTrue(AfghanPhoneUtils.matchesHistoryNumber(phone, "٠٠٩٣(٠)٧٠٠١٢٣٤٥٦"))
        assertTrue(AfghanPhoneUtils.matchesHistoryNumber(phone, "۰۷۰۰"))
        assertFalse(AfghanPhoneUtils.matchesHistoryNumber(phone, "+93700123457"))
        assertFalse(AfghanPhoneUtils.matchesHistoryNumber("1000001", "0001"))
    }

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork
        if (activeNetwork != null) {
            val caps = ShadowNetworkCapabilities.newInstance()
            Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            Shadows.shadowOf(cm).setNetworkCapabilities(activeNetwork, caps)
        }
        db = Room.inMemoryDatabaseBuilder(context, ArianaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.arianaDao()
        prefs = UserPreferencesStore(context)
        repo = ArianaRepository(
            context = context,
            dao = dao,
            prefs = prefs,
            networkMonitor = NetworkMonitor(context),
            remote = JahanRemoteDataSource(null)
        )
        runBlocking {
            prefs.setSimulatedOffline(false)
            prefs.setCurrentUser(null, currencySetupDone = true)
            repo.initialize()
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `afghan phone normalization converts all valid local and international variants to E164`() {
        assertEquals("+93700123456", AfghanPhoneUtils.normalizeToE164("0700123456"))
        assertEquals("+93700123456", AfghanPhoneUtils.normalizeToE164("700123456"))
        assertEquals("+93700123456", AfghanPhoneUtils.normalizeToE164("+93700123456"))
        assertEquals("+93700123456", AfghanPhoneUtils.normalizeToE164("+93 0700-123-456"))
        assertEquals("+93700123456", AfghanPhoneUtils.normalizeToE164("0093700123456"))
        assertEquals("+93700123456", AfghanPhoneUtils.normalizeToE164("93700123456"))
        assertEquals("+93798654321", AfghanPhoneUtils.normalizeToE164("۰۷۹۸۶۵۴۳۲۱"))
    }

    @Test
    fun `afghan phone normalization rejects invalid numbers`() {
        assertNull(AfghanPhoneUtils.tryNormalizeToE164(""))
        assertNull(AfghanPhoneUtils.tryNormalizeToE164("12345"))
        assertNull(AfghanPhoneUtils.tryNormalizeToE164("0600123456")) // not 07x
        assertNull(AfghanPhoneUtils.tryNormalizeToE164("+9370012345")) // too short
        assertNull(AfghanPhoneUtils.tryNormalizeToE164("07001234567")) // too long
        assertNull(AfghanPhoneUtils.tryNormalizeToE164("user@example.com"))
    }

    @Test
    fun `pasted Afghanistan numbers and carrier hints share one parser`() {
        for (number in listOf("07 44-123-456", "+93 (0)744‑123‑456",
            "۰۰۹۳‏۷۴۴۱۲۳۴۵۶", "93744123456", "744123456")) {
            assertEquals("+93744123456", AfghanPhoneUtils.tryNormalizeToE164(number))
            assertEquals("SALAAM", AfghanPhoneUtils.operatorCode(number))
        }
        assertEquals("ROSHAN", AfghanPhoneUtils.operatorCode("0798"))
        assertEquals("SALAAM", AfghanPhoneUtils.operatorCode("93 (0) 747"))
        assertNull(AfghanPhoneUtils.operatorCode("074"))
        assertNull(AfghanPhoneUtils.operatorCode("0740"))
        assertNull(AfghanPhoneUtils.operatorCode("1234"))
        assertNull(AfghanPhoneUtils.tryNormalizeToE164("+" + " ".repeat(65) + "93744123456"))
    }

    @Test
    fun `manager identifier and password policy match served constraints`() {
        assertEquals("manager_1", AfghanPhoneUtils.tryNormalizeManagerLogin("  Manager_1 "))
        assertEquals("manager@example.com", AfghanPhoneUtils.tryNormalizeManagerLogin("Manager@EXAMPLE.com"))
        assertNull(AfghanPhoneUtils.tryNormalizeManagerLogin("manager@"))
        assertNull(AfghanPhoneUtils.tryNormalizeManagerLogin("0799876543"))
        assertFalse(validPersonalPassword("12345"))
        assertTrue(validPersonalPassword("الفبا۶"))
        assertTrue(validPersonalPassword("🔑".repeat(18)))
        assertFalse(validPersonalPassword("🔑".repeat(19)))
        assertTrue(AuthErrorTranslator.toDariMessage(IllegalStateException("authentication_rate_limit")).contains("تلاش بیش از حد"))
    }

    @Test
    fun `error translator maps supabase auth codes to clean Dari and redacts sensitive tokens`() {
        val disabledErr = IllegalStateException("phone_provider_disabled: Phone signups are disabled")
        assertTrue(AuthErrorTranslator.isSmsUnavailableError(disabledErr))
        val disabledDari = AuthErrorTranslator.toDariMessage(disabledErr)
        assertFalse(disabledDari.contains("phone_provider_disabled"))
        assertFalse(disabledDari.contains("Phone signups"))

        val loginDisabledErr = IllegalStateException("phone_provider_disabled: Phone logins are disabled")
        assertTrue(AuthErrorTranslator.isSmsUnavailableError(loginDisabledErr))
        assertEquals(disabledDari, AuthErrorTranslator.toDariMessage(loginDisabledErr))

        val invalidCreds = IllegalStateException("Invalid login credentials (invalid_credentials)")
        assertEquals(
            "شماره موبایل یا رمز عبور نادرست است.",
            AuthErrorTranslator.toDariMessage(invalidCreds)
        )

        val smsRateLimit = IllegalStateException("over_sms_send_rate_limit (429)")
        assertEquals(
            "تعداد درخواست‌ها زیاد است. لطفاً چند دقیقه بعد دوباره امتحان کنید.",
            AuthErrorTranslator.toDariMessage(smsRateLimit)
        )

        // Ensure URLs, keys, headers, tokens are never surfaced even on IllegalArgumentException / SmsUnavailable
        val leakedMessage = IllegalArgumentException(
            "Failed calling https://demo.supabase.co/auth/v1/signup apikey=sb_publishable_secret Bearer eyJhbGciOi"
        )
        val sanitized = AuthErrorTranslator.toDariMessage(leakedMessage, "خطای عمومی")
        assertEquals("خطای عمومی", sanitized)
        assertFalse(sanitized.contains("https://"))
        assertFalse(sanitized.contains("supabase.co"))
        assertFalse(sanitized.contains("sb_publishable"))
        assertFalse(sanitized.contains("eyJ"))
        assertFalse(sanitized.contains("Bearer"))

        val smsUnavailableLeak = SmsVerificationUnavailableException(
            normalizedPhoneE164 = "+93700123456",
            message = "Authorization: Bearer secret_token"
        )
        assertEquals("خطای امن", AuthErrorTranslator.toDariMessage(smsUnavailableLeak, "خطای امن"))
    }

    @Test
    fun `register uses E164 phone without synthetic email creates single wallet and prevents duplicate accounts`() = runBlocking {
        val result = repo.register(
            fullName = "کریم ناصری",
            phone = "0799887766",
            password = "StrongPass123",
            currency = Currency.USD
        )
        assertTrue(result.isSuccess)
        val outcome = result.getOrThrow()
        assertTrue(outcome is RegisterOutcome.Authenticated)
        val user = (outcome as RegisterOutcome.Authenticated).user

        assertEquals("+93799887766", user.phone)
        assertEquals("", user.email)
        assertFalse(user.email.contains("phone.arianagame.af"))
        assertEquals(UserRole.CUSTOMER, user.role)
        assertEquals(Currency.USD, user.currency)

        val wallet = dao.getWalletByUserId(user.id)
        assertNotNull(wallet)
        assertEquals(Currency.USD.code, wallet!!.currency)
        assertEquals(0L, wallet.balanceMinor)

        // Duplicate registration with +93 format of same number must fail
        val duplicate = repo.register(
            fullName = "کریم دوم",
            phone = "+93799887766",
            password = "AnotherPass123",
            currency = Currency.AFN
        )
        assertTrue(duplicate.isFailure)

        // Logout clears session and login works with both local 07... and E.164 +937...
        repo.logout()
        assertNull(prefs.preferences.first().currentUserId)

        val wrongPass = repo.login("0799887766", "WrongPass")
        assertTrue(wrongPass.isFailure)

        val wrongRole = repo.login("0799887766", "StrongPass123", UserRole.ADMIN)
        assertTrue(wrongRole.isFailure)
        assertNull(prefs.preferences.first().currentUserId)

        val loginLocal = repo.login("0799887766", "StrongPass123")
        assertTrue(loginLocal.isSuccess)
        assertEquals(user.id, loginLocal.getOrThrow().id)
        assertEquals(user.id, prefs.preferences.first().currentUserId)

        repo.logout()
        val loginE164 = repo.login("+93799887766", "StrongPass123")
        assertTrue(loginE164.isSuccess)
        assertEquals(user.id, loginE164.getOrThrow().id)
    }

    @Test
    fun `sandbox assistance and recovery do not claim a real submission`() = runBlocking {
        val assistance = repo.requestAccountAssistance(
            phoneInput = "۰۷۸۸۱۱۱۲۲۲",
            fullName = "زهرا محمدی",
            currency = Currency.TOMAN,
            requestType = "account_provisioning",
            notes = "نیاز به فعال‌سازی بدون پیامک"
        )
        assertTrue(assistance.isFailure)
        assertTrue(assistance.exceptionOrNull()?.message?.contains("درخواست واقعی ثبت نمی‌شود") == true)

        val invalidAssistance = repo.requestAccountAssistance(
            phoneInput = "123",
            fullName = "زهرا",
            currency = Currency.AFN,
            requestType = "account_provisioning",
            notes = ""
        )
        assertTrue(invalidAssistance.isFailure)

        val recovery = repo.recoverAccount("0788111222")
        assertTrue(recovery.isFailure)
        assertTrue(recovery.exceptionOrNull()?.message?.contains("درخواست واقعی ثبت نمی‌شود") == true)
    }
}
