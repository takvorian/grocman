package de.tiktak.grocman.label.domain;

import de.tiktak.grocman.setting.domain.SettingCodecs;
import de.tiktak.grocman.setting.domain.SettingDefinition;

/**
 * FM-SET "Etiketten": the format the print dialog starts with (W27.2). The value is the id of a label format,
 * {@value #NONE} for none (settings know no references to records): an id that no longer names an active format counts
 * as none.
 */
public final class LabelSettings {

    /** No default. */
    public static final long NONE = 0;
    /** Largest whole number every JSON client reads exactly (2^53 - 1). */
    private static final long MAX_ID = 9_007_199_254_740_991L;

    public static final SettingDefinition<Long> DEFAULT_FORMAT = SettingDefinition.global("labels.defaultFormatId",
            SettingCodecs.integer(NONE, MAX_ID), NONE).readableByAll();

    private LabelSettings() {
    }
}
