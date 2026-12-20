package com.example.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.domain.model.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdminCatalogEditingTest {
    @get:Rule val compose = createComposeRule()

    @Test fun guided_editor_keeps_persian_prices_and_catalog_preview_independent_of_sales() {
        val game = GameService("game_demo", "games", "نمونه", "", "", "pubg", "",
            ServiceType.GAME_TOPUP, true, true, true)
        val draft = ProductPackage("", game.id, null, "بسته آزمایشی", "", "PACKAGES", "60 UC", null,
            "", 0, 0, 0, false, 1, catalogVisible = false)
        var saved: ProductPackage? = null
        compose.setContent {
            MaterialTheme {
                CatalogProductEditor(draft, listOf(game), emptyList(), true, {}, { saved = it }, guided = true)
            }
        }
        val next = compose.onNodeWithTag("catalog_editor_save")
        next.performClick()
        compose.onNodeWithTag("catalog_price_usd").performScrollTo().performTextReplacement("۱٫۲۳۴")
        next.assertIsNotEnabled()
        compose.onNodeWithTag("catalog_price_usd").performTextReplacement("۱٫۲۳")
        next.performClick()
        compose.onNodeWithTag("catalog_product_visible").performScrollTo().performClick()
        compose.onNodeWithTag("catalog_product_active").assertIsOff()
        compose.runOnIdle { assertNull(saved) }
        next.performClick()
        compose.runOnIdle { assertEquals(draft.copy(priceUsdMinor = 123, catalogVisible = true), saved) }
    }

    @Test fun legacy_sms_and_voice_preserve_and_change_operator_without_enabling_sales() {
        val games = listOf("svc_jn_sms","svc_jn_voice").map {
            GameService(it,"cat",it,"","","","",ServiceType.DIGITAL_SERVICE,false,false,true)
        }
        val providers=listOf(TelecomProvider("a","ROSHAN","Roshan","روشن",0x112233,true),
            TelecomProvider("b","AWCC","AWCC","بیسیم",0x112233,true))
        val draft=ProductPackage("existing",games[0].id,"a","پیامک","","PACKAGES","10","روزانه","",0,0,0,false,1)
        var saved:ProductPackage?=null
        compose.setContent { MaterialTheme { CatalogProductEditor(draft,games,providers,true,{},{saved=it}) } }
        val save=compose.onNodeWithTag("catalog_editor_save")
        save.performClick()
        compose.runOnIdle { assertEquals("a",saved?.providerId) }
        compose.onNodeWithTag("catalog_product_service").performScrollTo().performClick()
        compose.onNodeWithTag("catalog_product_service_option_svc_jn_voice").performClick()
        compose.onNodeWithTag("catalog_product_provider").performScrollTo().performClick()
        compose.onNodeWithTag("catalog_product_provider_option_b").performClick()
        save.assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals("svc_jn_voice",saved?.gameId)
            assertEquals("b",saved?.providerId)
            assertFalse(requireNotNull(saved).isActive)
        }
    }

    @Test fun internet_draft_saves_operator_validity_and_exact_prices_with_explicit_activation() {
        val net = GameService("internet", "cat_internet", "بسته اینترنت", "", "", "",
            "", ServiceType.INTERNET_PACKAGE, false, false, true)
        val provider = TelecomProvider("network", "ROSHAN", "Roshan", "روشن", 0x112233, true)
        val draft = ProductPackage("draft", "internet", null, "پیش‌نویس", "", "PACKAGES",
            "", null, "", 0, 0, 0, false, 1)
        var saved: ProductPackage? = null
        compose.setContent {
            MaterialTheme { CatalogProductEditor(draft, listOf(net), listOf(provider), true, {}, { saved = it }) }
        }
        compose.onNodeWithTag("catalog_product_active").performScrollTo().performClick()
        compose.onNodeWithTag("catalog_editor_save").assertIsNotEnabled()
        compose.onNodeWithTag("catalog_product_provider").performScrollTo().performClick()
        compose.onNodeWithTag("catalog_product_provider_option_network").performClick()
        compose.onNodeWithTag("catalog_product_amount").performScrollTo().performTextInput("۵ گیگابایت")
        compose.onNodeWithTag("catalog_product_validity").performScrollTo().performTextInput("۳۰ روز")
        compose.onNodeWithTag("catalog_price_afn").performScrollTo().performTextReplacement("۲۵۰")
        compose.onNodeWithTag("catalog_price_usd").performScrollTo().performTextReplacement("۴٫۲۵")
        compose.onNodeWithTag("catalog_price_toman").performScrollTo().performTextReplacement("۱۰۰٬۰۰۰")
        compose.onNodeWithTag("catalog_editor_save").performClick()
        compose.runOnIdle {
            assertEquals(draft.copy(
                providerId = provider.id, amountLabel = "۵ گیگابایت", validityLabel = "۳۰ روز",
                priceAfn = 250, priceUsdMinor = 425, priceToman = 100_000, isActive = true
            ), saved)
        }
    }

    @Test fun manager_can_publish_preview_and_choose_its_art_without_opening_sale() {
        val game = GameService("game_pubg", "games", "PUBG Mobile", "", "", "pubg", "",
            ServiceType.GAME_TOPUP, true, true, true)
        val draft = ProductPackage("draft_pubg_uc", game.id, null, "۶۰ UC", "", "PACKAGES",
            "60 UC", null, "پیشنهادی", 63, 95, 58_000, false, 1)
        var saved: ProductPackage? = null
        compose.setContent {
            MaterialTheme { CatalogProductEditor(draft, listOf(game), emptyList(), true, {}, { saved = it }) }
        }
        compose.onNodeWithTag("catalog_product_id_rule").performScrollTo().performClick()
        compose.onNodeWithTag("catalog_product_id_rule_option_false").performClick()
        compose.onNodeWithTag("catalog_product_image").assertDoesNotExist()
        compose.onNodeWithText("تصویر و ترتیب نمایش").performScrollTo().performClick()
        compose.onNodeWithTag("catalog_product_image").performScrollTo().performClick()
        compose.onNodeWithTag("catalog_product_image_option_np_pubg").performClick()
        compose.onNodeWithTag("catalog_product_visible").performScrollTo().performClick()
        compose.onNodeWithTag("catalog_editor_save").performClick()
        compose.runOnIdle {
            assertEquals(draft.copy(catalogVisible = true, imageKey = "np_pubg", requiresPlayerId = false), saved)
        }
    }

    @Test fun editing_a_service_updates_display_text_without_changing_dispatch_type() {
        val category = ServiceCategory("game_cat", "games", "بازی‌ها", CategoryType.GAMES, 1, true)
        val original = GameService("cod", category.id, "کالاف دیوتی", "", "", "cod", "",
            ServiceType.GAME_TOPUP, true, true, true)
        var changed: GameService? = null
        compose.setContent {
            MaterialTheme { CatalogServiceEditor(original, listOf(category), true, {}, { changed = it }) }
        }
        compose.onNodeWithTag("catalog_service_id_rule").performScrollTo().performClick()
        compose.onNodeWithTag("catalog_service_name").performScrollTo().performTextReplacement("کالاف دیوتی موبایل")
        compose.onNodeWithTag("catalog_editor_save").performClick()
        compose.runOnIdle {
            assertEquals(original.copy(name = "کالاف دیوتی موبایل", requiresPlayerId = false), changed)
        }
    }

    @Test fun manager_can_create_a_service_from_the_catalog_editor() {
        val category = ServiceCategory("misc", "misc", "خدمات دیجیتال", CategoryType.OTHER, 1, true)
        val draft = GameService("", "", "", "", "", "", "", ServiceType.GAME_TOPUP, true, false, false)
        var changed: GameService? = null
        compose.setContent {
            MaterialTheme { CatalogServiceEditor(draft, listOf(category), true, {}, { changed = it }) }
        }
        compose.onNodeWithTag("catalog_editor_save").assertIsNotEnabled()
        compose.onNodeWithTag("catalog_service_name").performScrollTo().performTextInput("کارت هدیه")
        compose.onNodeWithTag("catalog_service_kind").performScrollTo().performClick()
        compose.onNodeWithTag("catalog_service_kind_option_DIGITAL_SERVICE").performClick()
        compose.onNodeWithTag("catalog_service_category").performScrollTo().performClick()
        compose.onNodeWithTag("catalog_service_category_option_misc").performClick()
        compose.onNodeWithTag("catalog_editor_save").performClick()
        compose.runOnIdle {
            assertEquals("کارت هدیه", changed?.name)
            assertEquals("other_service", changed?.serviceType?.dbValue)
            assertEquals(category.id, changed?.categoryId)
            assertFalse(changed?.isActive ?: true)
        }
    }

    @Test fun manager_can_create_operator_with_unique_style_code_and_keeps_it_off_by_default() {
        val draft = TelecomProvider("", "", "", "", 0xFF1769CD, false)
        var changed: TelecomProvider? = null
        compose.setContent {
            MaterialTheme { CatalogProviderEditor(draft, true, {}, { changed = it }) }
        }
        compose.onNodeWithTag("catalog_provider_name").performTextInput("شبکهٔ نمونه")
        compose.onNodeWithTag("catalog_provider_english").performTextInput("Example")
        compose.onNodeWithTag("catalog_editor_save").assertIsNotEnabled()
        compose.onNodeWithTag("catalog_provider_code").performTextInput("example")
        compose.onNodeWithTag("catalog_editor_save").performClick()
        compose.runOnIdle {
            assertEquals("EXAMPLE", changed?.code)
            assertFalse(changed?.isActive ?: true)
        }
    }

    @Test fun an_inactive_banner_can_update_title_without_inventing_a_claim_picture_or_target() {
        val blank = Banner("", "", "", "", "", "", 1, false)
        var changed: Banner? = null
        compose.setContent {
            MaterialTheme { CatalogBannerEditor(blank, emptyList(), true, {}, { changed = it }) }
        }
        compose.onNodeWithTag("catalog_editor_save").assertIsNotEnabled()
        compose.onNodeWithTag("catalog_banner_title").performScrollTo().performTextInput("عنوان آزمایشی")
        compose.onNodeWithTag("catalog_editor_save").performClick()
        compose.runOnIdle { assertEquals(blank.copy(title = "عنوان آزمایشی"), changed) }
    }
}

