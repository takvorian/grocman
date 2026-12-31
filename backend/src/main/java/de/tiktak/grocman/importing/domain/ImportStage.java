package de.tiktak.grocman.importing.domain;

import java.util.List;

/**
 * One stage of an import (FM-IMP-2). It reads the source outside any transaction; what it does with what it read is
 * planned, for a preview and a run alike, and carried out in one transaction, or in one for every record
 * ({@link ImportStageKey#isSavingEachRecord}). A further stage is a further component.
 */
interface ImportStage {

    ImportStageKey key();

    ImportScope scope();

    /** Everything the stage counts. */
    List<ImportEntity> entities();

    /**
     * Reads all the stage needs; never inside a transaction.
     *
     * @param handover for the tables that more than one stage judges by ({@link StageHandover#rows})
     */
    StageData read(GrocyClient grocy, StageReport report, StageHandover handover);

    /** What a stage has read. */
    interface StageData {

        /**
         * Decides what happens to every record; changes nothing itself. Called inside the transaction the changes are
         * carried out in, and again in a new one after a {@link StageRepetition}; for a stage that saves every record
         * by itself in one that only reads.
         */
        List<PlannedChange> plan(StageContext context);
    }
}
