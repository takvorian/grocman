package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.importing.persistence.ImportRunRepository;
import java.time.Instant;
import java.util.Set;

/** A run for tests that need one to exist but import nothing. It has ended, so that it is in the way of no other. */
public final class ImportRunFixture {

    private ImportRunFixture() {
    }

    /** @return the id of a completed run without stages and messages */
    public static long completedRun(ImportRunRepository runs) {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        ImportRun run = new ImportRun(ImportSource.GROCY, Set.of(ImportScope.MASTER_DATA), ImportBehaviour.UPDATE,
                GrocyVersion.OLDEST.toString(), "http://grocy.example.org", now);
        run.finish(false, now);
        return runs.save(run).getId();
    }
}
