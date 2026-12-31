package de.tiktak.grocman.importing.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.jspecify.annotations.Nullable;

/**
 * An amount of the source as GrocMan stores it (FM-IMP-3).
 *
 * @param amount {@code sent}, rounded half up; not negative
 */
record StorableAmount(BigDecimal sent, BigDecimal amount) {

    static final int SCALE = 4;
    private static final int INTEGER_DIGITS = 11;
    /** Grocy calculates with floating-point numbers: 0.30000000000000004 is 0.3. */
    private static final BigDecimal FLOATING_POINT_NOISE = new BigDecimal("0.000000001");

    /** {@code null} for one that is negative or too large. */
    static @Nullable StorableAmount of(BigDecimal sent) {
        BigDecimal rounded = sent.setScale(SCALE, RoundingMode.HALF_UP);
        return rounded.signum() < 0 || rounded.precision() - rounded.scale() > INTEGER_DIGITS ? null
                : new StorableAmount(sent, rounded);
    }

    boolean isZero() {
        return amount.signum() == 0;
    }

    /** Whether more is lost than what a floating-point number has too much. */
    boolean isRounded() {
        return amount.subtract(sent).abs().compareTo(FLOATING_POINT_NOISE) > 0;
    }
}
