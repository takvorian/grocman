package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.masterdata.domain.ActionIcon;
import de.tiktak.grocman.masterdata.domain.NamedRecord;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code POST /api/v1/actions} (W09.1).
 *
 * @param name unique ignoring case and accents, at most 100 characters, e.g. "Cook"
 * @param icon symbol from the fixed selection, labelled {@code common.enum.ActionIcon.<VALUE>}
 * @param defaultStateId the state proposed as result; an active one
 */
public record ActionCreateRequest(
        @Schema(maxLength = NamedRecord.NAME_MAX_LENGTH, description = NameLength.RULE) @NotNull String name,
        @NotNull ActionIcon icon, @Nullable Long defaultStateId,
        @NotNull Boolean active) {
}
