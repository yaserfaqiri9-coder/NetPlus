package com.example.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.domain.model.*
import com.example.ui.ArianaAppUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StorefrontPreviewJourneyTest {
    @get:Rule val compose = createComposeRule()

    @Test fun visibleDraftFromProductionShapeRendersArtworkPriceAndDisabledPurchase() {
        val game = GameService("game_pubg", "cat_games", "PUBG Mobile", "", "", "pubg", "",
            ServiceType.GAME_TOPUP, true, true, true)
        val items = (1..29).map { index ->
            val id = "fixture_uc_$index"
            ProductPackage(id, game.id, null, "پیش‌نمایش بسته $index", "", "PACKAGES", "${index * 60} UC",
                "هفت روز", "مشخصات آزمایشی بسته $index", 63L + index, 95, 58_000,
                isActive = false, sortOrder = index, catalogVisible = true, imageKey = "np_$id")
        }
        var checkoutCalls = 0
        compose.setContent {
            MaterialTheme {
                SearchScreen(ArianaAppUiState(games = listOf(game), products = items),
                    {}, {}, {}, {}, { checkoutCalls++ })
            }
        }
        val catalogue = compose.onNodeWithTag("storefront_catalog_list")
        for (index in listOf(1, 14, 29)) {
            val tag = "buy_package_fixture_uc_$index"
            catalogue.performScrollToNode(hasTestTag(tag))
            compose.onNodeWithTag(tag).assertIsDisplayed().assertIsNotEnabled()
            compose.onNodeWithText("پیش‌نمایش بسته $index").assertIsDisplayed()
        }
        compose.onNodeWithTag("catalog_package_details_fixture_uc_29").performClick()
        compose.onNodeWithText("مشخصات آزمایشی بسته 29").assertIsDisplayed()
        compose.onNode(hasText("قیمت پیشنهادی:", substring = true) and hasAnyAncestor(hasTestTag("catalog_package_dialog_fixture_uc_29"))).assertExists()
        compose.runOnIdle { assertEquals(0, checkoutCalls) }
    }
}
