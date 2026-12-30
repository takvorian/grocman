package de.tiktak.grocman.masterdata.domain;

/**
 * The stock entries in stock that are in a container of one type (W08.4).
 *
 * @param following those with the tare of the type, which follow a change of it when asked to
 * @param ownTare those with another tare or none, which never do
 */
public record ContainerTareUse(long following, long ownTare) {
}
