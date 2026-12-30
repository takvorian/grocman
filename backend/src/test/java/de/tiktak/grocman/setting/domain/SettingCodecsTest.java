package de.tiktak.grocman.setting.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import de.tiktak.grocman.common.error.ErrorCodes;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Currency;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** FM-SET: every value type checks its JSON type and its rules, and stores a canonical string; Q-NF-5 zone/currency. */
class SettingCodecsTest {

    private static final Object WRONG_TYPES_SAMPLE = new Object();

    @Test
    void text_acceptsStorableTextUpToItsLength() {
        SettingCodec<String> text = SettingCodecs.text(5);

        assertThat(text.type()).isEqualTo(SettingType.TEXT);
        assertThat(text.canonicalize("äöü ß")).isEqualTo("äöü ß");
        assertThat(text.canonicalize("")).isEmpty();
        assertThat(text.parse("abc")).isEqualTo("abc");
        assertThat(text.format("abc")).isEqualTo("abc");
        assertThat(text.toApi("abc")).isEqualTo("abc");
        assertInvalid(text, "toolong", ErrorCodes.FIELD_TEXT_TOO_LONG, 5);
        assertInvalid(text, "a\u0000b", ErrorCodes.FIELD_TEXT_NOT_STORABLE);
        assertInvalid(text, "\uD800", ErrorCodes.FIELD_TEXT_NOT_STORABLE);
        assertInvalid(text, BigInteger.ONE, ErrorCodes.FIELD_INVALID);
        assertInvalid(text, Boolean.TRUE, ErrorCodes.FIELD_INVALID);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, SettingCodecs.TEXT_MAX_LENGTH + 1})
    void text_lengthMustFitTheColumn(int maxLength) {
        assertThatThrownBy(() -> SettingCodecs.text(maxLength)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void textWithACanonicalForm_isStoredInIt() {
        SettingCodec<String> lower = SettingCodecs.canonicalText(5, text -> text.contains(" ") ? Optional.empty()
                : Optional.of(text.toLowerCase(Locale.ROOT)), ErrorCodes.FIELD_EMAIL);

        assertThat(lower.canonicalize(" ABC ")).isEqualTo("abc");
        assertThat(lower.parse("ABC")).isEqualTo("abc");
        assertInvalid(lower, "a b", ErrorCodes.FIELD_EMAIL);
        assertInvalid(lower, "abcdef", ErrorCodes.FIELD_TEXT_TOO_LONG, 5);
    }

    @Test
    void textWithAPattern_keepsTheRulesOfTexts() {
        SettingCodec<String> letters = SettingCodecs.text(5, Pattern.compile("[a-z]*").asMatchPredicate(),
                ErrorCodes.FIELD_EMAIL);

        assertThat(letters.type()).isEqualTo(SettingType.TEXT);
        assertThat(letters.canonicalize("abc")).isEqualTo("abc");
        assertThat(letters.parse("")).isEmpty();
        assertInvalid(letters, "ab1", ErrorCodes.FIELD_EMAIL);
        assertThat(letters.canonicalize(" abc\n")).isEqualTo("abc");
        assertInvalid(letters, "a\nc", ErrorCodes.FIELD_EMAIL);
        assertInvalid(letters, "abcdef", ErrorCodes.FIELD_TEXT_TOO_LONG, 5);
        assertThatThrownBy(() -> letters.parse("1")).isInstanceOf(InvalidSettingValueException.class);
    }

    @Test // FM-N-2: the users marked as recipients
    void ids_areASortedListOfNumbers() {
        SettingCodec<Set<Long>> ids = SettingCodecs.ids();

        assertThat(ids.type()).isEqualTo(SettingType.TEXT);
        assertThat(ids.canonicalize("17, 3,17")).isEqualTo("3,17");
        assertThat(ids.canonicalize("")).isEmpty();
        assertThat(ids.parse("3,17")).containsExactlyInAnyOrder(3L, 17L);
        assertThat(ids.parse("")).isEmpty();
        assertThat(ids.toApi("3,17")).isEqualTo("3,17");
        assertThat(ids.canonicalize("999999999999999999")).isEqualTo("999999999999999999");
        for (String invalid : List.of("0", "-1", "a", "3,", ",3", "3,,4", "3;4", "1234567890123456789")) {
            assertInvalid(ids, invalid, ErrorCodes.FIELD_ID_LIST_INVALID);
        }
        assertInvalid(ids, "1,".repeat(501), ErrorCodes.FIELD_TEXT_TOO_LONG, SettingCodecs.TEXT_MAX_LENGTH);
        assertInvalid(ids, BigInteger.ONE, ErrorCodes.FIELD_INVALID);
    }

    @Test
    void integer_isAJsonIntegerWithinItsRange() {
        SettingCodec<Long> integer = SettingCodecs.integer(1, 100);

        assertThat(integer.type()).isEqualTo(SettingType.INTEGER);
        assertThat(integer.canonicalize(BigInteger.valueOf(42))).isEqualTo("42");
        assertThat(integer.parse("42")).isEqualTo(42L);
        assertThat(integer.toApi("42")).isEqualTo(42L);
        assertThat(integer.format(7L)).isEqualTo("7");
        assertInvalid(integer, BigInteger.ZERO, ErrorCodes.FIELD_MIN, 1L);
        assertInvalid(integer, BigInteger.valueOf(101), ErrorCodes.FIELD_MAX, 100L);
        assertInvalid(integer, new BigInteger("99999999999999999999999"), ErrorCodes.FIELD_MAX, 100L);
        assertInvalid(integer, new BigDecimal("5.0"), ErrorCodes.FIELD_INVALID);
        assertInvalid(integer, "5", ErrorCodes.FIELD_INVALID);
        assertThatThrownBy(() -> integer.parse("x")).isInstanceOf(InvalidSettingValueException.class);
        assertThatThrownBy(() -> integer.parse("500")).isInstanceOf(InvalidSettingValueException.class);
    }

    @Test
    void decimal_isAJsonNumberWithinRangeAndScale() {
        SettingCodec<BigDecimal> decimal = SettingCodecs.decimal(BigDecimal.ZERO, new BigDecimal("99.99"), 2);

        assertThat(decimal.type()).isEqualTo(SettingType.DECIMAL);
        assertThat(decimal.canonicalize(new BigDecimal("1.50"))).isEqualTo("1.5");
        assertThat(decimal.canonicalize(BigInteger.TEN)).isEqualTo("10");
        assertThat(decimal.canonicalize(new BigDecimal("2E+1"))).isEqualTo("20");
        assertThat(decimal.parse("1.5")).isEqualByComparingTo("1.5");
        assertThat(decimal.toApi("1.5")).isEqualTo(new BigDecimal("1.5"));
        assertThat(decimal.format(new BigDecimal("3.10"))).isEqualTo("3.1");
        assertInvalid(decimal, new BigDecimal("-0.01"), ErrorCodes.FIELD_MIN, BigDecimal.ZERO);
        assertInvalid(decimal, new BigDecimal("100"), ErrorCodes.FIELD_MAX, new BigDecimal("99.99"));
        assertInvalid(decimal, new BigDecimal("1.234"), ErrorCodes.FIELD_TOO_MANY_DECIMALS, 2);
        assertInvalid(decimal, "1.5", ErrorCodes.FIELD_INVALID);
        assertThatThrownBy(() -> decimal.parse("abc")).isInstanceOf(InvalidSettingValueException.class);
    }

    @Test
    void bool_isAJsonBoolean() {
        SettingCodec<Boolean> bool = SettingCodecs.bool();

        assertThat(bool.type()).isEqualTo(SettingType.BOOLEAN);
        assertThat(bool.canonicalize(Boolean.TRUE)).isEqualTo("true");
        assertThat(bool.parse("false")).isFalse();
        assertThat(bool.toApi("true")).isEqualTo(Boolean.TRUE);
        assertThat(bool.format(Boolean.TRUE)).isEqualTo("true");
        assertInvalid(bool, "true", ErrorCodes.FIELD_INVALID);
        assertInvalid(bool, BigInteger.ONE, ErrorCodes.FIELD_INVALID);
        assertThatThrownBy(() -> bool.parse("TRUE")).isInstanceOf(InvalidSettingValueException.class);
    }

    @Test
    void choice_acceptsOnlyItsValuesExactly() {
        SettingCodec<String> choice = SettingCodecs.choice("STARTTLS", "SSL");

        assertThat(choice.type()).isEqualTo(SettingType.CHOICE);
        assertThat(choice.allowedValues()).containsExactly("STARTTLS", "SSL");
        assertThat(choice.enumName()).isNull();
        assertThat(choice.canonicalize("SSL")).isEqualTo("SSL");
        assertThat(choice.parse("SSL")).isEqualTo("SSL");
        assertThat(choice.format("SSL")).isEqualTo("SSL");
        assertInvalid(choice, "ssl", ErrorCodes.FIELD_VALUE_NOT_ALLOWED);
        assertInvalid(choice, List.of("SSL"), ErrorCodes.FIELD_INVALID);
    }

    @Test
    void enumValue_acceptsExactNamesAndNamesItsLabels() {
        SettingCodec<DayOfWeek> weekday = SettingCodecs.enumValue(DayOfWeek.class);

        assertThat(weekday.type()).isEqualTo(SettingType.ENUM);
        assertThat(weekday.enumName()).isEqualTo("DayOfWeek");
        assertThat(weekday.allowedValues()).hasSize(7).startsWith("MONDAY").contains("SATURDAY");
        assertThat(weekday.canonicalize("SUNDAY")).isEqualTo("SUNDAY");
        assertThat(weekday.parse("SUNDAY")).isEqualTo(DayOfWeek.SUNDAY);
        assertThat(weekday.format(DayOfWeek.FRIDAY)).isEqualTo("FRIDAY");
        assertInvalid(weekday, "sunday", ErrorCodes.FIELD_VALUE_NOT_ALLOWED);
        assertInvalid(weekday, BigInteger.ONE, ErrorCodes.FIELD_INVALID);
    }

    @Test
    void enumSet_isAJsonArrayOfNamesStoredInEnumOrder() {
        SettingCodec<Set<ChronoUnit>> units = SettingCodecs.enumSet(ChronoUnit.class);

        assertThat(units.type()).isEqualTo(SettingType.ENUM_SET);
        assertThat(units.enumName()).isEqualTo("ChronoUnit");
        assertThat(units.allowedValues()).contains("DAYS", "HOURS");
        assertThat(units.canonicalize(List.of("DAYS", "HOURS", "DAYS"))).isEqualTo("HOURS,DAYS");
        assertThat(units.canonicalize(List.of())).isEmpty();
        assertThat(units.parse("HOURS,DAYS")).containsExactly(ChronoUnit.HOURS, ChronoUnit.DAYS);
        assertThat(units.parse("")).isEmpty();
        assertThat(units.toApi("HOURS,DAYS")).isEqualTo(List.of("HOURS", "DAYS"));
        assertThat(units.format(EnumSet.of(ChronoUnit.DAYS))).isEqualTo("DAYS");
        assertInvalid(units, List.of("YEARS", "days"), ErrorCodes.FIELD_VALUE_NOT_ALLOWED);
        assertInvalid(units, listWithNull(), ErrorCodes.FIELD_INVALID);
        assertInvalid(units, "DAYS", ErrorCodes.FIELD_INVALID);
    }

    @Test
    void timeOfDay_isHoursAndMinutes() {
        SettingCodec<LocalTime> time = SettingCodecs.timeOfDay();

        assertThat(time.type()).isEqualTo(SettingType.TIME_OF_DAY);
        assertThat(time.canonicalize("07:30")).isEqualTo("07:30");
        assertThat(time.parse("23:59")).isEqualTo(LocalTime.of(23, 59));
        assertThat(time.format(LocalTime.of(7, 5))).isEqualTo("07:05");
        for (String invalid : List.of("7:30", "24:00", "07:60", "07:30:00", "0730", "")) {
            assertInvalid(time, invalid, ErrorCodes.FIELD_TIME_OF_DAY_INVALID);
        }
        assertInvalid(time, BigInteger.ONE, ErrorCodes.FIELD_INVALID);
    }

    @Test // Q-NF-5
    void timeZone_isAKnownRegion() {
        SettingCodec<ZoneId> zone = SettingCodecs.timeZone();

        assertThat(zone.type()).isEqualTo(SettingType.TIME_ZONE);
        assertThat(zone.canonicalize("America/New_York")).isEqualTo("America/New_York");
        assertThat(zone.parse("Europe/Berlin")).isEqualTo(ZoneId.of("Europe/Berlin"));
        assertThat(zone.format(ZoneId.of("Asia/Tokyo"))).isEqualTo("Asia/Tokyo");
        assertThat(zone.canonicalize("UTC")).isEqualTo("UTC");
        assertThat(zone.canonicalize("America/Argentina/Buenos_Aires")).isEqualTo("America/Argentina/Buenos_Aires");
        for (String invalid : List.of("europe/berlin", "Europe/Atlantis", "+02:00", "Z", "", "Europe/Berlin ",
                "Etc/GMT+1", "Etc/UTC", "SystemV/EST5", "EST5EDT", "CET", "GMT0", "Zulu", "Universal", "GMT", "UCT")) {
            assertInvalid(zone, invalid, ErrorCodes.FIELD_TIME_ZONE_INVALID);
        }
        assertInvalid(zone, BigInteger.TWO, ErrorCodes.FIELD_INVALID);
    }

    @Test // M1-B0 (9), Q-NF-5: the zones and currencies to choose from are exactly the accepted ones, sorted
    void timeZoneAndCurrency_offerExactlyTheAcceptedValues() {
        SettingCodec<ZoneId> zone = SettingCodecs.timeZone();
        SettingCodec<Currency> currency = SettingCodecs.currency();

        assertThat(zone.allowedValues()).isSorted().contains("UTC", "Europe/Berlin").doesNotContain("Etc/UTC", "CET")
                .allSatisfy(value -> assertThat(zone.canonicalize(value)).isEqualTo(value));
        assertThat(currency.allowedValues()).isSorted().contains("EUR", "JPY").doesNotContain("XXX", "XAU")
                .allSatisfy(value -> assertThat(currency.canonicalize(value)).isEqualTo(value));
        assertThat(ZoneId.getAvailableZoneIds().stream().filter(id -> !zone.allowedValues().contains(id)))
                .allSatisfy(id -> assertInvalid(zone, id, ErrorCodes.FIELD_TIME_ZONE_INVALID));
        assertThat(Currency.getAvailableCurrencies().stream().map(Currency::getCurrencyCode)
                .filter(code -> !currency.allowedValues().contains(code)))
                .allSatisfy(code -> assertInvalid(currency, code, ErrorCodes.FIELD_CURRENCY_INVALID));
    }

    @Test // Q-NF-5
    void currency_isAnUpperCaseIsoCode() {
        SettingCodec<Currency> currency = SettingCodecs.currency();

        assertThat(currency.type()).isEqualTo(SettingType.CURRENCY);
        assertThat(currency.canonicalize("CHF")).isEqualTo("CHF");
        assertThat(currency.parse("EUR")).isEqualTo(Currency.getInstance("EUR"));
        assertThat(currency.format(Currency.getInstance("USD"))).isEqualTo("USD");
        assertThat(currency.canonicalize("JPY")).isEqualTo("JPY");
        for (String invalid : List.of("eur", "EURO", "XYZ", "€", "", "XXX", "XAU", "XTS", "XDR")) {
            assertInvalid(currency, invalid, ErrorCodes.FIELD_CURRENCY_INVALID);
        }
        assertInvalid(currency, WRONG_TYPES_SAMPLE, ErrorCodes.FIELD_INVALID);
    }

    @Test // Q-SEC-9
    void secret_isTextOfTypeSecret() {
        SettingCodec<String> secret = SettingCodecs.secret(10);

        assertThat(secret.type()).isEqualTo(SettingType.SECRET);
        assertInvalid(secret, "x".repeat(11), ErrorCodes.FIELD_TEXT_TOO_LONG, 10);
        assertThatThrownBy(() -> SettingCodecs.secret(SettingCodecs.SECRET_MAX_LENGTH + 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static void assertInvalid(SettingCodec<?> codec, Object value, String code, Object... args) {
        InvalidSettingValueException invalid = catchThrowableOfType(InvalidSettingValueException.class,
                () -> codec.canonicalize(value));
        assertThat(invalid).as("%s for %s", code, value).isNotNull();
        assertThat(invalid.code()).isEqualTo(code);
        assertThat(invalid.args()).containsExactly(args);
    }

    /** A list with a null element, as the array {@code [null]} arrives. */
    private static List<Object> listWithNull() {
        return Arrays.asList((Object) null);
    }
}
