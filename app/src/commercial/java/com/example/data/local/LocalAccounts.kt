package com.example.data.local

import com.example.domain.model.UserRole

/** Missing API configuration cannot enable fictional accounts or money in a shipped APK. */
@Suppress("UNUSED_PARAMETER")
internal object LocalAccounts {
    private fun unavailable(): Nothing = error("اتصال امن به سرویس حساب الزامی است.")
    suspend fun seedIfEmpty(dao: ArianaDao): Unit = unavailable()
    fun hashPassword(password: String): String = unavailable()
    fun accountId(role: UserRole): String = unavailable()
}
