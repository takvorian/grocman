package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.setting.domain.SettingCodecs;
import de.tiktak.grocman.setting.domain.SettingDefinition;

/** FM-SET "Bestand & Haltbarkeit": how many days ahead the status of stock warns (FM-S-3, FM-CH-2). */
public final class StatusSettings {

    /** Longest lead time in days. */
    public static final long MAX_DAYS = 365;
    private static final long BEST_BEFORE_DEFAULT = 5;
    private static final long USE_BY_DEFAULT = 2;
    private static final long CHILL_DEFAULT = 2;

    /** Days before the best-before date from which an entry is {@link StockStatus#EXPIRING}. */
    public static final SettingDefinition<Long> BEST_BEFORE_LEAD_DAYS = days("stock.bestBeforeLeadDays",
            BEST_BEFORE_DEFAULT);
    /** Days before the use-by date from which an entry is {@link StockStatus#EXPIRING}. */
    public static final SettingDefinition<Long> USE_BY_LEAD_DAYS = days("stock.useByLeadDays", USE_BY_DEFAULT);
    /** Days before "chill from" from which an entry is {@link StockStatus#TO_CHILL}. */
    public static final SettingDefinition<Long> CHILL_LEAD_DAYS = days("stock.chillLeadDays", CHILL_DEFAULT);

    private StatusSettings() {
    }

    private static SettingDefinition<Long> days(String key, long defaultDays) {
        return SettingDefinition.global(key, SettingCodecs.integer(0, MAX_DAYS), defaultDays).readableByAll();
    }
}
