package de.tiktak.grocman.masterdata.api;

/**
 * How an action is used (FM-ST-1).
 *
 * @param transitions product transitions of the action
 * @param total all uses; above 0 the action can only be deactivated
 */
public record ActionUsageResponse(Long transitions, Long total) {
}
