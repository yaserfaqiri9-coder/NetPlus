package com.example.data.repository

internal data class ManagerOrderArrival(val id: String, val createdAtEpochMs: Long, val isOpen: Boolean)

/** Foreground signal only. Never alerts on history already present in the first confirmed snapshot. */
internal class ManagerOrderArrivalTracker {
    private var managerId: String? = null
    private var confirmedThrough: Long = Long.MIN_VALUE
    private var idsAtBoundary = emptySet<String>()

    fun confirmedSnapshot(manager: String, orders: List<ManagerOrderArrival>): Int {
        val firstSnapshot = managerId != manager
        if (firstSnapshot) {
            managerId = manager
            confirmedThrough = Long.MIN_VALUE
            idsAtBoundary = emptySet()
        }
        // IDs at exactly the same server millisecond are kept separately.
        val fresh = orders.asSequence().filter {
            it.createdAtEpochMs > confirmedThrough ||
                (it.createdAtEpochMs == confirmedThrough && it.id !in idsAtBoundary)
        }.distinctBy { it.id }.toList()
        val newest = fresh.maxOfOrNull { it.createdAtEpochMs } ?: return 0
        if (newest > confirmedThrough) {
            confirmedThrough = newest
            idsAtBoundary = emptySet()
        }
        idsAtBoundary = idsAtBoundary + fresh.filter { it.createdAtEpochMs == newest }.map { it.id }
        return if (firstSnapshot) 0 else fresh.count { it.isOpen }
    }
}
