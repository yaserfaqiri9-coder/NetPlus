package com.example.data.repository

internal data class ManagerOrderArrival(val id: String, val createdAtEpochMs: Long, val isOpen: Boolean)

/** Commit a snapshot only after all its compact pages succeed; history never triggers the first alert. */
internal class ManagerOrderArrivalTracker {
    private var managerId: String? = null
    private var confirmedThrough: Long = Long.MIN_VALUE
    private var idsAtBoundary = emptySet<String>()

    fun boundaryFor(manager: String): Long? =
        if(managerId!=manager)null else confirmedThrough.takeUnless { it==Long.MIN_VALUE } ?: 0L

    fun begin(manager: String)=Snapshot(manager)

    inner class Snapshot internal constructor(private val manager: String) {
        private val first=managerId!=manager
        private val boundary=if(first)Long.MIN_VALUE else confirmedThrough
        private val known=if(first)emptySet() else idsAtBoundary
        private var newest=Long.MIN_VALUE
        private var atNewest=mutableSetOf<String>()
        private var count=0
        fun add(orders: List<ManagerOrderArrival>) {
            for(order in orders) {
                if(order.createdAtEpochMs>boundary || order.createdAtEpochMs==boundary&&order.id !in known) {
                    if(order.isOpen)count++
                }
                if(order.createdAtEpochMs>newest) {newest=order.createdAtEpochMs;atNewest=mutableSetOf()}
                if(order.createdAtEpochMs==newest)atNewest.add(order.id)
            }
        }
        fun finish(): Int {
            managerId=manager
            if(first){confirmedThrough=Long.MIN_VALUE;idsAtBoundary=emptySet()}
            if(newest!=Long.MIN_VALUE) {
                if(newest>confirmedThrough){confirmedThrough=newest;idsAtBoundary=atNewest}
                else if(newest==confirmedThrough)idsAtBoundary=idsAtBoundary+atNewest
            }
            return if(first)0 else count
        }
    }
    fun confirmedSnapshot(manager: String, orders: List<ManagerOrderArrival>): Int =
        begin(manager).also { it.add(orders.distinctBy { row->row.id }) }.finish()
}
