package com.example

import com.example.data.repository.ManagerOrderArrival
import com.example.data.repository.ManagerOrderArrivalTracker
import org.junit.Assert.assertEquals
import org.junit.Test

class ArianaForegroundArrivalTest {
    @Test
    fun onlyNewConfirmedOrdersGenerateOneSignalPerManager() {
        val tracker = ManagerOrderArrivalTracker()
        val existing = ManagerOrderArrival("existing", 10L, true)
        val new = ManagerOrderArrival("new", 10L, true)
        val alreadyClosed = ManagerOrderArrival("closed", 11L, false)
        assertEquals(0, tracker.confirmedSnapshot("admin-a", listOf(existing)))
        assertEquals(1, tracker.confirmedSnapshot("admin-a", listOf(existing, new, new, alreadyClosed)))
        assertEquals(0, tracker.confirmedSnapshot("admin-a", listOf(existing, new, alreadyClosed)))
        assertEquals(0, tracker.confirmedSnapshot("admin-b", listOf(existing, new)))
        assertEquals(0, tracker.confirmedSnapshot("admin-b", listOf(existing, new)))
    }
}
