package de.tiktak.grocman.setting.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.validation.StorableTextValidator;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Currency;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** The value types of settings (FM-SET); use them in {@link SettingDefinition}. */
public final class SettingCodecs {

    /** Longest text a text setting may hold. */
    public static final int TEXT_MAX_LENGTH = 1000;
    /** Longest secret: its encrypted form (3 bytes per character at worst, Base64) must fit the column too. */
    public static final int SECRET_MAX_LENGTH = 500;

    private SettingCodecs() {
    }

    /** Free text of at most {@code maxLength} characters (at most {@link #TEXT_MAX_LENGTH}); no NUL. */
    public static SettingCodec<String> text(int maxLength) {
        return new TextCodec(SettingType.TEXT, maxLength);
    }

    /**
     * Like {@link #text(int)}, but without white space at its ends, and the rest must fulfil {@code rule}, else the
     * field error {@code errorCode} ({@code common.error.ErrorCodes.FIELD_…}, without arguments).
     */
    public static SettingCodec<String> text(int maxLength, Predicate<String> rule, String errorCode) {
        return canonicalText(maxLength, text -> rule.test(text) ? Optional.of(text) : Optional.empty(), errorCode);
    }

    /**
     * Like {@link #text(int, Predicate, String)} for texts that can be written in several ways: {@code canonicalForm}
     * gives the one that is stored, or nothing for a text that is refused. Applied to its own result it changes
     * nothing, and it never makes a text longer.
     */
    public static SettingCodec<String> canonicalText(int maxLength,
            Function<String, Optional<String>> canonicalForm, String errorCode) {
        return new CheckedTextCodec(maxLength, canonicalForm, errorCode);
    }

    /**
     * Any number of record ids, a text such as {@code 3,17} (clients that know the records show a choice of them, the
     * others the text). Settings know no records: whoever reads the ids ignores those that name none any more.
     */
    public static SettingCodec<Set<Long>> ids() {
        return new IdsCodec();
    }

    /**
     * Text of at most {@code maxLength} (at most {@link #SECRET_MAX_LENGTH}) characters that is stored encrypted and
     * never returned (Q-SEC-9); see {@link SettingDefinition#secret}.
     */
    static SettingCodec<String> secret(int maxLength) {
        return new TextCodec(SettingType.SECRET, maxLength);
    }

    /** Whole number from {@code min} to {@code max}. */
    public static SettingCodec<Long> integer(long min, long max) {
        return new IntegerCodec(min, max);
    }

    /** Decimal number from {@code min} to {@code max} with at most {@code maxScale} digits after the point. */
    public static SettingCodec<BigDecimal> decimal(BigDecimal min, BigDecimal max, int maxScale) {
        return new DecimalCodec(min, max, maxScale);
    }

    public static SettingCodec<Boolean> bool() {
        return new BooleanCodec();
    }

    /** One of fixed, language-independent values shown as they are (e.g. {@code STARTTLS}). */
    public static SettingCodec<String> choice(String... values) {
        return new ChoiceCodec(List.of(values));
    }

    /** One value of an enum of the declaring module; clients label it {@code common.enum.<Enum>.<VALUE>}. */
    public static <E extends Enum<E>> SettingCodec<E> enumValue(Class<E> type) {
        return new EnumCodec<>(type);
    }

    /** Any subset of the values of an enum of the declaring module. */
    public static <E extends Enum<E>> SettingCodec<Set<E>> enumSet(Class<E> type) {
        return new EnumSetCodec<>(type);
    }

    /** Time of day as {@code HH:MM}. */
    public static SettingCodec<LocalTime> timeOfDay() {
        return new TimeOfDayCodec();
    }

    /**
     * Region time zone {@code Area/Location} such as {@code Europe/Berlin} (the IANA names the JDK knows, without the
     * groups {@code Etc/} and {@code SystemV/} and without bare legacy ids such as {@code CET} or {@code EST5EDT}),
     * or {@code UTC}.
     */
    public static SettingCodec<ZoneId> timeZone() {
        return new TimeZoneCodec();
    }

    /** ISO 4217 currency code such as {@code EUR}. */
    public static SettingCodec<Currency> currency() {
        return new CurrencyCodec();
    }

    private static class TextCodec extends SettingCodec<String> {

        private final int maxLength;

