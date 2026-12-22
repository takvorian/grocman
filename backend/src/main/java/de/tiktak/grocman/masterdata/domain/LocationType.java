package de.tiktak.grocman.masterdata.domain;

/**
 * Type of a storage location (FM-L-1), labelled {@code common.enum.LocationType.<VALUE>}. Its effects are rules of the
 * stock modules: stock in {@link #COOLING} counts for leftovers (FM-S-6) and as chilled (FM-CH-3); moving stock into
 * or out of a {@link #FREEZER} proposes a new due date (FM-BK-12). Changing the type never recalculates due dates.
 */
public enum LocationType {
    NORMAL,
    COOLING,
    FREEZER
}
