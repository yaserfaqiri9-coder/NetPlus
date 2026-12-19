package com.example.ui.screens

import com.example.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class CustomerDecisionPricingTest {
    @Test fun exactSaleConversion() {
        assertEquals(63L, convertSaleAmount(50,100,125))
        assertEquals(12500L, convertSaleAmount(50,100,25000))
        assertEquals(100L, convertSaleAmount(125,125,100))
        assertEquals(50L, convertSaleAmount(50,100,100))
        assertEquals(Long.MAX_VALUE, convertSaleAmount(Long.MAX_VALUE,Long.MAX_VALUE,Long.MAX_VALUE))
        assertNull(convertSaleAmount(20,0,10))
        assertNull(convertSaleAmount(20,10,0))
        assertNull(convertSaleAmount(1,500,1))
        assertNull(convertSaleAmount(Long.MAX_VALUE,1,2))
    }

    @Test fun alertsAreScopedUnreadNewAndOnceOnly() {
        val item = AppNotification("a","one","درخواست شارژ تایید شد","","wallet",false,100)
        val rows = listOf(item,item,item.copy(id="b",title="درخواست شارژ رد شد"),
            item.copy(id="c",type="order",title="سفارش #123 تکمیل شد"),
            item.copy(id="d",type="hawala_status",title="وضعیت حواله",body="درخواست حواله شما تأیید شد."),
            item.copy(id="e",isRead=true),item.copy(id="f",userId="two"),
            item.copy(id="g",createdAtEpochMs=1),item.copy(id="h",type="admin_broadcast"),
            item.copy(id="i",type="order",title="سفارش ثبت شد"))
        assertEquals(listOf("a","b","c","d"), pendingDecisions("one",rows,50,emptySet()).map { it.id })
        assertTrue(pendingDecisions("one",rows,50,setOf("a","b","c","d")).isEmpty())
    }
}