        TextCodec(SettingType type, int maxLength) {
            super(type);
            int limit = type == SettingType.SECRET ? SECRET_MAX_LENGTH : TEXT_MAX_LENGTH;
            if (maxLength < 1 || maxLength > limit) {
                throw new IllegalArgumentException(type + " settings hold 1 to " + limit + " characters");
            }
            this.maxLength = maxLength;
        }

        @Override
        String parse(String canonical) {
            return canonicalize(canonical);
        }

        @Override
        String format(String value) {
            return value;
        }

        @Override
        String canonicalize(Object apiValue) {
            String text = requireText(apiValue);
            if (!StorableTextValidator.isStorable(text)) {
                throw new InvalidSettingValueException(ErrorCodes.FIELD_TEXT_NOT_STORABLE);
            }
            if (text.length() > maxLength) {
                throw new InvalidSettingValueException(ErrorCodes.FIELD_TEXT_TOO_LONG, maxLength);
            }
            return text;
        }
    }

    private static final class CheckedTextCodec extends TextCodec {

        private final Function<String, Optional<String>> canonicalForm;
        private final String errorCode;

        CheckedTextCodec(int maxLength, Function<String, Optional<String>> canonicalForm, String errorCode) {
            super(SettingType.TEXT, maxLength);
            this.canonicalForm = canonicalForm;
            this.errorCode = errorCode;
        }

        @Override
        String canonicalize(Object apiValue) {
            String text = super.canonicalize(requireText(apiValue).strip());
            return canonicalForm.apply(text).orElseThrow(() -> new InvalidSettingValueException(errorCode));
        }
    }

    private static final class IdsCodec extends SettingCodec<Set<Long>> {

        private static final String SEPARATOR = ",";
        /** At most 18 digits, so that every number fits. */
        private static final Pattern IDS = Pattern.compile("([1-9]\\d{0,17}(,[1-9]\\d{0,17})*)?");
        private static final Pattern BLANKS = Pattern.compile(" ");
        private static final TextCodec TEXT = new TextCodec(SettingType.TEXT, TEXT_MAX_LENGTH);

        IdsCodec() {
            super(SettingType.TEXT);
        }

        @Override
        Set<Long> parse(String canonical) {
            String ids = BLANKS.matcher(TEXT.canonicalize(canonical)).replaceAll("");
            if (!IDS.matcher(ids).matches()) {
                throw new InvalidSettingValueException(ErrorCodes.FIELD_ID_LIST_INVALID);
            }
            return ids.isEmpty() ? Set.of()
                    : Arrays.stream(ids.split(SEPARATOR)).map(Long::valueOf).collect(Collectors.toUnmodifiableSet());
        }

        @Override
        String format(Set<Long> value) {
            return value.stream().sorted().map(String::valueOf).collect(Collectors.joining(SEPARATOR));
        }

        @Override
        String canonicalize(Object apiValue) {
            return format(parse(requireText(apiValue)));
        }
    }

    private static final class IntegerCodec extends SettingCodec<Long> {

        private final long min;
        private final long max;

        IntegerCodec(long min, long max) {
            super(SettingType.INTEGER);
            this.min = min;
            this.max = max;
        }

        @Override
        Long parse(String canonical) {
            try {
                return checked(Long.parseLong(canonical));
            } catch (NumberFormatException notANumber) {
                throw wrongType();
            }
        }

        @Override
        String format(Long value) {
            return value.toString();
        }

        @Override
        String canonicalize(Object apiValue) {
            if (!(apiValue instanceof BigInteger number)) {
                throw wrongType();
            }
            if (number.compareTo(BigInteger.valueOf(min)) < 0) {
                throw new InvalidSettingValueException(ErrorCodes.FIELD_MIN, min);
            }
            if (number.compareTo(BigInteger.valueOf(max)) > 0) {
                throw new InvalidSettingValueException(ErrorCodes.FIELD_MAX, max);
            }
            return number.toString();
        }

        @Override
        Object toApi(String canonical) {
            return parse(canonical);
        }

        private long checked(long value) {
            canonicalize(BigInteger.valueOf(value));
            return value;
        }
    }

    private static final class DecimalCodec extends SettingCodec<BigDecimal> {

        private final BigDecimal min;
        private final BigDecimal max;
        private final int maxScale;

        DecimalCodec(BigDecimal min, BigDecimal max, int maxScale) {
            super(SettingType.DECIMAL);
            this.min = min;
            this.max = max;
            this.maxScale = maxScale;
        }

        @Override
        BigDecimal parse(String canonical) {
            try {
                return new BigDecimal(canonicalize(new BigDecimal(canonical)));
            } catch (NumberFormatException notANumber) {
                throw wrongType();
            }
        }

