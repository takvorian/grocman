package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Cleans what a service sent: anybody can edit these databases, so a text can hold control characters or be endless and
 * a number can be negative or have a million digits.
 */
final class ServiceTexts {

    private static final int ADDRESS_MAX_LENGTH = 1000;
    private static final Pattern WHITE_SPACE = Pattern.compile("[\\p{Zs}\\s]+");
    private static final int NUMBER_MAX_LENGTH = 30;
    private static final Pattern NUMBER = Pattern.compile("\\s*(\\d+(?:[.,]\\d+)?(?:[eE][+-]?\\d{1,2})?+)(?![\\d.,]).*",
            Pattern.DOTALL);
    private static final int SCALE = 4;
    /** Larger is no nutrition value for 100 g or 100 ml: kcal and kJ stay far below. */
    private static final BigDecimal MAX_VALUE = BigDecimal.valueOf(10_000);
    private static final Set<String> WEB_SCHEMES = Set.of("http", "https");

    private ServiceTexts() {
    }

    /** One line without characters a name may not have, at most {@code maxLength} long; empty when nothing remains. */
    static Optional<String> line(@Nullable String text, int maxLength) {
        if (text == null) {
            return Optional.empty();
        }
        StringBuilder clean = new StringBuilder();
        WHITE_SPACE.matcher(text).replaceAll(" ").strip().codePoints()
                .filter(codePoint -> UniqueNames.hasOnlyAllowedCharacters(Character.toString(codePoint)))
                .takeWhile(codePoint -> clean.length() + Character.charCount(codePoint) <= maxLength)
                .forEach(clean::appendCodePoint);
        String line = clean.toString().strip();
        return line.isEmpty() ? Optional.empty() : Optional.of(line);
    }

    /** A complete web address, unchanged; anything else is dropped. */
    static Optional<String> webAddress(@Nullable String text) {
        if (text == null || text.length() > ADDRESS_MAX_LENGTH) {
            return Optional.empty();
        }
        try {
            URI address = URI.create(text.strip());
            boolean web = address.getHost() != null && address.getUserInfo() == null && address.getScheme() != null
                    && WEB_SCHEMES.contains(address.getScheme());
            return web ? Optional.of(address.toASCIIString()) : Optional.empty();
        } catch (IllegalArgumentException notAnAddress) {
            return Optional.empty();
        }
    }

    /** The number a text starts with ({@code 10,9 g}), with 4 decimal places at most; none when implausible. */
    static @Nullable BigDecimal number(@Nullable String text) {
        if (text == null || text.length() > NUMBER_MAX_LENGTH) {
            return null;
        }
        Matcher number = NUMBER.matcher(text);
        if (!number.matches()) {
            return null;
        }
        BigDecimal value = new BigDecimal(number.group(1).replace(',', '.'));
        if (value.compareTo(MAX_VALUE) > 0) {
            return null;
        }
        BigDecimal rounded = value.setScale(SCALE, RoundingMode.HALF_UP).stripTrailingZeros();
        return rounded.scale() < 0 ? rounded.setScale(0, RoundingMode.UNNECESSARY) : rounded;
    }
}
