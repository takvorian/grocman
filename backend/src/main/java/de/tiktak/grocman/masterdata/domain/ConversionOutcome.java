package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.util.List;

/** What {@link UnitConverter#convert} found: a converted amount, no path, or a result no amount column can hold. */
public sealed interface ConversionOutcome {

    /**
     * The amount converted along {@code steps} (empty for the identity A → A).
     *
     * @param amount rounded once, half up, to {@value UnitConverter#AMOUNT_SCALE} decimal places
     */
    record Converted(BigDecimal amount, List<ConversionStep> steps) implements ConversionOutcome {

        public Converted {
            steps = List.copyOf(steps);
        }
    }

    /** No chain of conversions connects the two units (FM-U-4). */
    record NoPath() implements ConversionOutcome {
    }

    /**
     * A path exists, but the result does not fit an amount ({@code DECIMAL(15,4)}): more than
     * {@value UnitConverter#AMOUNT_INTEGER_DIGITS} digits before the decimal point, or a non-zero amount that would
     * become 0.
     */
    record OutOfRange(List<ConversionStep> steps) implements ConversionOutcome {

        public OutOfRange {
            steps = List.copyOf(steps);
        }
    }
}
