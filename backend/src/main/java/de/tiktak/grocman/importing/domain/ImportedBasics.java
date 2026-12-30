package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.LocationDraft;
import de.tiktak.grocman.masterdata.domain.ProductGroupDraft;
import de.tiktak.grocman.masterdata.domain.StoreDraft;
import de.tiktak.grocman.masterdata.domain.UnitDraft;

/** What the records of the first stage are in GrocMan: a preview has only planned them, a run has saved them. */
record ImportedBasics(NamedRecordPlan<UnitDraft> units, ConversionPlan conversions,
        NamedRecordPlan<LocationDraft> locations, NamedRecordPlan<StoreDraft> stores,
        NamedRecordPlan<ProductGroupDraft> groups) {
}
