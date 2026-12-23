package de.tiktak.grocman.barcode.api;

import io.swagger.v3.oas.annotations.media.Schema;

/** What a service literally sent (W23.3). Show it as text only. */
public record RawAnswerResponse(@Schema(description = "HTTP status of the service.") Integer status,
        @Schema(description = "The text as sent, usually JSON; secrets of the request are replaced by ***.")
        String body,
        @Schema(description = "Whether body was cut off.") Boolean truncated) {
}
