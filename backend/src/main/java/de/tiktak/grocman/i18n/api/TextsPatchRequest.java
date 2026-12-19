package de.tiktak.grocman.i18n.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Body of {@code PATCH /api/v1/i18n/texts} (W25.1): several texts saved together, all or nothing.
 *
 * @param texts 1 to {@value #MAX_ENTRIES} texts
 */
public record TextsPatchRequest(
        @NotNull @Size(min = 1, max = MAX_ENTRIES) List<@NotNull @Valid TextChangeRequest> texts) {

    /** Most texts per request. */
    public static final int MAX_ENTRIES = 1000;
}
