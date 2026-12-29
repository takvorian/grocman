package de.tiktak.grocman.notification.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Several notifications to mark as read (W00.5). */
public record NotificationReadRequest(
        @Schema(description = "As the list named them. One that does not exist any more, or is there twice, is no "
                + "error.")
        @NotNull @Size(max = NotificationReadRequest.MAX_IDS) List<@NotNull Long> ids) {

    /** As many as a page of the list can hold. */
    static final int MAX_IDS = 500;
}
