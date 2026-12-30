package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.StoredProduct;
import org.jspecify.annotations.Nullable;

/** The product of GrocMan one product of Grocy is or becomes. */
final class ProductTarget {

    /** What the import does with it. */
    enum Treatment {
        /** No import created it: it is only mapped. */
        RECOGNISED,
        /** An import created it, but the user wants the products left as they are. */
        LEFT_ALONE,
        /** It cannot be taken over as Grocy has it; one that is imported already stays as it is. */
        LEFT_OUT,
        /** It gets what Grocy says. */
        FOLLOWS
    }

    private final GrocyRecord record;
    private final @Nullable StoredProduct stored;
    private Treatment treatment;
    private String name;
    private @Nullable Long createdId;

    /** @param stored {@code null}: it is created */
    ProductTarget(GrocyRecord record, @Nullable StoredProduct stored, Treatment treatment) {
        this.record = record;
        this.stored = stored;
        this.treatment = treatment;
        this.name = stored == null ? record.name() : stored.draft().name();
    }

    GrocyRecord record() {
        return record;
    }

    SourceRef ref() {
        return record.ref();
    }

    @Nullable StoredProduct stored() {
        return stored;
    }

    Treatment treatment() {
        return treatment;
    }

    void leaveOut() {
        treatment = Treatment.LEFT_OUT;
    }

    boolean follows() {
        return treatment == Treatment.FOLLOWS;
    }

    /** Whether an import created it, or creates it now: only then the import adds something to it (D84 f). */
    boolean isOfImport() {
        return treatment != Treatment.RECOGNISED;
    }

    /** Whether GrocMan has it, or has it after the import. */
    boolean isThere() {
        return stored != null || treatment != Treatment.LEFT_OUT;
    }

    /** What it is called in GrocMan after the import. */
    String name() {
        return name;
    }

    void named(String newName) {
        name = newName;
    }

    boolean isActive() {
        return stored == null || follows() ? record.active() : stored.draft().active();
    }

    @Nullable ProductDraft current() {
        return stored == null ? null : stored.draft();
    }

    void created(long id) {
        createdId = id;
    }

    /** Whether GrocMan has it now. */
    boolean isSaved() {
        return stored != null || createdId != null;
    }

    /** Its number in GrocMan, or one below 0 that stands for it until it is created. */
    long id() {
        return stored != null ? stored.id() : createdId != null ? createdId : -record.row().id();
    }
}
