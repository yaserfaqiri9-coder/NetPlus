package com.example
import com.example.domain.model.accountMobile
import org.junit.Assert.*
import org.junit.Test
class AccountCountryTest {
 @Test fun loginAndRegistrationAgree(){
    assertEquals("+93700000055", accountMobile("۰۷۰۰۰۰۰۰۵۵","AF"))
    assertEquals("+989120000055", accountMobile("09120000055","IR"))
    assertEquals("+989120000055", accountMobile("00989120000055"))
    assertNull(accountMobile("+989120000055","AF"))
    assertNull(accountMobile("+93000000000","AF"))
    assertNull(accountMobile("123","TR"))
 }
}
