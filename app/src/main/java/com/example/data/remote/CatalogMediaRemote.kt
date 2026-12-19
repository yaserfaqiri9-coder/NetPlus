package com.example.data.remote

import java.util.UUID

private val catalogMediaKey = Regex("np_media_[a-f0-9]{32}")

/** Only allow immutable store artwork from the app's configured Supabase origin. */
internal fun catalogArtworkUrl(key: String, baseUrl: String = JahanConfig.url): String? =
    if (catalogMediaKey.matches(key.removeSuffix(".jpg")) && baseUrl.startsWith("https://")) {
        "${baseUrl.trimEnd('/')}/storage/v1/object/public/catalog-media/${key.removeSuffix(".jpg")}.jpg"
    } else null

internal suspend fun uploadCatalogArtwork(jpeg: ByteArray): String {
    require(jpeg.size in 4..768_000 && jpeg[0] == 0xFF.toByte() && jpeg[1] == 0xD8.toByte())
    val key = "np_media_" + UUID.randomUUID().toString().replace("-", "")
    val client = checkNotNull(JahanConfig.client)
    client.upload("catalog-media", "$key.jpg", jpeg, "image/jpeg")
    return key
}
