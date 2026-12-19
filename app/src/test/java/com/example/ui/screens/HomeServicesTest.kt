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

    @Test fun inactiveOrRepeatedEntriesNeverProduceExtraCards() {
        val active = entry(3)
        val hidden = entry(4).copy(category = category.copy(isActive = false))
        val inactive = entry(5).let { it.copy(game = it.game!!.copy(isActive = false)) }
        assertEquals(listOf("g3"), homeServices(listOf(hidden, inactive, active, active, CatalogEntry())).map { it.id })
    }
}
