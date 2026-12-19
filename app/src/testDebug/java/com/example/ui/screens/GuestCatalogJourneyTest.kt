package com.example.ui.screens

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.theme.ArianaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w393dp-h844dp-mdpi")
class GuestCatalogJourneyTest {
    @get:Rule val compose=createComposeRule()

    @Test fun publicOfferRequiresLoginAndCarriesOnlyTheSelectedProductId(){
        val logins=mutableListOf<String?>()
        compose.setContent {
            ArianaTheme {
                GuestStore(load={"""[
                    {"kind":"service","id":"demo-internet","title":"خدمت آزمایشی"},
                    {"kind":"product","id":"demo-offer","service_id":"demo-internet","title":"بسته آزمایشی","price_afn":12}
                ]"""},login={logins.add(it)})
            }
        }
        compose.onNodeWithText("خدمت آزمایشی").performClick()
        compose.onNodeWithText("بسته آزمایشی").performClick()
        compose.onNodeWithText("بازگشت به فروشگاه").performClick()
        compose.runOnIdle {assertEquals(emptyList<String?>(),logins)}
        compose.onNodeWithText("بسته آزمایشی").performClick()
        compose.onNodeWithText("ورود به حساب کاربری").performClick()
        compose.runOnIdle {assertEquals(listOf("demo-offer"),logins)}
    }
}

