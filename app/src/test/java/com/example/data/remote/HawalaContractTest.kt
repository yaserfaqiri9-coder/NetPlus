package com.example.data.remote
import org.junit.Assert.*
import org.junit.Test

class HawalaContractTest {
    @Test fun moneyRejectsZeroExponentsPrecisionAndLocaleDigits() {
        listOf("0","0.00","-1","1e3","1.234","۱۲","1000000000000").forEach { assertFalse(it,HawalaRemote.validAmount(it)) }
        listOf("1","0.01","123.45","999999999999.99").forEach { assertTrue(it,HawalaRemote.validAmount(it)) }
    }
    @Test fun phonesUseConfiguredInternationalContactWithoutHardcodedOperator() {
        assertEquals("+93700000001",HawalaRemote.normalizedPhone("۰۷۰۰۰۰۰۰۰۱"))
        assertTrue(HawalaRemote.validPhone("+93700000001"))
        assertFalse(HawalaRemote.validPhone("javascript:alert(1)"))
    }
    @Test fun completedAndRejectedRequestsHaveNoFurtherTransitions() {
        assertTrue(HawalaRemote.nextStatuses("completed").isEmpty())
        assertTrue(HawalaRemote.nextStatuses("rejected").isEmpty())
        assertEquals(listOf("approved","rejected"),HawalaRemote.nextStatuses("pending"))
        assertEquals(listOf("completed","rejected"),HawalaRemote.nextStatuses("processing"))
    }
    @Test fun detailAndExactDecimalReportsDecodeWithoutFloatingPoint() {
        val row="""{"id":"test","sender_name":"Sender","sender_phone":"+93700000001","recipient_name":"Receiver","recipient_phone":"+93700000002","destination_country":"Country","destination_city":"City","amount":"999999999999.99","currency":"USD","receipt_id":"test","status":"pending","revision":0,"created_at":"2026-12-13T00:00:00Z"}"""
        val parsed=JahanApi.json.decodeFromString(HawalaRequest.serializer(),row)
        assertEquals("999999999999.99",parsed.amount)
    }
}
