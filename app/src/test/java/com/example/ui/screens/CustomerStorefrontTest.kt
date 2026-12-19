package com.example.ui.screens

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.domain.model.*
import com.example.ui.ArianaAppUiState
import com.example.ui.AuthUiState
import com.example.ui.navigation.*
import com.example.ui.theme.ArianaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-mdpi")
class CustomerStorefrontTest {
    @get:Rule val compose = createComposeRule()
    private val user = UserProfile("fixture", "مشتری آزمایشی", "", "", UserRole.CUSTOMER, Currency.AFN, true, createdAtEpochMs = 0)
    private val game = GameService("fixture-game", "games", "خدمت آزمایشی", "", "", "pubg", "", ServiceType.GAME_TOPUP, true, true, true)
    private val state = ArianaAppUiState(
        authState = AuthUiState.Authenticated(user),
        wallet = Wallet("wallet", user.id, Currency.AFN, 123, 0),
        games = listOf(game, game.copy(id = "inactive", name = "خدمت غیرفعال", isActive = false))
    )

    @Test fun fifteenTilesRemainReachableAndMarketsValidateDigits(){
        val games=(1..15).map{game.copy(id="service$it",name="خدمت شماره $it",homeOrder=it)}
        compose.setContent{ArianaTheme{LiveHome(state.copy(games=games),user){}}}
        compose.onNodeWithText("خدمت شماره 15").performScrollTo().assertIsDisplayed()
        assertEquals("+998901234567",marketPhone("۹۰۱۲۳۴۵۶۷","+998",9))
        assertEquals(null,marketPhone("+971901234567","+998",9))
    }

    @Test fun noActiveAdsShowsNovatechPosters() {
        assertEquals(3, novaCards.size)
        compose.setContent { ArianaTheme { LiveHome(state.copy(banners = emptyList()), user) {} } }
        compose.onNodeWithContentDescription(novaCards.first().title).assertIsDisplayed().assertHasClickAction()
        compose.mainClock.advanceTimeBy(7200)
        compose.onNodeWithContentDescription(novaCards[1].title).assertIsDisplayed()
    }

    @Test fun promotionsAreOrderedLimitedAndOpenTheirService() {
        val ads = (7 downTo 1).map { Banner("ad$it", "بنر $it", "", "", "np_pubg", game.id, it, it != 1) }
        assertEquals(listOf(2, 3, 4, 5, 6), homeBanners(ads).map { it.sortOrder })
        val regular = game.copy(id = "regular", name = "خدمت عادی", isPopular = false)
        val hidden = game.copy(id = "hidden", name = "خدمت پنهان", isActive = false)
        var route: Any? = null
        compose.setContent { ArianaTheme { LiveHome(state.copy(banners = ads, games = listOf(game, regular, hidden)), user) { route = it } } }
        compose.onNodeWithText(hidden.name).assertDoesNotExist()
        compose.onNodeWithText(regular.name).assertExists().performClick()
        compose.runOnIdle { assertEquals(RouteGameDetails(regular.id), route) }
        compose.mainClock.advanceTimeBy(7200)
        compose.onNodeWithText("بنر 3").assertIsDisplayed()
        compose.onNodeWithContentDescription("توقف بنرها").performClick()
        compose.mainClock.advanceTimeBy(7200)
        compose.onNodeWithText("بنر 3").assertIsDisplayed()
        compose.onNodeWithContentDescription("پخش بنرها").performClick()
        compose.mainClock.advanceTimeBy(7200)
        compose.onNodeWithText("بنر 4").assertIsDisplayed()
        compose.onNodeWithText("بنر 4").performClick()
        compose.runOnIdle { assertEquals(RouteGameDetails(game.id), route) }
    }

    @Test fun homeUsesOnlyActiveServicesAndKeepsWalletPrivate() {
        var route: Any? = null
        compose.setContent { ArianaTheme { LiveHome(state, user) { route = it } } }
        compose.onNodeWithText("خدمت غیرفعال").assertDoesNotExist()
        compose.onNodeWithContentDescription("جهان نت", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("customer_balance").assertTextContains("123", substring = true)
        compose.onNodeWithContentDescription("پنهان کردن موجودی").performClick()
        compose.onNodeWithTag("customer_balance").assertTextEquals("••••••")
        compose.onNodeWithTag("customer_add_balance").performClick()
        compose.runOnIdle { assertEquals(RouteAddBalance, route) }
        compose.onNodeWithText(game.name).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(RouteGameDetails(game.id), route) }
    }

    @Test fun offlineHomePreventsChargeAndStillOpensServices() {
        var route: Any? = null
        compose.setContent { ArianaTheme { LiveHome(state.copy(isOnline = false), user) { route = it } } }
        compose.onNodeWithTag("customer_add_balance").assertIsNotEnabled()
        compose.onNodeWithText("مشاهده همه").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(RouteFinance, route) }
        compose.onNodeWithText("همهٔ خدمات").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(RouteServices, route) }
    }

    @Test fun packageBrowsingDoesNotRequireARecipientOrSubmitAnything() {
        var submitted = 0
        compose.setContent { ArianaTheme { InternetPackagesScreen(state, {}, { submitted++ }) } }
        compose.onNodeWithTag("internet_show_packages").performScrollTo().performClick()
        compose.onNodeWithText("بسته‌ای یافت نشد").assertExists()
        compose.onNodeWithTag("internet_phone").assertExists()
        compose.onNodeWithTag("back_button").performClick()
        compose.onNodeWithTag("internet_show_packages").assertExists()
        compose.runOnIdle { assertEquals(0, submitted) }
    }
}
