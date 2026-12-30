package de.tiktak.grocman.importing.api;

import de.tiktak.grocman.importing.domain.ImportBehaviour;
import de.tiktak.grocman.importing.domain.ImportScope;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.Set;

/**
 * Body of {@code POST /api/v1/imports/grocy/preview} (W26.2).
 *
 * @param scope what to import
 * @param behaviour what happens to records an earlier import brought (FM-IMP-1)
 */
public record ImportPreviewRequest(@NotEmpty Set<@NotNull ImportScope> scope, @NotNull ImportBehaviour behaviour) {
}
