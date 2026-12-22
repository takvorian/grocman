package de.tiktak.grocman.i18n.api;

import io.swagger.v3.oas.annotations.media.Schema;

/** M1-B0 (8), W25.1: an area of text keys, as the filters scope and area of the text list take it. */
public record TextAreaResponse(
        @Schema(description = "Key scope, as in the scope filter.",
                allowableValues = {"web", "android", "server", "common"}) String scope,
        @Schema(description = "Second key segment, as in the area filter.") String area,
        @Schema(description = "Number of keys in the area.") Long keyCount) {
}
