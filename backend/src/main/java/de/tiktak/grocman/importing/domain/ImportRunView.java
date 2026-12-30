package de.tiktak.grocman.importing.domain;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A run as shown (W26.4).
 *
 * @param sourceAddress where it was read from, without any user information
 * @param startedBy id of the user; {@code null} for a run nobody started
 * @param startedByName {@code null} when the user is gone
 * @param stages empty in a list
 */
public record ImportRunView(long id, ImportSource source, ImportRunStatus status, Set<ImportScope> scopes,
        ImportBehaviour behaviour, @Nullable String sourceVersion, @Nullable String sourceAddress,
        Instant startedAt, @Nullable Instant finishedAt, @Nullable Long startedBy,
        @Nullable String startedByName, int warnings, int errors, List<ImportStageView> stages) {
}
