package de.tiktak.grocman.masterdata.domain;

/**
 * The outcome of a resolution without exceptions (FM-U-8): a list that shows amounts in a second unit takes what
 * converts and shows the amount in its own unit otherwise. {@link UnitConversionResolver#resolve} turns the two
 * failures into 422 errors.
 */
public sealed interface Resolution {

    /** The amount converted, with its calculation path. */
    record Resolved(ConversionResult result) implements Resolution {
    }

    /** No chain of conversions connects the units (FM-U-4). */
    record NoPath(UnitSummary fromUnit, UnitSummary toUnit) implements Resolution {
    }

    /** The result does not fit an amount ({@code DECIMAL(15,4)}), or a non-zero amount would become 0. */
    record OutOfRange(UnitSummary fromUnit, UnitSummary toUnit) implements Resolution {
    }
}
