package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.setting.domain.SettingCodecs;
import de.tiktak.grocman.setting.domain.SettingDefinition;

/**
 * FM-SET "Bestand & Haltbarkeit", FM-P-1: the defaults for new products. The values are record ids, {@value #NONE} for
 * none (settings know no references to records): an id that no longer names an active record counts as none.
 */
public final class ProductSettings {

    /** No default. */
    public static final long NONE = 0;
    /** Largest whole number every JSON client reads exactly (2^53 - 1). */
    private static final long MAX_ID = 9_007_199_254_740_991L;

    /** The stock unit of a new product. */
    public static final SettingDefinition<Long> DEFAULT_UNIT = SettingDefinition.global("stock.defaultUnitId",
            SettingCodecs.integer(NONE, MAX_ID), NONE).readableByAll();
    /** The default location of a new product. */
    public static final SettingDefinition<Long> DEFAULT_LOCATION = SettingDefinition.global("stock.defaultLocationId",
            SettingCodecs.integer(NONE, MAX_ID), NONE).readableByAll();

    private ProductSettings() {
    }
}
