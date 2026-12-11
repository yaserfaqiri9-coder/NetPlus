package com.example.data.remote

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class AdminTotpRotationTest {
    private class FakeAuth : AdminTotpGateway {
        val entries = mutableListOf(RotationFactor("previous", "old", true))
        val removed = mutableListOf<String>()
        var sessionVerified = true

        override suspend fun factors(): List<RotationFactor> {
            check(sessionVerified)
            return entries.toList()
        }

        override suspend fun enroll(): PendingRotationFactor {
            check(sessionVerified)
            entries.add(RotationFactor("pending", "new", false))
            return PendingRotationFactor("pending", "NOT-A-REAL-SETUP-KEY")
        }

        override suspend fun verify(id: String, code: String) {
            check(sessionVerified && code == "123456")
            val selected = entries.first { it.id == id }
            entries[entries.indexOf(selected)] = selected.copy(verified = true)
        }

        override suspend fun unenroll(id: String) {
            check(sessionVerified)
            removed.add(id)
            entries.removeAll { it.id == id }
        }
    }

    @Test
    fun cancelOnlyRemovesUnconfirmedReplacement() = runBlocking {
        val auth = FakeAuth()
        val rotation = AdminTotpRotation(auth)
        val pending = rotation.start("previous")
        rotation.abandon("previous", pending.id)
        assertEquals(listOf("pending"), auth.removed)
        assertEquals(listOf("previous"), rotation.verifiedFactors().map { it.id })
    }

    @Test
    fun wrongCodeAndAssuranceLossLeaveOldFactorInPlace() = runBlocking {
        val auth = FakeAuth()
        val rotation = AdminTotpRotation(auth)
        val pending = rotation.start("previous")
        assertThrows(IllegalStateException::class.java) {
            runBlocking { rotation.verifyReplacement("previous", pending.id, "000000") }
        }
        auth.sessionVerified = false
        assertThrows(IllegalStateException::class.java) {
            runBlocking { rotation.verifiedFactors() }
        }
        assertTrue(auth.removed.isEmpty())
        assertTrue(auth.entries.first { it.id == "previous" }.verified)
    }

    @Test
    fun verifiedReplacementRemainsUsableAndRetirementIsSafeToRetry() = runBlocking {
        val auth = FakeAuth()
        val rotation = AdminTotpRotation(auth)
        val pending = rotation.start("previous")
        val proof = rotation.verifyReplacement("previous", pending.id, "123456")
        assertEquals(listOf("previous", "pending"), rotation.verifiedFactors().map { it.id })
        rotation.abandon("previous", pending.id) // Covers lost verification response.
        assertTrue(auth.removed.isEmpty())
        rotation.retirePrevious(proof)
        rotation.retirePrevious(proof)
        assertEquals(listOf("previous"), auth.removed)
        assertEquals(listOf("pending"), rotation.verifiedFactors().map { it.id })
    }

    @Test
    fun refuseRetirementWhenReplacementDisappears() = runBlocking {
        val auth = FakeAuth()
        val rotation = AdminTotpRotation(auth)
        val pending = rotation.start("previous")
        val proof = rotation.verifyReplacement("previous", pending.id, "123456")
        auth.entries.removeAll { it.id == "pending" }
        assertThrows(IllegalStateException::class.java) {
            runBlocking { rotation.retirePrevious(proof) }
        }
        assertTrue(auth.removed.isEmpty())
        assertEquals(listOf("previous"), rotation.verifiedFactors().map { it.id })
    }
}