        @Override
        String format(BigDecimal value) {
            return canonicalize(value);
        }

        @Override
        String canonicalize(Object apiValue) {
            BigDecimal number = switch (apiValue) {
                case BigDecimal decimal -> decimal;
                case BigInteger integer -> new BigDecimal(integer);
                default -> throw wrongType();
            };
            if (number.compareTo(min) < 0) {
                throw new InvalidSettingValueException(ErrorCodes.FIELD_MIN, min);
            }
            if (number.compareTo(max) > 0) {
                throw new InvalidSettingValueException(ErrorCodes.FIELD_MAX, max);
            }
            BigDecimal stripped = number.stripTrailingZeros();
            if (stripped.scale() > maxScale) {
                throw new InvalidSettingValueException(ErrorCodes.FIELD_TOO_MANY_DECIMALS, maxScale);
            }
            return stripped.toPlainString();
        }

        @Override
        Object toApi(String canonical) {
            return parse(canonical);
        }
    }

    private static final class BooleanCodec extends SettingCodec<Boolean> {

        BooleanCodec() {
            super(SettingType.BOOLEAN);
        }

        @Override
        Boolean parse(String canonical) {
            if (Boolean.TRUE.toString().equals(canonical) || Boolean.FALSE.toString().equals(canonical)) {
                return Boolean.valueOf(canonical);
            }
            throw wrongType();
        }

        @Override
        String format(Boolean value) {
            return value.toString();
        }

        @Override
        String canonicalize(Object apiValue) {
            if (apiValue instanceof Boolean flag) {
                return flag.toString();
            }
            throw wrongType();
        }

        @Override
        Object toApi(String canonical) {
            return parse(canonical);
        }
    }

    private static final class ChoiceCodec extends SettingCodec<String> {

        private final List<String> values;

        ChoiceCodec(List<String> values) {
            super(SettingType.CHOICE);
            this.values = List.copyOf(values);
        }

        @Override
        public List<String> allowedValues() {
            return values;
        }

        @Override
        String parse(String canonical) {
            return canonicalize(canonical);
        }

        @Override
        String format(String value) {
            return value;
        }

        @Override
        String canonicalize(Object apiValue) {
            String text = requireText(apiValue);
            if (!values.contains(text)) {
                throw new InvalidSettingValueException(ErrorCodes.FIELD_VALUE_NOT_ALLOWED);
            }
            return text;
        }
    }

    private static final class EnumCodec<E extends Enum<E>> extends SettingCodec<E> {

        private final Class<E> enumType;

        EnumCodec(Class<E> enumType) {
            super(SettingType.ENUM);
            this.enumType = enumType;
        }

        @Override
        public List<String> allowedValues() {
            return names(enumType);
        }

        @Override
        public String enumName() {
            return enumType.getSimpleName();
        }

        @Override
        E parse(String canonical) {
            return constant(enumType, canonical);
        }

        @Override
        String format(E value) {
            return value.name();
        }

        @Override
        String canonicalize(Object apiValue) {
            return constant(enumType, requireText(apiValue)).name();
        }
    }

    private static final class EnumSetCodec<E extends Enum<E>> extends SettingCodec<Set<E>> {

        private static final String SEPARATOR = ",";

        private final Class<E> enumType;

        EnumSetCodec(Class<E> enumType) {
            super(SettingType.ENUM_SET);
            this.enumType = enumType;
        }

        @Override
        public List<String> allowedValues() {
            return names(enumType);
        }

        @Override
        public String enumName() {
            return enumType.getSimpleName();
        }

        @Override
        Set<E> parse(String canonical) {
            Set<E> values = EnumSet.noneOf(enumType);
            if (!canonical.isEmpty()) {
                Arrays.stream(canonical.split(SEPARATOR, -1)).map(name -> constant(enumType, name))
                        .forEach(values::add);
            }
            return values;
        }

        @Override
        String format(Set<E> value) {
            return value.stream().sorted().map(Enum::name).collect(Collectors.joining(SEPARATOR));
        }

        @Override
        String canonicalize(Object apiValue) {
            if (!(apiValue instanceof List<?> list)) {
                throw wrongType();
            }
            Set<E> values = EnumSet.noneOf(enumType);
            list.forEach(element -> values.add(constant(enumType, requireText(element))));
            return format(values);
        }

        @Override
        Object toApi(String canonical) {
            return parse(canonical).stream().map(Enum::name).toList();
        }
    }

