package com.example.data.local

import com.example.domain.model.UserRole

internal object LocalAccounts {
    suspend fun seedIfEmpty(dao: ArianaDao) = DemoSeedData.seedIfEmpty(dao)
    fun hashPassword(password: String) = DemoSeedData.hashPassword(password)
    fun accountId(role: UserRole) = if (role == UserRole.ADMIN) "admin_novatech" else "user_ali_ahmad"
}
