package com.example.data.remote

import kotlinx.serialization.json.JsonObject

internal fun allowLegacyAdminBalanceFallback(googleEnabled: Boolean, postgrestCode: String?): Boolean =
    !googleEnabled && postgrestCode == "PGRST202"

internal fun legacyAdminBalancePayload(quoted: JsonObject): JsonObject =
    JsonObject(quoted - "p_expected_currency")

internal fun adminBalanceIntentHash(
    userId: String,
    amountMinor: Long,
    isCredit: Boolean,
    reference: String,
    notes: String,
    expectedCurrency: String
): String {
    val canonical = listOf(userId, amountMinor.toString(), isCredit.toString(), reference, notes, expectedCurrency)
        .joinToString("") { "${it.length}:$it" }
    return java.security.MessageDigest.getInstance("SHA-256")
        .digest(canonical.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
