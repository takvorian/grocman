package de.tiktak.grocman.importing.domain;

/**
 * What an import does with the records of one kind (FM-IMP-5). In a preview {@code created} and {@code updated} are
 * what a run would do. {@code read} is the sum of the others once a stage has ended.
 *
 * @param failed read by a stage that failed, and not saved
 */
public record EntityCounts(int read, int created, int updated, int unchanged, int skipped, int failed) {

    static final EntityCounts NONE = new EntityCounts(0, 0, 0, 0, 0, 0);

    EntityCounts plusRead(int records) {
        return new EntityCounts(read + records, created, updated, unchanged, skipped, failed);
    }

    EntityCounts plus(Outcome outcome) {
        return switch (outcome) {
            case CREATED -> new EntityCounts(read, created + 1, updated, unchanged, skipped, failed);
            case UPDATED -> new EntityCounts(read, created, updated + 1, unchanged, skipped, failed);
            case UNCHANGED -> new EntityCounts(read, created, updated, unchanged + 1, skipped, failed);
            case SKIPPED -> new EntityCounts(read, created, updated, unchanged, skipped + 1, failed);
        };
    }

    /** After a failure: everything the stage did is rolled back. */
    EntityCounts allFailed() {
        return new EntityCounts(read, 0, 0, 0, 0, read);
    }

    /** After a failure that costs only what was not done yet. */
    EntityCounts restFailed() {
        return new EntityCounts(read, created, updated, unchanged, skipped,
                read - created - updated - unchanged - skipped);
    }

    /** Whether anything was saved. */
    boolean hasChanges() {
        return created + updated > 0;
    }
}
