package de.tiktak.grocman.importing.api;

import de.tiktak.grocman.importing.domain.ImportBehaviour;
import de.tiktak.grocman.importing.domain.ImportScope;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code POST /api/v1/imports/grocy/run} (W26.4).
 *
 * @param scope what to import
 * @param behaviour what happens to records an earlier import brought (FM-IMP-1)
 * @param answers to the questions of the preview; answers to questions that are not asked any more are ignored
 */
public record ImportRunRequest(@NotEmpty Set<@NotNull ImportScope> scope, @NotNull ImportBehaviour behaviour,
        @Nullable @Size(max = ImportRunRequest.MAX_ANSWERS) List<@NotNull @Valid ImportAnswerRequest> answers) {

    static final int MAX_ANSWERS = 10_000;
}
