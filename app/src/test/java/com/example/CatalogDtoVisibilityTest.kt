package com.example

import com.example.data.remote.SupabaseProductDto
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogDtoVisibilityTest {
    private val codec = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    @Test fun serializedPreviewIsIndependentFromSaleAndKeepsTheImage() {
        val result = codec.decodeFromString<SupabaseProductDto>(
            """{"id":"draft_pubg_uc","game_id":"game_pubg","title":"60 UC","price_afn":63,"is_active":false,"catalog_visible":true,"image_key":"np_draft_pubg_uc"}"""
        )
        assertTrue(result.catalogVisible)
        assertFalse(result.isActive)
        assertEquals(63L, result.priceAfn)
        assertEquals("np_draft_pubg_uc", result.imageKey)
        val updated = codec.parseToJsonElement(codec.encodeToString(result.copy(catalogVisible = false, imageKey = "np_pubg"))).jsonObject
        assertFalse(updated.getValue("catalog_visible").jsonPrimitive.boolean)
        assertFalse(updated.getValue("is_active").jsonPrimitive.boolean)
        assertEquals("np_pubg", updated.getValue("image_key").jsonPrimitive.content)
    }

    @Test fun oldServerRecordsRetainSafeDefaults() {
        val result = codec.decodeFromString<SupabaseProductDto>(
            """{"id":"older","game_id":"game_pubg","title":"Old draft","is_active":false}"""
        )
        assertFalse(result.catalogVisible)
        assertFalse(result.isActive)
        assertEquals("", result.imageKey)
    }
}
