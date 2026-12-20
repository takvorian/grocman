package de.tiktak.grocman.core.i18n

import java.math.BigDecimal
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * The only place where numbers, amounts and dates become text (Q-I18N-6), in the chosen language: `de` gives
 * `1.250,5 g` and `18.12.2026`.
 */
class Formats(val locale: Locale) {

    private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)

    /** A number with grouping and at most [maxFractionDigits] decimals, without trailing zeros. */
    fun number(value: BigDecimal, maxFractionDigits: Int = AMOUNT_FRACTION_DIGITS): String = numberFormat(maxFractionDigits)
        .format(value)

    fun number(value: Long): String = numberFormat(0).format(value)

    /** An amount with its unit, e.g. `1.250,5 g`; the unit is data and stays as it is. */
    fun amount(value: BigDecimal, unit: String): String = "${number(value)} $unit"

    fun date(value: LocalDate): String = dateFormatter.format(value)

    private fun numberFormat(maxFractionDigits: Int): NumberFormat = NumberFormat.getNumberInstance(locale).apply {
        isGroupingUsed = true
        minimumFractionDigits = 0
        maximumFractionDigits = maxFractionDigits
    }

    companion object {
        /** Amounts have four decimals in the database (`DECIMAL(15,4)`). */
        const val AMOUNT_FRACTION_DIGITS = 4

        fun forLanguage(languageTag: String) = Formats(Locale.forLanguageTag(languageTag))
    }
}
