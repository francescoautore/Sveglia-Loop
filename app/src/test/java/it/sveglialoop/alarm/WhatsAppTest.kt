package it.sveglialoop.alarm

import org.junit.Assert.assertEquals
import org.junit.Test

class WhatsAppTest {
    @Test
    fun normalizesNumbers() {
        assertEquals("393331234567", WhatsApp.normalize("333 123 4567"))
        assertEquals("393331234567", WhatsApp.normalize("+39 333-123-4567"))
        assertEquals("393331234567", WhatsApp.normalize("0039 3331234567"))
        assertEquals("4915112345678", WhatsApp.normalize("+49 151 12345678"))
    }
}
