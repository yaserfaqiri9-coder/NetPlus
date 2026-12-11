package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ArianaDao
import com.example.data.local.ArianaDatabase
import com.example.data.local.DemoSeedData
import com.example.data.local.UserPreferencesStore
import com.example.data.remote.JahanRemoteDataSource
import com.example.data.repository.ArianaRepository
import com.example.data.repository.NetworkMonitor
import com.example.domain.model.Currency
import com.example.domain.model.OrderStatus
import com.example.domain.model.formatCurrencyAmount
import com.example.domain.model.parseCurrencyInputToMinor
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ArianaFinancialTest {

    private lateinit var context: Context
    private lateinit var db: ArianaDatabase
    private lateinit var dao: ArianaDao

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ArianaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.arianaDao()
        runBlocking {
            DemoSeedData.seedIfEmpty(dao)
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `currency formatting never uses cents or tokens for AFN USD TOMAN`() {
        assertEquals("12,500 افغانی", formatCurrencyAmount(12500L, Currency.AFN))
        assertEquals("10 دالر", formatCurrencyAmount(1000L, Currency.USD))
        assertEquals("4.49 دالر", formatCurrencyAmount(449L, Currency.USD))
        assertEquals("265,000 تومان", formatCurrencyAmount(265000L, Currency.TOMAN))
    }

    @Test
    fun `currency input parsing produces exact minor units`() {
        assertNull(parseCurrencyInputToMinor("۱۲٫۵۰", Currency.AFN))
        assertEquals(1250L,parseCurrencyInputToMinor("۱۲٫۵۰", Currency.USD))
        assertNull(parseCurrencyInputToMinor("12,50", Currency.TOMAN))
        assertEquals(500L, parseCurrencyInputToMinor("500", Currency.AFN))
        assertEquals(449L, parseCurrencyInputToMinor("4.49", Currency.USD))
        assertEquals(1000L, parseCurrencyInputToMinor("10", Currency.USD))
        assertEquals(150000L, parseCurrencyInputToMinor("150,000", Currency.TOMAN))
        assertNull(parseCurrencyInputToMinor("0", Currency.AFN))
        assertNull(parseCurrencyInputToMinor("-20", Currency.USD))
        assertNull(parseCurrencyInputToMinor("1.234", Currency.USD))
    }

    @Test
    fun `placeOrderAtomically deducts exact balance and enforces idempotency`() = runBlocking {
        val walletBefore = dao.getWalletByUserId("user_ali_ahmad")!!
        assertEquals(12500L, walletBefore.balanceMinor)

        val idemKey = "idem_test_pubg_300"
        val order1 = dao.placeOrderAtomically(
            userId = "user_ali_ahmad",
            productId = "pkg_pubg_300", // 285 AFN
            recipientId = "5192847301",
            notes = "test",
            idempotencyKey = idemKey
        )
        // Duplicate call with same idempotencyKey must return existing order without second debit
        val order2 = dao.placeOrderAtomically(
            userId = "user_ali_ahmad",
            productId = "pkg_pubg_300",
            recipientId = "5192847301",
            notes = "test",
            idempotencyKey = idemKey
        )

        assertEquals(order1.id, order2.id)
        val walletAfter = dao.getWalletByUserId("user_ali_ahmad")!!
        assertEquals(12500L - 285L, walletAfter.balanceMinor)
    }

    @Test
    fun `placeOrderAtomically rejects insufficient balance without mutating wallet`() = runBlocking {
        // user_maryam_usd has 4500L ($45.00), pkg_pubg_1500 is 2199L ($21.99).
        // Buy 2 first -> leaves 102L ($1.02), then 3rd fails
        dao.placeOrderAtomically("user_maryam_usd", "pkg_pubg_1500", "5111222333", "", "idem_1")
        dao.placeOrderAtomically("user_maryam_usd", "pkg_pubg_1500", "5111222333", "", "idem_2")
        val remaining = dao.getWalletByUserId("user_maryam_usd")!!.balanceMinor
        assertEquals(102L, remaining)

        var threw = false
        try {
            dao.placeOrderAtomically("user_maryam_usd", "pkg_pubg_1500", "5111222333", "", "idem_3")
        } catch (_: IllegalStateException) {
            threw = true
        }
        assertTrue(threw)
        assertEquals(102L, dao.getWalletByUserId("user_maryam_usd")!!.balanceMinor)
    }

    @Test
    fun `adminUpdateOrderStatusAtomically refunds once on cancel and blocks repeat transitions`() = runBlocking {
        val order = dao.placeOrderAtomically(
            userId = "user_ali_ahmad",
            productId = "pkg_pubg_600", // 560 AFN
            recipientId = "5192847301",
            notes = "",
            idempotencyKey = "idem_cancel_test"
        )
        assertEquals(12500L - 560L, dao.getWalletByUserId("user_ali_ahmad")!!.balanceMinor)

        dao.adminUpdateOrderStatusAtomically(
            adminId = "admin_novatech",
            orderId = order.id,
            newStatus = OrderStatus.CANCELLED,
            reasonOrNote = "شناسه نادرست"
        )
        assertEquals(12500L, dao.getWalletByUserId("user_ali_ahmad")!!.balanceMinor)
        assertEquals(1, dao.countRefundsForOrder(order.id))

        // Attempt second status update on cancelled order must fail and never double-refund
        var blocked = false
        try {
            dao.adminUpdateOrderStatusAtomically(
                adminId = "admin_novatech",
                orderId = order.id,
                newStatus = OrderStatus.CANCELLED,
                reasonOrNote = "تلاش مجدد"
            )
        } catch (_: IllegalStateException) {
            blocked = true
        }
        assertTrue(blocked)
        assertEquals(12500L, dao.getWalletByUserId("user_ali_ahmad")!!.balanceMinor)
    }

    @Test
    fun `adminManualBalanceAdjustment credits and rejects negative debit`() = runBlocking {
        dao.adminManualBalanceAdjustment(
            adminId = "admin_novatech",
            targetUserId = "user_ali_ahmad",
            amountMinor = 2500L,
            isCredit = true,
            paymentReference = "CASH-KBL-101",
            notes = "واریز نقدی",
            idempotencyKey = "idem_manual_credit_1"
        )
        assertEquals(15000L, dao.getWalletByUserId("user_ali_ahmad")!!.balanceMinor)

        var blocked = false
        try {
            dao.adminManualBalanceAdjustment(
                adminId = "admin_novatech",
                targetUserId = "user_ali_ahmad",
                amountMinor = 99999L,
                isCredit = false,
                paymentReference = "DEBIT-OVER",
                notes = "بیش از موجودی",
                idempotencyKey = "idem_manual_debit_over"
            )
        } catch (_: IllegalArgumentException) {
            blocked = true
        }
        assertTrue(blocked)
        assertEquals(15000L, dao.getWalletByUserId("user_ali_ahmad")!!.balanceMinor)
    }

    @Test
    fun `offline mode blocks financial order placement in repository`() = runBlocking {
        val prefs = UserPreferencesStore(context)
        prefs.setSimulatedOffline(true)
        val repo = ArianaRepository(
            context = context,
            dao = dao,
            prefs = prefs,
            networkMonitor = NetworkMonitor(context),
            remote = JahanRemoteDataSource(null)
        )
        repo.initialize()
        val result = repo.placeOrder(
            userId = "user_ali_ahmad",
            productId = "pkg_pubg_60",
            recipientId = "5192847301",
            notes = "",
            idempotencyKey = "idem_offline_block",
            expectedCurrency = Currency.AFN,
            expectedPriceMinor = 63L
        )
        assertTrue(result.isFailure)
        prefs.setSimulatedOffline(false)
    }
}
