package de.tiktak.grocman.stock.config;

import de.tiktak.grocman.masterdata.domain.RecordUse;
import de.tiktak.grocman.masterdata.domain.RecordUseCounter;
import de.tiktak.grocman.setting.domain.SettingDefinition;
import de.tiktak.grocman.stock.domain.StatusSettings;
import de.tiktak.grocman.stock.persistence.StockBookingRepository;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** What the stock uses of the master data (FM-P-8, W08), where a used record is not deleted, and its settings. */
@Configuration(proxyBeanMethods = false)
public class StockConfig {

    @Bean
    RecordUseCounter stockEntryProductUses(StockEntryRepository entries) {
        return RecordUseCounter.of(RecordUse.PRODUCT_STOCK_ENTRIES, entries::countByProducts);
    }

    @Bean
    RecordUseCounter bookingProductUses(StockBookingRepository bookings) {
        return RecordUseCounter.of(RecordUse.PRODUCT_BOOKINGS, bookings::countByProducts);
    }

    @Bean
    RecordUseCounter stockEntryLocationUses(StockEntryRepository entries) {
        return RecordUseCounter.of(RecordUse.LOCATION_STOCK_ENTRIES, entries::countByLocations);
    }

    @Bean
    RecordUseCounter bookingLocationUses(StockBookingRepository bookings) {
        return RecordUseCounter.of(RecordUse.LOCATION_OTHER, bookings::countByLocations);
    }

    @Bean
    RecordUseCounter stockEntryStateUses(StockEntryRepository entries) {
        return RecordUseCounter.of(RecordUse.STATE_STOCK_ENTRIES, entries::countByStates);
    }

    @Bean
    RecordUseCounter bookingStateUses(StockBookingRepository bookings) {
        return RecordUseCounter.of(RecordUse.STATE_OTHER, bookings::countByStates);
    }

    @Bean
    RecordUseCounter stockEntryContainerTypeUses(StockEntryRepository entries) {
        return RecordUseCounter.of(RecordUse.CONTAINER_TYPE_OTHER, entries::countByContainerTypes);
    }

    @Bean
    RecordUseCounter bookingContainerTypeUses(StockBookingRepository bookings) {
        return RecordUseCounter.of(RecordUse.CONTAINER_TYPE_OTHER, bookings::countByContainerTypes);
    }

    @Bean
    RecordUseCounter stockEntryStoreUses(StockEntryRepository entries) {
        return RecordUseCounter.of(RecordUse.STORE_OTHER, entries::countByStores);
    }

    @Bean
    RecordUseCounter bookingStoreUses(StockBookingRepository bookings) {
        return RecordUseCounter.of(RecordUse.STORE_OTHER, bookings::countByStores);
    }

    @Bean
    RecordUseCounter bookingUnitUses(StockBookingRepository bookings) {
        return RecordUseCounter.of(RecordUse.UNIT_OTHER, bookings::countByUnits);
    }

    @Bean
    SettingDefinition<Long> bestBeforeLeadDaysSetting() {
        return StatusSettings.BEST_BEFORE_LEAD_DAYS;
    }

    @Bean
    SettingDefinition<Long> useByLeadDaysSetting() {
        return StatusSettings.USE_BY_LEAD_DAYS;
    }

    @Bean
    SettingDefinition<Long> chillLeadDaysSetting() {
        return StatusSettings.CHILL_LEAD_DAYS;
    }
}
