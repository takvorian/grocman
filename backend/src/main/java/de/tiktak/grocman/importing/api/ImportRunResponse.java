package de.tiktak.grocman.importing.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.importing.domain.ImportBehaviour;
import de.tiktak.grocman.importing.domain.ImportRunStatus;
import de.tiktak.grocman.importing.domain.ImportScope;
import de.tiktak.grocman.importing.domain.ImportSource;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A run with its stages (W26.4): while it is running, ask again for its progress.
 *
 * @param sourceAddress address of the Grocy that was read
 * @param startedBy absent when the user has been deleted
 * @param warnings number of messages of this level so far
 * @param errors number of messages of this level so far
 */
public record ImportRunResponse(long id, ImportSource source, ImportRunStatus status, List<ImportScope> scope,
        ImportBehaviour behaviour, @Nullable String sourceVersion, @Nullable String sourceAddress,
        Instant startedAt, @Nullable Instant finishedAt, @Nullable Ref startedBy, int warnings, int errors,
        List<ImportStageResponse> stages) {
}
