package de.tiktak.grocman.label.domain;

import java.util.OptionalLong;

/**
 * Finds the product an import created from a product of Grocy (FM-QR-7, FM-IMP-1), so that labels printed by Grocy
 * ({@code grcy:p:<number>}) stay readable. The import module declares one bean of it; without one no such label is
 * known.
 */
@FunctionalInterface
public interface GrocyProductNumbers {

    /** Id of the product imported from Grocy's product {@code grocyId}; empty when none was. */
    OptionalLong productId(long grocyId);
}
