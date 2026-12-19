package com.example

import com.example.domain.model.AfghanPhoneUtils
import org.junit.Assert.*
import org.junit.Test

class Network31Test {
    @Test fun normalizeAndDetect() {
        for ((n,c) in mapOf("700000000" to "AWCC","790000000" to "ROSHAN","780000000" to "ETISALAT",
            "770000000" to "ATOMA","744000000" to "SALAAM","728000000" to "ROSHAN","766000000" to "ATOMA")) {
            for (raw in listOf("0$n","0093 $n","+93 $n","93$n",n)) {
                assertEquals("+93$n",AfghanPhoneUtils.tryNormalizeToE164(raw))
                assertEquals(c,AfghanPhoneUtils.operatorCode(raw))
            }
        }
        assertEquals("AWCC",AfghanPhoneUtils.operatorCode("۰۷۰ ۰۰۰ ۰۰۰۰"))
        assertEquals("ETISALAT",AfghanPhoneUtils.operatorCode("+٩٣٧٨٠٠٠٠٠٠٠"))
        assertNull(AfghanPhoneUtils.tryNormalizeToE164("079"))
        assertNull(AfghanPhoneUtils.operatorCode("07"))
        assertNull(AfghanPhoneUtils.operatorCode("0712000000"))
    }
}
