package com.example.ui.screens

import com.example.data.repository.CatalogEntry
import com.example.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class HomeServicesTest {
    private val category = ServiceCategory("digital", "digital", "خدمات", CategoryType.OTHER, 0, true)
    private fun entry(i: Int) = CatalogEntry(
        game = GameService("g$i", category.id, "خدمت $i", "", "", "", "",
            ServiceType.DIGITAL_SERVICE, false, i < 2, true, homeOrder = i),
        category = category
    )

    @Test fun onlyTwoPopularStillShowsElevenServicesAndOneHawalaShortcut() {
        val games = homeServices((10 downTo 0).map(::entry))
        assertEquals(2, games.count { it.isPopular })
        assertEquals((0..10).map { "g$it" }, games.map { it.id })
        val cards = games.serviceTiles {}
        assertEquals(12, cards.size)
        assertEquals(1, cards.count { it.title == "حواله" })
        assertFalse(games.any { it.deliveryVerified })
    }

    @Test fun countryVariantsStayInPickersEvenIfPopular() {
        val af = entry(1)
        val markets = listOf("internet", "voice", "sms").flatMap { kind ->
            listOf("98","90","92","992").map { code ->
                af.copy(game = af.game!!.copy(id="svc_jn_market_${code}_$kind", marketKind=kind, dialPrefix="+$code"))
            }
        }
        assertEquals(listOf(af.game), homeServices(markets + af))
        assertEquals(2, (markets + af).mapNotNull { it.game }.serviceTiles {}.size)
        for (row in markets) {
            val game = checkNotNull(row.game)
            assertFalse(game.acceptsNetwork("af_network"))
            for (code in listOf("98","90","92","992")) {
                val network = "prov_jn_country_${code}_test"
                assertEquals(game.dialPrefix == "+$code", game.acceptsNetwork(network))
                assertFalse(af.game!!.acceptsNetwork(network))
            }
        }
        assertTrue(af.game!!.acceptsNetwork("af_network"))
    }

    @Test fun inactiveOrRepeatedEntriesNeverProduceExtraCards() {
        val active = entry(3)
        val hidden = entry(4).copy(category = category.copy(isActive = false))
        val inactive = entry(5).let { it.copy(game = it.game!!.copy(isActive = false)) }
        assertEquals(listOf("g3"), homeServices(listOf(hidden, inactive, active, active, CatalogEntry())).map { it.id })
    }
}
