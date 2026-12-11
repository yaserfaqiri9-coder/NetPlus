package com.example.data.remote

import java.util.UUID

internal data class RotationFactor(val id: String, val label: String, val verified: Boolean)

internal class PendingRotationFactor(val id: String, val setupKey: String)

internal interface AdminTotpGateway {
    suspend fun factors(): List<RotationFactor>
    suspend fun enroll(): PendingRotationFactor
    suspend fun verify(id: String, code: String)
    suspend fun unenroll(id: String)
}

internal class SupabaseAdminTotpGateway(private val expectedUserId: String) : AdminTotpGateway {
    private fun verifiedAuth() = checkNotNull(JahanConfig.client).also {
        check(it.currentUserOrNull()?.id == expectedUserId && it.mfaActive)
    }
    override suspend fun factors(): List<RotationFactor> = verifiedAuth().factors().filter { it.factorType == "totp" }
        .map { RotationFactor(it.id, it.friendlyName ?: "رمزساز جهان نت", it.isVerified) }
    override suspend fun enroll(): PendingRotationFactor {
        val factor = verifiedAuth().enroll("رمزساز جهان نت ${UUID.randomUUID().toString().take(8)}")
        return PendingRotationFactor(factor.id, factor.secret)
    }
    override suspend fun verify(id: String, code: String) { verifiedAuth().verifyFactor(id, code); verifiedAuth() }
    override suspend fun unenroll(id: String) { verifiedAuth().unenroll(id) }
}

internal class AdminTotpRotation(private val gateway: AdminTotpGateway) {
    internal class VerifiedReplacement internal constructor(val previousId: String, val replacementId: String)

    suspend fun verifiedFactors(): List<RotationFactor> = gateway.factors().filter { it.verified }

    suspend fun start(previousId: String): PendingRotationFactor {
        check(verifiedFactors().any { it.id == previousId })
        return gateway.enroll()
    }

    suspend fun verifyReplacement(previousId: String, pendingId: String, code: String): VerifiedReplacement {
        require(previousId != pendingId && code.matches(Regex("[0-9]{6}")))
        gateway.verify(pendingId, code)
        check(verifiedFactors().any { it.id == pendingId })
        return VerifiedReplacement(previousId, pendingId)
    }

    suspend fun abandon(previousId: String, pendingId: String) {
        require(previousId != pendingId)
        val factors = gateway.factors()
        // Cancel never removes a usable factor, including a replacement whose verify
        // request succeeded on the server but whose response did not reach the device.
        if (factors.any { it.id == previousId && it.verified } &&
            factors.any { it.id == pendingId && !it.verified }) {
            gateway.unenroll(pendingId)
        }
    }

    suspend fun retirePrevious(proof: VerifiedReplacement) {
        check(proof.replacementId != proof.previousId)
        val factors = verifiedFactors()
        // Recheck against hosted Auth immediately before removing the old factor.
        check(factors.any { it.id == proof.replacementId })
        if (factors.any { it.id == proof.previousId }) gateway.unenroll(proof.previousId)
        val after = verifiedFactors()
        check(after.any { it.id == proof.replacementId } && after.none { it.id == proof.previousId })
    }
}