class AdminCatalogPriceTest {
    @Test fun accepts_exact_dari_minor_units_without_rounding() {
        assertEquals(2_304_501L, adminCatalogPrice("۲۳٬۰۴۵٫۰۱", Currency.USD))
        assertEquals(Long.MAX_VALUE, adminCatalogPrice("92233720368547758.07", Currency.USD))
        assertEquals(100_000L, adminCatalogPrice("۱۰۰٬۰۰۰", Currency.TOMAN))
        assertEquals(0L, adminCatalogPrice("۰", Currency.AFN))
    }
    @Test fun rejects_invalid_grouping_negative_overflow_and_fraction_of_integer_currency() {
        assertNull(adminCatalogPrice("12,34", Currency.AFN))
        assertNull(adminCatalogPrice("4.251", Currency.USD))
        assertNull(adminCatalogPrice("-1", Currency.USD))
        assertNull(adminCatalogPrice("92233720368547758.08", Currency.USD))
        assertNull(adminCatalogPrice("100.01", Currency.TOMAN))
    }
}

class CatalogMediaKeyTest {
    @Test fun artwork_urls_only_resolve_immutable_catalog_keys_on_configured_origin() {
        val base = "https://example.supabase.co/"
        val key = "np_media_0123456789abcdef0123456789abcdef"
        assertEquals("https://example.supabase.co/storage/v1/object/public/catalog-media/$key.jpg",
            com.example.data.remote.catalogArtworkUrl(key, base))
        assertNull(com.example.data.remote.catalogArtworkUrl("https://another.example/image.jpg", base))
        assertNull(com.example.data.remote.catalogArtworkUrl("../receipt.jpg", base))
        assertNull(com.example.data.remote.catalogArtworkUrl(key, "http://example.supabase.co"))
    }
}
