package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ArianaDatabase
import com.example.data.local.CategoryEntity
import com.example.data.local.DemoSeedData
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ArianaCommercialCacheTest {
    @Test
    fun authoritativeCatalogReplacesDemoAndDeletedRowsWithoutTouchingOrdersOrBalances() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ArianaDatabase::class.java).allowMainThreadQueries().build()
        try {
            val dao = db.arianaDao()
            DemoSeedData.seedIfEmpty(dao)
            val userId = "user_ali_ahmad"
            val existing = dao.placeOrderAtomically(userId, "pkg_pubg_300", "5192847301", "fixture", "catalog-cache-proof")
            val originalBalance = dao.getWalletByUserId(userId)?.balanceMinor
            val onlyServerCategory = CategoryEntity("live-only", "live", "Live", "games", 1, true)

            dao.replaceCatalog(listOf(onlyServerCategory), emptyList(), emptyList(), emptyList(), emptyList())
            assertEquals(listOf(onlyServerCategory), dao.observeCategories().first())
            assertTrue(dao.observeProducts().first().isEmpty())
            assertTrue(dao.observeBanners().first().isEmpty())
            assertTrue(dao.observeGames().first().isEmpty())
            assertTrue(dao.observeProviders().first().isEmpty())
            assertEquals(existing.id, dao.getOrderById(existing.id)?.id)
            assertEquals(originalBalance, dao.getWalletByUserId(userId)?.balanceMinor)

            dao.replaceCatalog(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
            assertTrue(dao.observeCategories().first().isEmpty())
        } finally {
            db.close()
        }
    }
}
