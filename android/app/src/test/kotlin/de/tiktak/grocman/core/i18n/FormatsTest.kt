package de.tiktak.grocman.core.i18n

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

/** Q-I18N-6: numbers, amounts and dates in the chosen language, formatted in one place. */
class FormatsTest {

    private val german = Formats.forLanguage("de")
    private val english = Formats.forLanguage("en")

    @Test
    fun `Q-I18N-6 German amounts and dates`() {
        assertEquals("1.250,5 g", german.amount(BigDecimal("1250.5000"), "g"))
        assertEquals("18.12.2026", german.date(LocalDate.of(2026, 12, 18)))
        assertEquals("12.345", german.number(12_345L))
    }

    @Test
    fun `Q-I18N-6 English amounts and dates`() {
        assertEquals("1,250.5 g", english.amount(BigDecimal("1250.5"), "g"))
        assertEquals("Dec 18, 2026", english.date(LocalDate.of(2026, 12, 18)))
    }

    @Test
    fun `numbers keep at most four decimals by default`() {
        assertEquals("0,1235", german.number(BigDecimal("0.123456")))
        assertEquals("0,12", german.number(BigDecimal("0.123456"), maxFractionDigits = 2))
        assertEquals("3", german.number(BigDecimal("3.0000")))
    }
}