    private static final class TimeOfDayCodec extends SettingCodec<LocalTime> {

        private static final Pattern HOURS_MINUTES = Pattern.compile("([01]\\d|2[0-3]):[0-5]\\d");
        private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("HH:mm");

        TimeOfDayCodec() {
            super(SettingType.TIME_OF_DAY);
        }

        @Override
        LocalTime parse(String canonical) {
            return LocalTime.parse(canonicalize(canonical), FORMAT);
        }

        @Override
        String format(LocalTime value) {
            return value.format(FORMAT);
        }

        @Override
        String canonicalize(Object apiValue) {
            String text = requireText(apiValue);
            if (!HOURS_MINUTES.matcher(text).matches()) {
                throw new InvalidSettingValueException(ErrorCodes.FIELD_TIME_OF_DAY_INVALID);
            }
            return text;
        }
    }

    private static final class TimeZoneCodec extends SettingCodec<ZoneId> {

        private static final String UTC = "UTC";
        private static final Pattern REGION = Pattern.compile("[A-Z][A-Za-z]+(/[A-Za-z0-9_+\\-]+)+");
        private static final Set<String> EXCLUDED_AREAS = Set.of("Etc", "SystemV");
        /** Computed once: {@code ZoneId.getAvailableZoneIds()} copies its set on every call. */
        private static final Set<String> ZONES = ZoneId.getAvailableZoneIds().stream()
                .filter(id -> id.equals(UTC) || REGION.matcher(id).matches()
                        && !EXCLUDED_AREAS.contains(id.substring(0, id.indexOf('/'))))
                .collect(Collectors.toUnmodifiableSet());
        /** M1-B0 (9): the zones to choose from, sorted. */
        private static final List<String> SORTED_ZONES = ZONES.stream().sorted().toList();

        TimeZoneCodec() {
            super(SettingType.TIME_ZONE);
        }

        @Override
        public List<String> allowedValues() {
            return SORTED_ZONES;
        }

        @Override
        ZoneId parse(String canonical) {
            return ZoneId.of(canonicalize(canonical));
        }

        @Override
        String format(ZoneId value) {
            return canonicalize(value.getId());
        }

        /** Only region ids and {@code UTC}: no offsets such as {@code +02:00}, no {@code Z}, no legacy ids. */
        @Override
        String canonicalize(Object apiValue) {
            String text = requireText(apiValue);
            if (!ZONES.contains(text)) {
                throw new InvalidSettingValueException(ErrorCodes.FIELD_TIME_ZONE_INVALID);
            }
            return text;
        }
    }

    private static final class CurrencyCodec extends SettingCodec<Currency> {

        /** Real currencies: funds, precious metals and test codes ({@code XXX}, {@code XAU}, …) have no digits. */
        private static final Set<String> CODES = Currency.getAvailableCurrencies().stream()
                .filter(currency -> currency.getDefaultFractionDigits() >= 0)
                .map(Currency::getCurrencyCode).collect(Collectors.toUnmodifiableSet());
        /** M1-B0 (9): the codes to choose from, sorted. */
        private static final List<String> SORTED_CODES = CODES.stream().sorted().toList();

        CurrencyCodec() {
            super(SettingType.CURRENCY);
        }

        @Override
        public List<String> allowedValues() {
            return SORTED_CODES;
        }

        @Override
        Currency parse(String canonical) {
            return Currency.getInstance(canonicalize(canonical));
        }

        @Override
        String format(Currency value) {
            return value.getCurrencyCode();
        }

        /** Exactly the upper-case ISO 4217 code; {@code eur} is refused rather than corrected. */
        @Override
        String canonicalize(Object apiValue) {
            String text = requireText(apiValue);
            if (!CODES.contains(text)) {
                throw new InvalidSettingValueException(ErrorCodes.FIELD_CURRENCY_INVALID);
            }
            return text;
        }
    }

    private static <E extends Enum<E>> List<String> names(Class<E> enumType) {
        return Arrays.stream(enumType.getEnumConstants()).map(Enum::name).toList();
    }

    /** The constant with exactly this name (API-C: enums only by exact name). */
    private static <E extends Enum<E>> E constant(Class<E> enumType, String name) {
        return Arrays.stream(enumType.getEnumConstants()).filter(constant -> constant.name().equals(name))
                .findFirst().orElseThrow(() -> new InvalidSettingValueException(ErrorCodes.FIELD_VALUE_NOT_ALLOWED));
    }
}
