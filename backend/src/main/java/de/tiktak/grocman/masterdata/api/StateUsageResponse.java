package de.tiktak.grocman.masterdata.api;

/**
 * How a state is used (FM-ST-1).
 *
 * @param stockEntries stock entries in the state (FM-ST-2)
 * @param actions actions proposing the state as result
 * @param transitions product transitions from or to the state
 * @param total all uses, these and others (recipe ingredients); above 0 the state can only be deactivated
 */
public record StateUsageResponse(Long stockEntries, Long actions, Long transitions, Long total) {
}
