package com.example

import com.example.domain.model.Currency
import com.example.domain.model.GameService
import com.example.domain.model.ProductPackage
import com.example.domain.model.ServiceType
import com.example.ui.components.isAvailableForPurchase
import com.example.ui.components.isVisibleInCatalog
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class NetPlusCatalogPreviewTest {
    private val game = GameService(
        "game", "category", "Service", "", "", "", "", ServiceType.GAME_TOPUP,
        true, false, true
    )
    private val sample = ProductPackage(
        id = "draft", gameId = "game", providerId = null, title = "Preview", subtitle = "",
        tabGroup = "PACKAGES", amountLabel = "", validityLabel = null, description = "",
        priceAfn = 59, priceUsdMinor = 0, priceToman = 0, isActive = false, sortOrder = 0,
        catalogVisible = true
    )

    @Test
    fun aProposedPositivePriceNeverEnablesCheckout() {
        assertTrue(sample.isVisibleInCatalog())
        assertFalse(sample.isAvailableForPurchase(Currency.AFN, game, emptySet()))
        assertFalse(sample.copy(catalogVisible = false).isVisibleInCatalog())
    }

    @Test
    fun visiblePackageNeedsSalePermissionAnActiveServiceAndAPriceInTheAccountCurrency() {
        val hidden = sample.copy(isActive = true, catalogVisible = false)
        assertFalse(hidden.isVisibleInCatalog())
        assertFalse(hidden.isAvailableForPurchase(Currency.AFN, game, emptySet()))
        val active = hidden.copy(catalogVisible = true)
        assertTrue(active.isVisibleInCatalog())
        assertTrue(active.isAvailableForPurchase(Currency.AFN, game, emptySet()))
        assertFalse(active.isAvailableForPurchase(Currency.USD, game, emptySet()))
        assertFalse(active.isAvailableForPurchase(Currency.AFN, game.copy(isActive = false), emptySet()))
        assertFalse(active.isAvailableForPurchase(Currency.AFN, game.copy(id = "unrelated"), emptySet()))
    }

    @Test
    fun telcoCheckoutNeedsTheApplicableActiveProviderButStillAllowsAnInternetPreview() {
        val internet = game.copy(serviceType = ServiceType.INTERNET_PACKAGE)
        val live = sample.copy(isActive = true)
        assertTrue(sample.isVisibleInCatalog())
        assertFalse(live.isAvailableForPurchase(Currency.AFN, internet, setOf("telecom")))
        assertFalse(live.copy(providerId = "telecom").isAvailableForPurchase(Currency.AFN, internet, emptySet()))
        assertTrue(live.copy(providerId = "telecom").isAvailableForPurchase(Currency.AFN, internet, setOf("telecom")))
    }
    @Test fun allocatedNetworkAtFirstUnambiguousPrefix() {
        val lookup = com.example.domain.model.AfghanPhoneUtils::operatorCode
        assertEquals("AWCC",lookup("۰۷۰"))
        assertEquals(null,lookup("۰۷۲"))
        assertEquals("AWCC",lookup("۰۷۰۱"))
        assertEquals("ROSHAN",lookup("+93728"))
        assertEquals("ATOMA",lookup("۰۰۹۳۷۶۶"))
        assertEquals("ETISALAT",lookup("0730"))
        assertEquals("SALAAM",lookup("0749"))
        assertEquals("AFGHAN_TELECOM",lookup("0750"))
        assertEquals(null,lookup("0741"))
        assertEquals(null,lookup(""))
    }
}
