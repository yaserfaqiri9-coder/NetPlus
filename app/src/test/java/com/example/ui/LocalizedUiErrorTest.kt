package com.example.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalizedUiErrorTest {
    @Test fun sdk_diagnostics_are_not_rendered_even_when_wrapped_in_a_localized_error() {
        val fallback = "عملیات انجام نشد."
        assertEquals(fallback, localizedUiError(RuntimeException("Headers: Authorization: Bearer test-fixture"), fallback))
        assertEquals(fallback, localizedUiError(IllegalStateException("خطا: Headers: Authorization Bearer test-fixture"), fallback))
        assertEquals(fallback, localizedUiError(IllegalStateException("خطا\nاطلاعات داخلی"), fallback))
    }

    @Test fun localized_validation_is_preserved_without_network_details() {
        val expected = "موجودی حساب به USD کافی نیست."
        assertEquals(expected, localizedUiError(IllegalArgumentException(expected)))
    }
}
