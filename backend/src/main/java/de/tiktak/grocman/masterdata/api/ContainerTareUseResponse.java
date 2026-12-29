package de.tiktak.grocman.masterdata.api;

import io.swagger.v3.oas.annotations.media.Schema;

/** How many stock entries follow a changed tare of a container type (W08.4); only entries in stock are counted. */
public record ContainerTareUseResponse(
        @Schema(description = "Entries with the present tare of the container type: they get the new one with "
                + "stockEntriesFollow.")
        Long following,
        @Schema(description = "Entries with another tare, or none: typed by hand, or left out of an earlier change, "
                + "booked or changed at the very moment of one, or used up then and back in stock since (an undone "
                + "booking). They keep it.")
        Long ownTare) {
}
