package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.setting.domain.SettingCodecs;
import de.tiktak.grocman.setting.domain.SettingDefinition;

/** FM-SET "Einkauf": the settings of the price history. */
public final class PriceSettings {

    /** The period of the price history when a request names none (FM-PR-6). */
    public static final SettingDefinition<PriceHistoryPeriod> HISTORY_PERIOD = SettingDefinition.global(
            "shopping.priceHistoryPeriod", SettingCodecs.enumValue(PriceHistoryPeriod.class),
            PriceHistoryPeriod.ONE_YEAR).readableByAll();

    private PriceSettings() {
    }
}
